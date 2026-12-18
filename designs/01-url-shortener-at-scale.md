# Design 1: URL shortener at scale

A URL shortener looks like the easiest question in the catalogue, which is exactly why interviewers use it. The core is a key-value lookup. The Staff signal comes from everything around it: how codes are generated without coordination, what happens when a link goes viral, how deletes and expiry behave with caches in the path, and how the redirect path stays up when everything else is degraded.

## 1. Requirements

### Functional
1. Create a short link for a long URL; optionally accept a custom alias and an expiry time.
2. Redirect a short code to the long URL.
3. Delete a link or let it expire.
4. Record click events for later analytics (asynchronous, not on the redirect path).

Out of scope: user accounts and dashboards, custom domains, abuse review tooling (mentioned only where it affects the design).

### Non-functional
- Redirect latency: p99 under 100 ms at the edge.
- Redirect availability: 99.99%. Redirects may be briefly stale after a delete (target under 10 seconds).
- A created link is usable immediately.
- Short codes are not easily enumerable for private links, but the design does not promise secrecy.
- Scale: 100 million new links per month, read/write about 100:1, 5 year retention.

## 2. Capacity estimation

Full arithmetic is in [worked examples](../capacity-estimation/worked-examples.md#1-url-shortener).

| Quantity | Value |
|---|---|
| Writes | 38.6/s average |
| Reads | 3,858/s average, 11,574/s peak |
| Records over 5 years | 6 billion |
| Storage | 3 TB raw, 11.7 TB with 3 replicas and 30% overhead |
| Redirect bandwidth at peak | about 46 Mbit/s |

**Implication:** throughput does not force sharding on its own. Storage is moderate but large enough that planning for partitioning from the start avoids a painful migration. The design is read-dominated, so the redirect path gets the caching and availability effort.

### Code length
With a base62 alphabet (a-z, A-Z, 0-9):
~~~
6 characters: 62^6 = 56.8 billion
7 characters: 62^7 = 3.52 trillion
~~~
6 billion links over five years fit in 6 characters, but the space fills to about 10%, and random generation collides more as it fills. 7 characters leaves room for decades and keeps collision retries rare.

## 3. API and data model

### API
~~~
POST /v1/links
  { "url": "https://example.com/very/long/path", "alias": "launch", "expires_at": "2027-01-01T00:00:00Z" }
  -> 201 { "code": "aZ3kP9q", "short_url": "https://sho.rt/aZ3kP9q" }

GET /{code}
  -> 301 or 302 Location: https://example.com/very/long/path
  -> 404 if unknown or deleted, 410 if expired

DELETE /v1/links/{code}
  -> 204
~~~

301 vs 302 matters. A 301 is cached by browsers, so later clicks may never reach your service: good for load, bad for analytics and for making deletes effective. Use 302 (or 307) when click tracking or revocation matters, and say so.

### Data model
~~~
links
  code          string   partition key
  long_url      string
  owner_id      string
  created_at    timestamp
  expires_at    timestamp nullable
  deleted       boolean
  version       integer
~~~

Access patterns:
- Lookup by code (the hot path): point read on the partition key.
- Create: conditional insert on code (insert only if absent).
- List links by owner: secondary index on owner_id, off the hot path.

Partitioning by code spreads reads evenly because codes are random. Partitioning by owner would put a large customer's links and their viral link on one partition.

## 4. High-level design

~~~mermaid
flowchart LR
    C[Client] --> E[Edge / CDN]
    E --> LB[Load balancer]
    LB --> RS[Redirect service]
    RS --> RC[(Redis cache)]
    RS --> KV[(Link store, partitioned by code)]
    RS -. async click event .-> Q[[Event log]]
    Q --> AN[Analytics consumers]

    W[Client create] --> CS[Create service]
    CS --> KG[Code generator]
    CS --> KV
    CS -- invalidate on delete --> RC
~~~

### Redirect sequence
~~~mermaid
sequenceDiagram
    participant B as Browser
    participant R as Redirect service
    participant C as Redis cache
    participant S as Link store
    participant K as Event log

    B->>R: GET /aZ3kP9q
    R->>C: GET code:aZ3kP9q
    alt cache hit
        C-->>R: long URL, expiry
    else cache miss
        C-->>R: nil
        R->>S: read code aZ3kP9q
        S-->>R: record
        R->>C: SET code:aZ3kP9q with TTL
    end
    R-->>B: 302 Location long URL
    R--)K: click event (async)
~~~

## 5. Deep dives

### 5.1 Generating codes

| Approach | How it works | Strength | Weakness |
|---|---|---|---|
| Random 7-character code | Generate randomly, conditional insert, retry on collision | No coordination, not enumerable | Retry on collision; needs the store to support conditional writes |
| Counter encoded in base62 | Global or per-range counter, encode to base62 | No collisions | Enumerable; the counter is a coordination point |
| Counter ranges | Each create node leases a range of IDs (for example 1 million) from a coordinator | Low coordination, no collisions | Enumerable unless the output is obfuscated; leaked ranges create gaps, which is fine |
| Hash of URL, truncated | Hash long URL, take prefix | Same URL gives same code | Collisions between different URLs; same code for all users |

**Choice:** random 7-character codes with conditional insert. At 6 billion of 3.52 trillion possible codes, the chance a single random code collides is about 0.17%, so retries are rare. If the interviewer prefers predictability, counter ranges with a reversible obfuscation (for example a format-preserving permutation) are a reasonable alternative; say that enumeration becomes possible if the permutation key leaks.

Java sketch of conditional creation:
~~~java
// Pseudocode against a store that supports conditional puts.
String create(String longUrl, Instant expiresAt) {
    for (int attempt = 0; attempt < 5; attempt++) {
        String code = randomBase62(7);
        if (store.putIfAbsent(code, new Link(longUrl, expiresAt))) {
            return code;
        }
    }
    throw new CodeGenerationExhausted();
}
~~~

