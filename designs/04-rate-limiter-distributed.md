# Design 4: Distributed rate limiter

A rate limiter sits on the hot path of every request, so it must be fast, and it must make a decision even when its own dependencies are slow. The Staff-level discussion is about accuracy versus latency versus availability, and about what "the limit" means when many gateway instances enforce it together.

## 1. Requirements

### Functional
1. Limit requests per key (API key, user, IP, tenant) according to rules such as "1,000 requests per minute".
2. Support different limits per plan or endpoint.
3. Return standard feedback: 429 status, `Retry-After`, and remaining quota headers.
4. Allow rules to change without redeploying gateways.

Out of scope: billing, DDoS protection at the network edge (complementary), quota billing periods longer than a day.

### Non-functional
- Added latency: under 1-2 ms p99 per request.
- Highly available: if the limiter's store is down, the API should keep serving under a defined fallback policy.
- Bounded overshoot: exceeding the limit by a small, stated percentage is acceptable for most APIs; say how much.
- Scale: 200,000 requests per second at peak, 40 gateway instances, 10 million active keys per hour.

## 2. Capacity estimation

Full arithmetic is in [worked examples](../capacity-estimation/worked-examples.md#4-distributed-rate-limiter).

| Quantity | Value |
|---|---|
| Peak requests | 200,000/s |
| Per gateway | 5,000/s |
| Central store operations if every request updates it | 200,000/s |
| Counter state | about 1 GB for 10 million keys at about 100 bytes each |

**Implication:** state is small; the constraints are latency and central store load. A design that makes a network round trip to a central store for every request adds latency and makes the store a shared dependency for the whole API.

## 3. Algorithms

| Algorithm | Idea | Strength | Weakness |
|---|---|---|---|
| Fixed window counter | Count per key per fixed interval | Simple, one counter | Burst at window boundaries: up to 2x the limit across a boundary |
| Sliding window log | Store timestamp of each request | Exact | Memory grows with request count |
| Sliding window counter | Weighted sum of current and previous window counts | Smooths boundary bursts, cheap | Approximate |
| Token bucket | Tokens refill at a rate up to a burst capacity | Allows controlled bursts, simple state (tokens, last refill) | Needs careful distributed implementation |
| Leaky bucket | Queue drains at fixed rate | Smooth output | Queueing adds latency; less common at gateways |

**Choice:** token bucket for most API limits, because it expresses both sustained rate and burst size. Sliding window counter is a good alternative when bursts should be smoothed without allowing a configured burst.

Token bucket check:
~~~
refill = (now - last_refill) x refill_rate
tokens = min(capacity, tokens + refill)
if tokens >= 1: allow, tokens -= 1
else: reject, retry_after = (1 - tokens) / refill_rate
~~~

## 4. API and data model

### Rules
~~~
rules
  rule_id
  scope          api_key | user | ip | tenant
  endpoint       optional pattern
  algorithm      token_bucket
  rate_per_s
  burst
  version
~~~

### Response headers
~~~
HTTP/1.1 429 Too Many Requests
Retry-After: 2
RateLimit-Limit: 1000
RateLimit-Remaining: 0
RateLimit-Reset: 2
~~~

### Counter state (central store)
~~~
key: rl:{rule_id}:{client_key}
value: tokens, last_refill_ms
ttl: time until bucket would be full again
~~~

Set a TTL so inactive keys expire instead of accumulating.

## 5. High-level design

~~~mermaid
flowchart LR
    C[Clients] --> G1[Gateway 1]
    C --> G2[Gateway 2]
    C --> G3[Gateway N]
    G1 --> L1[Local limiter state]
    G2 --> L2[Local limiter state]
    G3 --> L3[Local limiter state]
    L1 -. periodic sync .-> CS[(Central counter store)]
    L2 -. periodic sync .-> CS
    L3 -. periodic sync .-> CS
    RC[Rule config service] --> G1
    RC --> G2
    RC --> G3
    G1 --> S[Backend services]
    G2 --> S
    G3 --> S
~~~

### Request check with local decision and async sync
~~~mermaid
sequenceDiagram
    participant C as Client
    participant G as Gateway limiter
    participant L as Local state
    participant R as Central store

    C->>G: request
    G->>L: token bucket check for key
    alt allowed locally
        L-->>G: allow
        G-->>C: forward to backend
    else local allowance exhausted
        L-->>G: deny
        G-->>C: 429 with Retry-After
    end
    Note over G,R: Every sync interval, gateways exchange usage with the central store and adjust local allowances
    G--)R: report usage since last sync
    R--)G: updated share of global limit
~~~

## 6. Deep dives

### 6.1 Where the decision is made

| Approach | Latency | Accuracy | Availability if store fails |
|---|---|---|---|
| Central store on every request (atomic update, e.g. a Lua script in Redis) | One network round trip per request | Accurate | Must choose fail-open or fail-closed |
| Local counters, limit divided by gateway count | In memory | Poor when traffic is uneven across gateways | Independent of store |
| Local decisions with periodic central sync | In memory | Bounded overshoot depending on sync interval | Can continue with last known allowances |
| Sticky routing by key to one gateway | In memory | Accurate while routing is stable | Depends on routing stability |

**Choice:** local decisions with periodic sync for high-volume APIs. Each gateway enforces a local allowance; a sync loop reports usage and receives an updated share based on observed demand per key. Overshoot is bounded by how much traffic can arrive between syncs beyond the allowance, so the sync interval is the knob.

