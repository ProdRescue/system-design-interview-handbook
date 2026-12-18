# Requirements and scope

Scoping is where Staff candidates separate themselves early. The goal is not a long list. The goal is a short list of requirements that actually constrain the design, each with a reason.

## Functional requirements

Write three to five user-visible behaviours. Phrase them as actions with an actor.

Example for a URL shortener:
1. A client submits a long URL and receives a short code.
2. A request to the short code redirects to the long URL.
3. The creator can set an expiry and delete a link.

Then write what is out of scope: analytics dashboards, custom domains, user accounts. Saying what you will not design shows judgment and protects your time.

## Non-functional requirements

Turn adjectives into numbers or testable statements.

| Vague | Useful in a design round |
|---|---|
| Highly available | 99.99% for redirects; redirects may serve stale data for a few seconds after a delete |
| Low latency | p99 under 100 ms for redirects, measured at the edge |
| Scalable | 100M new links per month, 100:1 read/write, 5 year retention |
| Consistent | A successful create is readable immediately by the creator; other readers may lag briefly |
| Durable | An acknowledged write survives the loss of one availability zone |

If the interviewer does not give numbers, propose them and ask if they are reasonable. Proposing numbers is normal at Staff level; inventing them silently is not.

## Find the requirement that dominates

Most systems have one property that shapes everything else. Find it and say it out loud.

| System | Dominating concern | Consequence |
|---|---|---|
| URL shortener | Read latency and read volume | Cache and read replicas matter more than write scaling |
| News feed | Fan-out of writes to followers | Push vs pull decision, celebrity problem |
| Payment ledger | Correctness under retries and failures | Idempotency, double-entry records, reconciliation |
| Rate limiter | Accuracy vs latency on the hot path | Local vs central counters, tolerance for small overshoot |

## Correctness requirements

Separate "fast" from "correct". Ask:
- Can the same request arrive twice? (Retries, mobile networks, client timeouts.)
- Is ordering required, and for which key? (Per user, per account, global?)
- Can a reader see stale data, and for how long?
- What happens if two writers update the same entity at once?

For money movement, inventory and quotas, correctness dominates latency. For feeds and redirects, availability and latency usually dominate strict consistency.

## Constraints worth asking about

- Geography: single region or multiple? Multi-region changes consistency and failover.
- Data residency or privacy rules.
- Existing platform: managed database, existing event bus, team skills.
- Cost sensitivity, if the interviewer signals it.

## Output of scoping

By the end of scoping you should have, visible to both of you:
1. Functional requirements (3-5).
2. Non-functional requirements with numbers.
3. Out-of-scope list.
4. The dominating concern, in one sentence.

Next: [evaluation rubric](evaluation-rubric.md).
