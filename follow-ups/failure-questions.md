# Failure follow-ups: "what happens when X breaks?"

Late in a design round, interviewers often break something and watch how you respond. A good answer follows the same order every time:

1. **Detect:** how do we know it broke? Which signal changes?
2. **Impact:** what do users see, and how much traffic is affected?
3. **Contain:** what stops the failure from spreading (timeouts, bulkheads, load shedding, circuit breakers)?
4. **Recover:** how does the system return to normal, and what must be reconciled afterwards?
5. **Prevent:** what design or operational change reduces the chance or impact next time?

## Dependency slowness

**Question:** "The database is not down, but queries that took 10 ms now take 500 ms. What happens?"

Slowness is often worse than failure, because requests keep arriving and hold resources while they wait.

- Threads or event-loop capacity and connection pool slots stay occupied longer. By Little's law, concurrency equals arrival rate times latency: 2,000 requests per second at 25 ms need about 50 connections; at 500 ms the same arrival rate needs 1,000.
- Pools run out, requests queue for a connection, and latency spreads to endpoints that do not even use the slow query.
- Client timeouts trigger retries, which add load.

Answer elements: timeouts on every remote call, bounded pools and queues, bulkheads so one dependency cannot consume all resources, load shedding when queues grow, retries with backoff and jitter and a retry budget, and circuit breakers that fail fast while the dependency is unhealthy.

## Cache failure

**Question:** "The cache cluster is gone. Now what?"

- Compute the load that falls on the database: with a 95% hit ratio, database reads increase 20x (from 5% to 100% of reads).
- If the database cannot absorb that, it slows down, and the slowness pattern above follows.
- Mitigations: provision for partial cache loss, keep local caches, coalesce duplicate misses for the same key (request coalescing), shed low-priority traffic, and warm the cache before returning it to full traffic to avoid a cold-start stampede.

## Cache stampede

**Question:** "A hot key expires and thousands of requests miss at once."

- Let one request recompute while others wait briefly or receive the slightly stale value (stale-while-revalidate).
- Add jitter to TTLs so many keys do not expire together.
- Refresh popular keys ahead of expiry.

## Node or availability zone loss

**Question:** "One availability zone goes down."

- Check that every tier has capacity in the remaining zones, including headroom. If three zones each run at 60% and one is lost, the remaining two must carry 180% of one zone's load, which is 90% each. If they ran at 70%, they would need 105% and saturate.
- Confirm failover for stateful systems: leader election, replica promotion, and what happens to writes acknowledged but not replicated.
- Watch for hidden zonal dependencies: a single-zone cache, a queue, or a configuration service.

## Region loss

**Question:** "The whole region is unavailable."

- Define recovery objectives: how much data loss is acceptable (RPO) and how long recovery may take (RTO).
- Asynchronous cross-region replication can lose recent writes; synchronous replication adds latency to every write.
- Failover needs traffic steering (DNS, global load balancer), data promotion, and a plan for conflicts if both regions accepted writes.
- Failback matters too: the recovered region must catch up before taking traffic.

## Duplicate requests

**Question:** "The client timed out and retried. Did the operation happen twice?"

- For reads, harmless.
- For writes, require idempotency keys or natural idempotency (conditional updates).
- Cover the case where the first attempt is still in progress when the retry arrives.

See [payment ledger](../designs/03-payment-ledger-idempotency.md).

## Message queue problems

**Question:** "Consumers fall behind."

- Measure consumer lag and its rate of change.
- Scale consumers up to the partition count; beyond that, more consumers do not help.
- Slow consumers may be blocked on a downstream dependency; check that first.
- Poison messages that always fail should go to a dead-letter queue after limited retries, not block the partition.

**Question:** "A message is delivered twice."
- Assume at-least-once delivery. Make consumers idempotent with a processed-message record or idempotent writes.

## Data loss and corruption

**Question:** "A bad migration corrupts a column. Backups exist."

- Backups protect against loss, not against unnoticed corruption if the corruption is older than the backup retention awareness. Point-in-time recovery requires knowing when corruption started.
- Replicas replicate corruption and bad deletes.
- Practice restores; an untested backup is an assumption.

## Network partition

**Question:** "Two parts of the system cannot talk to each other."

- Decide per operation whether to favor consistency (refuse writes without quorum) or availability (accept writes and reconcile).
- Quorum systems need a majority; plan replica counts across zones accordingly.
- Reconciliation needs conflict rules: last-write-wins loses updates; domain-specific merges are safer.

## Retry storms

**Question:** "A downstream service recovers, then falls over again immediately."

- Clients retrying together create a synchronized wave.
- Use exponential backoff with jitter, cap retries, use retry budgets, and shed load at the recovering service until it is healthy.
- Consider that retries at multiple layers multiply: 3 retries at three layers can produce up to 27 attempts for one user request.

## Quick checklist for any failure question

- What detects it?
- What do users see?
- Which resources get exhausted while it lasts?
- What stops it spreading?
- What is lost, duplicated or delayed, and how is it reconciled?
- What would you change afterwards?
