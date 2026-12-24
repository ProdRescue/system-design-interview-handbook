# System Design Interview Handbook for Senior and Staff Engineers

Four fully worked system design interviews, written the way a Staff round is actually evaluated: the requirement that dominates the design, estimation that leads to a decision, the failure the interviewer injects at minute 45, and the follow-up questions that separate a correct answer from a convincing one.

Everything here is free to use, copy and adapt. It is a standalone resource, not a sample chapter.

## Contents

| Section | What it gives you |
|---|---|
| [Interview structure](framework/interview-structure.md) | A minute-by-minute plan for a 60 minute round, and the habits that cost Staff signal |
| [Requirements and scope](framework/requirements-and-scope.md) | How to turn vague goals into constraints that shape the design |
| [Evaluation rubric](framework/evaluation-rubric.md) | Senior vs Staff vs Principal signals across eight dimensions, with a scoring method |
| [Capacity estimation method](capacity-estimation/method.md) | Rates, storage, bandwidth, cache, Little's law, node counts, availability budgets |
| [Worked estimates](capacity-estimation/worked-examples.md) | Full arithmetic for each of the four designs |
| [Capacity calculator](capacity-estimation/calculator/README.md) | Java 21 command line tool with tests, to reproduce the arithmetic |
| [Designs](#the-four-designs) | URL shortener, news feed, payment ledger, distributed rate limiter |
| [Failure follow-ups](follow-ups/failure-questions.md) | "What happens when X breaks?" answered in a fixed detect, impact, contain, recover order |
| [Trade-off tables](follow-ups/tradeoff-tables.md) | The comparisons interviewers push on, and the question that decides each one |
| [ADR 0001](adr/0001-sql-vs-nosql-for-feed.md) | SQL vs NoSQL for feed storage |
| [ADR 0002](adr/0002-push-vs-pull-fanout.md) | Push vs pull vs hybrid fan-out |

## Why strong Senior engineers fail Staff design rounds

Most candidates who miss Staff level do not fail because they lack knowledge of caches, queues or databases. They fail in predictable places:

- **They list components instead of making decisions.** "API gateway, load balancer, Redis, Kafka, sharded database" describes a diagram, not a design. The interviewer is listening for why each piece is there and what it costs.
- **They estimate without consequence.** Correct arithmetic that does not change anything reads as a ritual.
- **They never discuss failure.** A design that works only when every dependency is healthy is a design for the demo.
- **They treat the interviewer's change as a challenge to win.** When the requirement changes, the Staff response is to find which assumption broke and what follows from it.
- **They run out of time before the follow-ups.** The follow-ups are where level is decided.

Each worked design below shows the difference explicitly, in a "weak answer vs Staff answer" table and in 9-10 follow-up questions with concrete answers.

## The four designs

| # | Design | Dominating concern | What it teaches |
|---|---|---|---|
| 1 | [URL shortener at scale](designs/01-url-shortener-at-scale.md) | Read latency and availability | Code generation without coordination, hot keys, cache loss at peak, deletes with caches in the path |
| 2 | [News feed fan-out](designs/02-news-feed-fanout.md) | Write amplification from fan-out | Push vs pull vs hybrid, the celebrity tail, outbox for lost events, end-to-end delivery checks |
| 3 | [Payment ledger with idempotency](designs/03-payment-ledger-idempotency.md) | Correctness under retries | Idempotency keys, unknown processor outcomes, double-entry records, webhook ordering, reconciliation |
| 4 | [Distributed rate limiter](designs/04-rate-limiter-distributed.md) | Accuracy vs latency on the hot path | Token buckets, local decisions with sync, fail-open vs fail-closed, autoscaling pitfalls |

Each design follows the same structure: requirements, capacity estimation with arithmetic, API and data model, Mermaid architecture and sequence diagrams, deep dives, failure modes, trade-off table, Staff follow-up questions, and a weak vs Staff comparison.

## Suggested ways to use this

**If your interview is in two weeks**
1. Read [interview structure](framework/interview-structure.md) and [requirements and scope](framework/requirements-and-scope.md).
2. Do design 1 out loud with a 45 minute timer before reading it.
3. Compare with the worked design, then score yourself with the [rubric](framework/evaluation-rubric.md).
4. Repeat with designs 2 to 4, one per day.

**If you are preparing over a longer period**
- Practise estimation separately with the [method](capacity-estimation/method.md) until the arithmetic is automatic.
- Use the [failure follow-ups](follow-ups/failure-questions.md) as drills: pick one, answer in two minutes, compare.
- Write your own ADR for one decision per design, using the [ADR examples](adr/0001-sql-vs-nosql-for-feed.md) as a format.

**If you review designs at work**
- The [trade-off tables](follow-ups/tradeoff-tables.md) and ADRs double as a review checklist for design documents.

## Reproducing the numbers

Every estimate in the designs is computed in [worked estimates](capacity-estimation/worked-examples.md). The Java 21 [calculator](capacity-estimation/calculator/README.md) reproduces them:

~~~bash
cd capacity-estimation/calculator
./run-tests.sh
java -cp out dev.prodrescue.capacity.Cli storage --records 6000000000 --bytes 500 --replication 3 --overhead 1.3
~~~

## Going deeper

This handbook works through four designs in depth. If you want a larger set to practise against, ProdRescue publishes [Staff System Design Interview Walkthroughs](https://store.prodrescueai.com/l/qjlaki?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=going-deeper), which covers 20 designs with 200 follow-up answers, and the [Senior Interview Operating System](https://store.prodrescueai.com/l/oordy?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=going-deeper), which adds coding, behavioral and company-specific preparation for the whole loop.

Related preparation covered by those materials:

- Opening the round with a structure: [System Design Interview Prep Kit](https://store.prodrescueai.com/l/ekqckb?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)
- Practising under time pressure: [System Design Mock Interview Kit](https://store.prodrescueai.com/l/mmxbl?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)
- Defending decisions: [System Design Tradeoffs Casebook](https://store.prodrescueai.com/l/jwtmh?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)
- Failure questions: [Reliability and Failure Modes for System Design Interviews](https://store.prodrescueai.com/l/reliability-failure-modes?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)
- Decision records: [Architecture Decision Record Examples](https://store.prodrescueai.com/l/qktrrh?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)
- Backend deep dives: [Backend Interview Questions for Senior and Staff](https://store.prodrescueai.com/l/epkgqy?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)
- Free sample: [Free Senior Backend Engineer Starter Kit](https://store.prodrescueai.com/l/fdiown?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=related)

## Contributing

Corrections are welcome, especially arithmetic errors, unclear diagrams and technical inaccuracies. Open an issue with the file name and the passage, or send a pull request that explains the change. Please keep additions at Senior/Staff level and include reasoning, not just conclusions.

## License

[MIT](LICENSE)

---

ProdRescue: [ProdRescue store](https://store.prodrescueai.com?utm_source=github&utm_medium=readme&utm_campaign=system-design-interview-handbook&utm_content=footer) · [Medium](https://medium.com/@devrimozcay) · [Substack, The Engineering Insider](https://devrimozcay1.substack.com/)

For a comparison of system design interview prep for Senior and Staff loops, see [ProdRescue system design interview prep](https://www.prodrescueai.com/system-design-interview-prep). The full catalog is on the [ProdRescue playbooks and resources page](https://www.prodrescueai.com/resources).
