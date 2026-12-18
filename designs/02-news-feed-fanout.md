# Design 2: News feed fan-out

The feed question is really a question about where you pay for work: when a post is written, or when a feed is read. Everything else (storage, caching, ranking) follows from that choice, and the celebrity problem is where the choice breaks.

## 1. Requirements

### Functional
1. A user publishes a post.
2. A user opens their home feed: recent posts from accounts they follow, in reverse chronological order, paginated.
3. A user follows and unfollows accounts.
4. Posts can be deleted.

Out of scope: media storage and transcoding, notifications, comments, ads. Ranking is discussed as an extension.

### Non-functional
- Feed read latency: p99 under 200 ms.
- A new post appears in followers' feeds within a few seconds for normal accounts.
- Availability over strict consistency: a feed that is a few seconds stale is acceptable.
- Scale: 50 million DAU, 10 feed loads per user per day, 200 followers per user on average, 0.2 posts per user per day, 3x peak.

## 2. Capacity estimation

Full arithmetic is in [worked examples](../capacity-estimation/worked-examples.md#2-news-feed).

| Quantity | Value |
|---|---|
| Feed reads | 5,787/s average, 17,361/s peak |
| Posts | 10 million/day, 116/s |
| Fan-out deliveries (push) | 2 billion/day, 23,148/s average, 69,444/s peak |
| Feed cache, 500 entries per user | about 600 GB |

**Implication:** with push fan-out, writes to feed storage outnumber posts by about 200x. The average is manageable; the tail is not. A single account with 30 million followers creates 30 million feed writes per post. That is the reason for a hybrid model.

## 3. API and data model

### API
~~~
POST /v1/posts            { "text": "...", "media_ids": [] }   -> 201 { "post_id": "..." }
GET  /v1/feed?cursor=...&limit=30                              -> { "items": [...], "next_cursor": "..." }
POST /v1/follows/{user_id}                                     -> 204
DELETE /v1/follows/{user_id}                                   -> 204
DELETE /v1/posts/{post_id}                                     -> 204
~~~

Use cursor pagination, not offsets. Feeds change while a user scrolls; offsets skip or repeat items when new posts arrive.

### Data model
~~~
posts
  post_id        time-ordered unique id (partition key)
  author_id
  created_at
  text
  media refs
  deleted

follows
  follower_id    partition key
  followee_id    clustering key, or the reverse table below

followers_by_followee
  followee_id    partition key
  follower_id    clustering key

feed_entries (materialized home timeline)
  user_id        partition key
  post_id        clustering key, descending by time
  author_id
~~~

Two follow tables exist because fan-out needs "followers of X" and profile pages need "accounts X follows". Keeping both is a deliberate denormalization; they must be updated together or reconciled.

Post IDs should be time-ordered (for example a 64-bit ID with a millisecond timestamp in the high bits) so feeds can be ordered and paginated by ID without a separate sort.

## 4. High-level design

~~~mermaid
flowchart LR
    A[Author client] --> PS[Post service]
    PS --> PDB[(Post store)]
    PS --> Q[[Fan-out queue]]
    Q --> FW[Fan-out workers]
    FW --> G[(Follow graph: followers_by_followee)]
    FW --> FC[(Feed cache per user)]

    R[Reader client] --> FS[Feed service]
    FS --> FC
    FS --> PDB
    FS --> CE[(Celebrity post lists)]
    FS --> G2[(Follow graph: follows)]
~~~

### Publishing a post with hybrid fan-out
~~~mermaid
sequenceDiagram
    participant U as Author
    participant P as Post service
    participant D as Post store
    participant Q as Fan-out queue
    participant W as Fan-out worker
    participant G as Follow graph
    participant F as Feed cache

    U->>P: POST /v1/posts
    P->>D: store post
    P-->>U: 201 post_id
    P--)Q: post_created(post_id, author_id)
    Q--)W: deliver event
    W->>G: is author high-follower?
    alt normal author
        W->>G: list followers (paged)
        W->>F: append post_id to each follower feed
    else celebrity author
        W->>F: append post_id to celebrity post list only
    end
~~~

### Reading a feed
~~~mermaid
sequenceDiagram
    participant U as Reader
    participant S as Feed service
    participant F as Feed cache
    participant C as Celebrity lists
    participant D as Post store

    U->>S: GET /v1/feed
    S->>F: read materialized feed entries
    S->>C: read recent posts of followed celebrities
    S->>S: merge by time, filter deleted, paginate
    S->>D: hydrate post content for visible IDs
    S-->>U: feed page
~~~

## 5. Deep dives

### 5.1 Push, pull or hybrid

| Model | Write path | Read path | Best for | Breaks when |
|---|---|---|---|---|
| Push (fan-out on write) | For each follower, append to their feed | Read precomputed feed | Normal accounts, read-heavy workloads | Authors with very many followers; inactive followers waste writes |
| Pull (fan-out on read) | Store post once | Fetch followees, read their recent posts, merge | High-follower authors; readers who follow many | Readers follow many accounts: one feed read becomes hundreds of reads |
| Hybrid | Push for normal authors, pull for celebrities | Merge materialized feed with celebrity posts | Real systems with skewed follower counts | Adds merge complexity on reads |

**Choice:** hybrid. Push for authors below a follower threshold (for example 100,000, tuned from measurements), pull for authors above it. Also skip push for followers who have not opened the app in a long time, and rebuild their feed on return.

