# ADR 0002: Hybrid fan-out for home timelines

- Status: Accepted
- Scope: [News feed design](../designs/02-news-feed-fanout.md)
- Related: [ADR 0001](0001-sql-vs-nosql-for-feed.md)

## Context

When a user posts, followers should see the post in their home feed within seconds. With 200 followers on average, push fan-out creates about 200 feed writes per post, around 23,000 writes per second on average. Follower counts are heavily skewed: a small number of accounts have millions of followers.

## Decision

Use hybrid fan-out:

- For authors below a follower threshold (initial value 100,000, tuned from production measurements), push the post ID to followers' materialized feeds.
- For authors at or above the threshold, store the post in the author's own post list only. Readers merge those lists at read time.
- Skip push for followers inactive beyond a defined period; rebuild their feed when they return.

## Options considered

| Option | Write path | Read path | Problem |
|---|---|---|---|
| Push only | One write per follower | Fast read of materialized feed | A celebrity post creates millions of writes; inactive followers receive writes nobody reads |
| Pull only | One write per post | Read each followee's posts and merge | Users following hundreds of accounts make each feed read expensive |
| Hybrid | Push for normal authors, pull for celebrities | Merge materialized feed with followed celebrities' posts | More complex read path |

## Consequences

- Feed reads do extra work: fetch celebrity lists for followed celebrities and merge.
- The threshold is an operational parameter; changing it affects write load and read latency.
- Users who follow many celebrities need caching of the merged celebrity portion.
- Monitoring must track fan-out delivery delay end to end, not only queue lag.

## Revisit when

- Read latency increases because users follow more high-follower accounts.
- Measured write amplification or storage costs change significantly.
- Ranking requirements change candidate generation.
