# ADR 0001: Storage for posts and feed entries

- Status: Accepted
- Scope: [News feed design](../designs/02-news-feed-fanout.md)
- Related: [ADR 0002](0002-push-vs-pull-fanout.md)

## Context

The feed system stores posts, the follow graph and materialized feed entries. Access patterns are known and mostly key-based:

- Read a post by ID.
- Read a user's recent posts.
- Read followers of an author (paged).
- Read a user's feed entries, newest first.

Volume from the design assumptions: 10 million posts per day and about 2 billion fan-out deliveries per day. Feed reads peak around 17,000 per second.

## Decision

Use a partitioned wide-column or key-value store for feed entries, the follow graph and posts, with tables designed per access pattern:

- `feed_entries`: partition key `user_id`, clustering by time-ordered `post_id` descending.
- `followers_by_followee`: partition key `followee_id`, clustering by `follower_id`.
- `posts`: partition key `post_id`.

Keep a cache in front of feed entries for active users.

A relational database remains acceptable for smaller scale or for metadata that needs transactions, such as account settings.

## Options considered

| Option | Pros | Cons |
|---|---|---|
| Single relational primary with read replicas | Transactions, joins, familiar operations | Write volume of fan-out deliveries and storage growth push toward sharding; sharded relational systems lose cross-shard joins anyway |
| Sharded relational | Transactions within a shard | Shard management, cross-shard queries for the follow graph |
| Wide-column / key-value | Horizontal scaling, predictable key reads, per-partition ordering | No joins; denormalized tables per access pattern; eventual consistency between replicas |

## Consequences

- Each access pattern gets its own table; data is duplicated (for example two follow tables).
- Updates to duplicated data need both writes and reconciliation.
- Feed ordering is efficient because clustering by time-ordered ID matches the read order.
- Ad hoc analytics run on exported data, not on the serving store.

## Revisit when

- Scale drops enough that a single relational database is simpler to operate.
- New access patterns require queries the key-based model cannot serve efficiently.
