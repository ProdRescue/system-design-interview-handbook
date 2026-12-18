# Trade-off tables

Interviewers push back on decisions to see whether you understand what you gave up. These tables collect the trade-offs that come up most often, with the question to ask that decides between options.

## SQL vs NoSQL

| | Relational (PostgreSQL, MySQL) | Key-value / wide-column | Document |
|---|---|---|---|
| Strength | Transactions, joins, constraints, flexible queries | Predictable low-latency key access at large scale | Flexible schemas, nested data |
| Weakness | Scaling writes beyond one primary needs sharding, which removes some join and transaction benefits | Query flexibility limited; design around access patterns | Transactions and cross-document consistency vary by system |
| Choose when | Correctness needs transactions across rows, like ledgers | Very large datasets with simple key-based access | Evolving document shapes, moderate scale |

Deciding question: do we need multi-row transactions or ad hoc queries, or do we know every access pattern in advance?

See [ADR 0001](../adr/0001-sql-vs-nosql-for-feed.md).

## Consistency vs availability

| Choice | Behaviour during a partition | Cost |
|---|---|---|
| Strong consistency | Writes or reads may be rejected without quorum | Higher latency, lower availability |
| Eventual consistency | All replicas keep serving | Readers may see stale or conflicting data |

Deciding question: what is the business cost of a stale read versus a failed request? Payments and inventory usually need strong consistency for the critical operation; feeds and redirects usually tolerate staleness.

## Synchronous vs asynchronous processing

| | Synchronous | Asynchronous |
|---|---|---|
| Client experience | Immediate result | Accepted, result later |
| Failure coupling | Caller waits on downstream | Buffer absorbs downstream slowness |
| Complexity | Simpler | Needs status tracking, retries, idempotent consumers |

Deciding question: does the client need the result now, and can the work be retried safely?

## Push vs pull fan-out

| | Push | Pull |
|---|---|---|
| Write cost | Proportional to followers | One write |
| Read cost | One read | Proportional to followees |
| Weak spot | High-follower authors | Readers following many accounts |

See [ADR 0002](../adr/0002-push-vs-pull-fanout.md).

## Cache placement

| Option | Latency | Consistency | Notes |
|---|---|---|---|
| Client or CDN cache | Lowest | Hard to invalidate | Good for public, cacheable responses |
| In-process cache | Very low | Per-instance staleness | Good for hot keys |
| Distributed cache (Redis, Memcached) | Low | Shared view, invalidation needed | Common default |
| Database only | Higher | Strongest | Fine at low scale |

Deciding question: how stale may a read be, and how are invalidations delivered?

## Replication: synchronous vs asynchronous

| | Synchronous | Asynchronous |
|---|---|---|
| Data loss on primary failure | None acknowledged lost | Recent writes may be lost |
| Write latency | Higher, waits for replica | Lower |
| Use when | Durability is critical | Read scaling with tolerance for lag |

Deciding question: can we lose acknowledged writes, and how much latency can writes tolerate?

## Partitioning strategy

| Strategy | Strength | Weakness |
|---|---|---|
| Hash partitioning | Even distribution | Range queries scatter across partitions |
| Range partitioning | Efficient range scans | Hot spots on sequential keys like timestamps |
| Directory / lookup | Flexible placement | Lookup service becomes a dependency |

Deciding question: are queries mostly point lookups or ranges, and is there a key that concentrates load?

## Coordination: leader-based vs leaderless

| | Leader-based | Leaderless (quorum) |
|---|---|---|
| Ordering | Natural per leader | Needs conflict resolution |
| Failover | Leader election required | No leader to fail |
| Latency | Leader can be a bottleneck | Tunable by quorum sizes |

## Monolith vs microservices

| | Modular monolith | Microservices |
|---|---|---|
| Operations | Simpler deployment | Independent deploys and scaling, more infrastructure |
| Boundaries | Enforced by discipline | Enforced by process boundaries |
| Failure modes | In-process | Network failures between services |

Deciding question: do team size and deploy independence justify the operational cost? In interviews, default to fewer moving parts unless a requirement demands separation.

## How to state a trade-off

Use one sentence with three parts: the choice, the reason, and the cost.

"I store feed entries as post IDs and hydrate on read, because deletes and edits then apply everywhere without rewriting feeds; the cost is an extra read to the post store per page, which I can batch."