### 5.2 Caching the redirect path

Redirects are read-only and highly skewed: a small fraction of links gets most clicks. Cache code to long URL in Redis, with a TTL shorter than the maximum staleness you accept after deletes. Keep a local in-process cache on redirect nodes for the hottest keys, with a short TTL (seconds), because a viral link can overload a single Redis shard.

Negative caching: repeated requests for nonexistent codes (scanners, typos) should not hit the store every time. Cache "not found" briefly.

### 5.3 Hot keys

A viral link can receive a large share of all redirects. Mitigations:
- Local caches on each redirect node absorb most hits for hot keys.
- Replicate hot keys across cache nodes (read from any replica).
- Rate limit abusive clients at the edge.

### 5.4 Expiry and deletion

Expiry can be checked at read time: if `expires_at` is in the past, return 410 even if the record still exists. Physical deletion can happen later with TTL features of the store or a background job.

Deletion must invalidate caches. Publish an invalidation to cache nodes, and rely on TTL as a backstop if an invalidation is lost. That is why the TTL bounds staleness.

## 6. Failure modes

| Failure | Effect | Mitigation |
|---|---|---|
| Redis unavailable | All redirects hit the link store | Store must handle peak read load without cache, or shed load; local caches soften the spike; circuit breaker on cache calls with short timeouts |
| Link store partition unavailable | Codes on that partition fail | Replication per partition, automatic failover; serve stale from cache where safe |
| Cache invalidation lost after delete | Deleted link keeps redirecting until TTL | Short TTL, retry invalidations through a durable queue |
| Create service down | New links cannot be created | Redirects unaffected if services are separate; this separation is deliberate |
| Click event pipeline down | Analytics lag | Buffer locally or drop events; never block redirects on analytics |
| Collision storm (bug in RNG) | Create latency rises | Monitor collision rate; alert on retries |

The cache outage deserves a number. At 11,574 reads/s peak, losing the cache sends that full rate to the store. If the store was sized for cache misses only, it will saturate. Decide explicitly whether the store is provisioned for full traffic, and say what you shed if it is not (for example, reject requests for unknown codes early).

## 7. Trade-offs

| Decision | Chosen | Alternative | What we give up |
|---|---|---|---|
| Code generation | Random with conditional insert | Counter ranges | Slight retry cost; simpler operations with counters |
| Redirect status | 302 | 301 | Browser caching benefit of 301 |
| Cache | Redis plus local cache | Redis only | Local cache adds per-node staleness |
| Partition key | Code | Owner | Efficient "my links" queries, handled by a secondary index |
| Analytics | Asynchronous events | Synchronous write | Exact, immediate counts |

See also [trade-off tables](../follow-ups/tradeoff-tables.md).

## 8. Staff follow-up questions

1. **The cache cluster fails at peak. What happens?**
   All 11,574 reads/s go to the link store. If the store cannot serve that, latency climbs and threads or connections pile up. Use short timeouts on cache calls so failures do not consume request threads, keep local caches, and shed low-value traffic. State whether the store is provisioned for this.

2. **A customer deletes a link, but users still reach the destination. Why?**
   Browser-cached 301 responses, CDN caching, or a lost invalidation in Redis. Fix: use 302, set cache headers deliberately, send invalidations through a durable path, and keep TTLs short.

3. **How do you stop people from enumerating links?**
   Random codes make enumeration impractical but not impossible. For private links, add authorization or unguessable codes with more entropy, and rate limit lookups per client.

4. **How would you support custom aliases?**
   Same conditional insert. If the alias exists, return 409. Reserve aliases that collide with routes (like `v1`). Custom aliases are more likely to be hot or targeted by abuse.

5. **What if the same long URL is shortened by many users?**
   Give each its own code by default, so deletes and analytics stay per owner. Deduplication saves storage but couples users' links.

6. **Can you move to multiple regions?**
   Reads are easy: replicate the store and serve from the nearest region. Writes need a rule for custom alias conflicts across regions; random codes almost never conflict. Accept that deletes propagate with replication lag.

7. **How do you handle abuse, such as links to malware?**
   Check URLs against threat lists at creation and asynchronously afterwards; disable codes by setting a flag and invalidating caches. Keep this off the redirect hot path except for the flag check.

8. **Traffic grows 50x. What changes first?**
   Redirect throughput and cache capacity, then storage growth. Add redirect nodes and cache shards, check hot key distribution, and partition the store if not already partitioned.

9. **How do you generate unique codes if conditional writes are not available?**
   Use counter ranges per node, or a unique constraint in a relational store with retry on conflict.

10. **What do you monitor?**
    Redirect p99, cache hit ratio, store read latency, 404 rate (spikes suggest scanning), create collision retries, invalidation lag.

## 9. Weak answer vs Staff answer

| Topic | Weak or mid-level answer | Staff answer |
|---|---|---|
| Codes | "Hash the URL and take 7 characters." | Chooses random codes with conditional insert, computes collision probability, explains enumeration risk. |
| Cache failure | "Redis is replicated, so it won't fail." | Computes the load that falls on the store, sets timeouts, decides on provisioning or load shedding. |
| Deletes | "Delete the row." | Covers browser caching, CDN, invalidation loss and TTL bounds on staleness. |
| Scale | "We'll shard the database." | Shows throughput does not require sharding yet, picks the partition key for the read path anyway. |
| Analytics | Writes a click row synchronously on redirect | Emits events asynchronously so analytics failures never slow redirects. |

Next: [news feed fan-out](02-news-feed-fanout.md).
