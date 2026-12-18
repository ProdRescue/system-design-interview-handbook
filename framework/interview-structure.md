# How a Staff system design round actually runs

A 45 to 60 minute design round is not a quiz about components. It is a compressed simulation of the first design review on a project you would own. The interviewer is asking one question underneath every prompt: *can this person take an ambiguous problem, make the important decisions explicit, and defend them when conditions change?*

The timeline below is a planning aid, not a script. Interviewers interrupt, change requirements and skip ahead. The point of having a timeline is to notice when you are behind, not to follow it minute by minute.

## Timeline for a 60 minute round

| Minutes | Phase | What you produce | What the interviewer is scoring |
|---|---|---|---|
| 0-6 | Scope and requirements | Functional requirements (3-5), non-functional requirements with numbers, explicit out-of-scope list | Do you find the requirements that change the design, or list generic ones? |
| 6-10 | Capacity estimation | Read/write rates, peak, storage over the retention period, bandwidth, a sentence on what the numbers imply | Do the numbers drive a decision, or are they arithmetic for its own sake? |
| 10-15 | API and data model | 3-6 endpoints or events, entities with keys, access patterns | Does the data model match the access patterns? |
| 15-25 | High-level design | Boxes and arrows for the main flow, drawn while you talk | Is the design simple enough to reason about and complete enough to work? |
| 25-45 | Deep dives | 2-3 areas chosen with the interviewer: partitioning, consistency, hot spots, idempotency, failure handling | Depth, trade-off reasoning, awareness of failure |
| 45-55 | Change or failure injection | Response to "traffic is 10x", "this region is gone", "the cache is cold" | Do you adapt the design or defend the original? |
| 55-60 | Summary | What you built, the main trade-offs, what you would do next with more time | Can you communicate the design to someone who was not in the room? |

For a 45 minute round, compress the deep dives to 15 minutes and keep scoping short. Running out of time before failure handling is the most common way strong engineers lose Staff signal.

## Phase notes

### Scope

Ask questions that change the design, and say why you are asking. "How many daily active users?" matters only if the answer moves you between a single database and a partitioned one. "Is this read-heavy or write-heavy?" matters because it decides caching and fan-out strategy.

Write the requirements where both of you can see them. When the interviewer later changes a requirement, point back to the list and say what changes.

Good scoping questions:
- Who are the clients, and are they trusted? (Decides auth, rate limiting, abuse handling.)
- What does correctness mean here? Is a stale read acceptable? Is a duplicate write acceptable?
- What is the scale in the dimension that hurts: users, requests, data volume, fan-out, or geographic spread?
- What is explicitly not needed? (Analytics, admin tooling, billing.)

### Estimation

Estimate only what informs a decision. A useful estimate ends with a sentence like: "At 4,000 reads per second peak with a small working set, one primary with read replicas and a cache is enough; partitioning is driven by storage growth, not throughput."

Show the arithmetic. Interviewers notice when a candidate produces a number without showing where it came from. See [capacity estimation method](../capacity-estimation/method.md).

### API and data model

Define the contract before drawing boxes. The data model should be organized around the queries the system must serve, especially for key-value and wide-column stores. Say which field is the partition key and why.

### High-level design

Draw the simplest design that satisfies the requirements, then improve it in response to the numbers and the interviewer's questions. Starting with Kafka, Redis, a service mesh and three databases signals that you reach for components before understanding the problem.

Narrate decisions as you draw: "Redirects are read-only lookups by short code, so I put a cache in front of the key-value store and accept a short window of staleness after deletes."

### Deep dives

Let the interviewer choose when they offer, but have two or three areas ready that show depth for this problem. For a URL shortener it might be code generation and collisions; for payments, idempotency and ledger correctness; for a feed, fan-out strategy.

In each deep dive:
1. State the problem precisely.
2. Give two or three realistic options.
3. Choose one and say what you give up.
4. Say how you would know the choice was wrong in production (the metric or symptom).

### Change and failure

When the interviewer changes the problem, do not restart. Identify which assumption broke, which components are affected, and what you would change first. Staff candidates treat the change as new information; weaker candidates treat it as an attack on their design.

### Summary

Two or three sentences: the design, the decision that mattered most, and the biggest open risk. If you skipped something deliberately, say so.

## Habits that cost Staff signal

- Spending 15 minutes on requirements and never reaching failure modes.
- Naming technologies instead of explaining mechanisms ("we use Kafka" instead of "we need a durable log so consumers can replay after a failure").
- Treating consistency as a binary choice without saying which operations need which guarantee.
- Ignoring the interviewer. If they ask about a hot key, they are telling you where the points are.
- Never stating a trade-off. Every real decision gives something up; if you cannot name it, you have not made a decision yet.

Next: [requirements and scope](requirements-and-scope.md), [evaluation rubric](evaluation-rubric.md).