This decision is recorded in [ADR 0002](../adr/0002-push-vs-pull-fanout.md). Storage choice is recorded in [ADR 0001](../adr/0001-sql-vs-nosql-for-feed.md).

### 5.2 Feed cache structure

Store per-user feed entries as a sorted list of post IDs, capped at a few hundred entries. Store post content once in the post store and hydrate at read time, so edits and deletes apply to every feed without rewriting feed entries.

Memory: about 600 GB for 50 million users at 500 entries each, as estimated above. Shard by user_id.

### 5.3 Pagination and consistency

A cursor encodes the last seen post ID and a tie-breaker. When the client asks for the next page, return entries older than the cursor. New posts arriving during scrolling appear on refresh, not in the middle of the page.

### 5.4 Ranking

If the feed is ranked rather than chronological, materialize candidates as above, then rank the candidate set at read time with features fetched in batch. Keep candidate generation and ranking separate so ranking changes do not require rewriting feeds.

## 6. Failure modes

| Failure | Effect | Mitigation |
|---|---|---|
| Fan-out queue backlog | Followers see new posts late | Autoscale workers on consumer lag; prioritize recent posts; monitor end-to-end delivery delay |
| Fan-out worker crashes mid-way | Some followers miss the post | Make appends idempotent (same post ID inserted twice is harmless); checkpoint progress per event |
| Feed cache node lost | Some users' feeds missing | Replicate cache; rebuild feeds from follow graph and post store on miss |
| Celebrity posts spike read load | Hot keys on celebrity post lists | Replicate celebrity lists; cache merged results briefly |
| Duplicate post_created events | Duplicate feed entries | Idempotent inserts keyed by post ID |
| Follow graph inconsistency | Posts delivered to users who unfollowed | Update both follow tables; periodic reconciliation; filter at read time |

A realistic incident: a fan-out worker deploy introduces a bug that drops events for authors whose follower list spans multiple pages. Feeds look fine for most users, and dashboards show normal queue lag because events are consumed. Detection needs an end-to-end check: sample posts and verify they appear in a sample of follower feeds within the target delay.

## 7. Trade-offs

| Decision | Chosen | Alternative | What we give up |
|---|---|---|---|
| Fan-out | Hybrid | Pure push or pure pull | Simplicity of a single model |
| Feed entries | Post IDs, hydrate on read | Full post content in feed | One read per page for hydration |
| Pagination | Cursor | Offset | Simple page numbers |
| Inactive followers | Skip push, rebuild on return | Always push | Immediate freshness for returning users |
| Ordering | Time-ordered IDs | Separate timestamp sort | Flexibility of non-time ordering |

## 8. Staff follow-up questions

1. **A celebrity with 30 million followers posts. What happens?**
   With pure push, 30 million feed writes. With hybrid, one write to the celebrity list; readers merge it at read time. Mention that the threshold is tunable and that fan-out work should be spread over time if push is used for large accounts.

2. **How do you handle a user who follows 5,000 accounts, many of them celebrities?**
   Pulling from thousands of celebrity lists is expensive. Cache the merged celebrity portion per reader for a short time, limit the number of celebrity lists merged, or push celebrity posts to very active readers.

3. **A user unfollows someone. Should old posts disappear immediately?**
   Filter at read time against the current follow list, or lazily remove entries. Immediate removal from materialized feeds is expensive; read-time filtering is simpler and correct.

4. **What if the fan-out queue is down?**
   Posts are stored but not delivered. Buffer events durably in the post service or write to an outbox table in the same transaction as the post, then drain when the queue recovers.

5. **How do you guarantee a post is not lost between storing it and enqueueing fan-out?**
   Transactional outbox: write the post and an outbox row together, and have a relay publish outbox rows to the queue.

6. **How do you delete a post from everyone's feed?**
   Do not rewrite feeds. Mark the post deleted in the post store; filter deleted posts during hydration.

7. **How would ranking change the design?**
   Candidate generation stays similar. Ranking happens at read time on a candidate set, which means more data fetched per read and caching of ranked results per user for short periods.

8. **Feed cache memory doubles. What do you do?**
   Reduce entries per user, evict feeds of inactive users, compress IDs, or add shards. Evicting inactive users is usually the cheapest.

9. **How do you test that fan-out works end to end?**
   Synthetic posts from test accounts with known followers, checking delivery delay; compare counts of expected and actual deliveries.

10. **Multi-region?**
    Keep a user's feed in their home region, replicate posts globally, and fan out within each region where followers live. Cross-region delivery adds latency but feeds tolerate seconds of delay.

## 9. Weak answer vs Staff answer

| Topic | Weak or mid-level answer | Staff answer |
|---|---|---|
| Fan-out | "Push posts to all followers." | Compares push, pull and hybrid with write amplification numbers; picks hybrid and explains the threshold. |
| Celebrities | Not mentioned | Identifies the celebrity tail as the failure point of push and designs for it. |
| Deletes | "Remove from all feeds." | Marks deleted in the post store and filters on read. |
| Reliability | "Use Kafka." | Explains the outbox pattern to avoid lost fan-out events and idempotent appends for duplicates. |
| Monitoring | "Monitor queue lag." | Adds end-to-end delivery checks because lag can look healthy while deliveries are dropped. |

Next: [payment ledger and idempotency](03-payment-ledger-idempotency.md).