Central-on-every-request is acceptable for lower volumes or when strict accuracy matters (for example expensive operations), if the added latency is acceptable.

### 6.2 Atomicity in the central store

If the central store is used per request, the read-modify-write must be atomic. In Redis, a Lua script or a server-side function runs atomically. Without atomicity, concurrent requests can both read the same count and both be allowed.

Use the store's server time or pass timestamps carefully; clock differences between gateways matter for refill calculations. Prefer computing elapsed time from one clock source per key's state.

### 6.3 Fail-open or fail-closed

If the limiter cannot decide:
- Fail-open: allow requests. Protects availability; risk of overload or abuse.
- Fail-closed: reject requests. Protects backends; turns a limiter outage into an API outage.

For most public APIs, fail-open with local conservative limits is the usual choice: each gateway falls back to a local limit (for example its fair share) so there is still some protection. For limits that protect expensive or dangerous operations, fail-closed may be right. State the choice per rule.

### 6.4 Hot keys

A single large customer can dominate one key. With local state, each gateway sees part of that customer's traffic; sync keeps the global count roughly correct. Watch for one key creating high load on one central shard; replicate or split hot keys if needed.

### 6.5 Multi-region

Global limits across regions require cross-region coordination, which adds latency. Common approach: split the global limit into per-region budgets, enforce locally within each region, and rebalance budgets periodically. Accept some overshoot during rebalancing.

## 7. Failure modes

| Failure | Effect | Mitigation |
|---|---|---|
| Central store down | Sync stops | Continue with last allowances or local fallback limits; alert |
| Central store slow | Per-request designs add latency | Short timeouts, local fallback; avoid per-request dependency where possible |
| Gateway instance added or removed | Per-gateway shares change | Sync loop recalculates shares; avoid static division by instance count |
| Rule push fails to some gateways | Inconsistent limits | Version rules, gateways report active version, alert on drift |
| Clock skew between nodes | Wrong refill amounts | Use monotonic clocks for elapsed time locally; avoid comparing wall clocks across nodes |
| Sync interval too long | Larger overshoot | Tune interval; measure overshoot |

A realistic incident: autoscaling doubles the gateway count during a traffic spike. A limiter configured as "global limit divided by number of gateways", with the count read at startup, now lets through roughly twice the intended traffic on new instances that read the new count while old instances still use the old count, or the reverse, depending on timing. The deeper issue is static division; demand-based shares from the sync loop avoid it.

## 8. Trade-offs

| Decision | Chosen | Alternative | What we give up |
|---|---|---|---|
| Algorithm | Token bucket | Sliding window counter | Slightly more state; burst control is explicit |
| Decision location | Local with periodic sync | Central per request | Exact accuracy |
| Store failure | Fail-open with local fallback | Fail-closed | Strict enforcement during outages |
| Multi-region | Per-region budgets | Global coordination per request | Accuracy across regions |

See also [trade-off tables](../follow-ups/tradeoff-tables.md) and [failure questions](../follow-ups/failure-questions.md).

## 9. Staff follow-up questions

1. **Why not just keep counters in Redis and increment on every request?**
   It is simple and accurate, but adds a network round trip to every request and makes Redis a dependency for the whole API. At 200,000 requests per second it is also significant load. Acceptable at lower volume or for strict limits.

2. **How much can the limit be exceeded in your design?**
   Roughly the traffic that arrives during one sync interval beyond allocated allowances, plus race windows. Measure it in load tests and state the bound.

3. **Fixed window allows bursts at boundaries. Show how.**
   With a limit of 100 per minute, 100 requests at 12:00:59 and 100 at 12:01:00 are both allowed, 200 in about one second. Sliding windows or token buckets avoid this.

4. **What happens when the counter store is unavailable?**
   Depends on policy. For general APIs, fail-open with conservative local limits; for sensitive operations, fail-closed. Alert either way.

5. **How do you rate limit by multiple dimensions, such as per user and per IP?**
   Evaluate each applicable rule; reject if any rule rejects. Order checks so cheap or most selective rules run first.

6. **How do clients behave on 429?**
   Well-behaved clients respect `Retry-After` and back off with jitter. Without jitter, clients retry in sync and create waves.

7. **How do you handle distributed clocks?**
   Use monotonic time for local elapsed time; store last refill with the bucket; avoid relying on synchronized wall clocks across gateways.

8. **How do you update limits without downtime?**
   Push versioned rules to gateways, apply atomically, and keep the previous version for rollback.

9. **Can a client bypass limits by spreading across keys?**
   Yes, if keys are client-controlled. Combine dimensions (account, IP, device) and add abuse detection.

10. **How do you test a rate limiter?**
    Unit tests for the algorithm with a fake clock, concurrency tests for atomicity, load tests that measure overshoot and added latency, and failure tests that take the central store down.

## 10. Weak answer vs Staff answer

| Topic | Weak or mid-level answer | Staff answer |
|---|---|---|
| Algorithm | "Use a counter." | Compares algorithms, explains boundary bursts, picks token bucket with reasons. |
| Distribution | "Store counters in Redis." | Discusses per-request central cost, local decisions with sync, and overshoot bounds. |
| Store outage | Not mentioned | Chooses fail-open or fail-closed per rule and defines fallback limits. |
| Scaling | "Add more gateways." | Explains why static division by gateway count breaks during autoscaling. |
| Clients | "Return 429." | Includes `Retry-After` and explains retry storms without jitter. |

Back to the [README](../README.md).
