# Evaluation rubric: Senior, Staff and Principal signals

Companies use different leveling systems and different rubrics. What follows is a synthesis of the signals that commonly separate levels in system design rounds. It is not any company's official rubric. Use it to review your own practice sessions: record yourself or write down what you said, then score each dimension.

## Dimensions

| Dimension | Senior signal | Staff signal | Principal signal |
|---|---|---|---|
| Scope | Gathers requirements and restates the problem | Identifies the requirement that dominates the design and states assumptions explicitly | Challenges the problem itself when the stated goal conflicts with constraints; proposes a narrower or different problem if that serves users better |
| Estimation | Computes QPS and storage correctly | Uses estimates to make or rule out decisions; states which number is uncertain | Reasons about cost, growth over years and organizational capacity to operate the system |
| Architecture | Produces a working design with standard components | Keeps the design as simple as the requirements allow; justifies each component by a requirement | Considers how the design fits existing systems, migration paths and long-term evolution |
| Data | Chooses a database and schema | Designs around access patterns, partition keys, hot spots and data lifecycle | Considers data ownership across teams, governance and retention obligations |
| Trade-offs | Mentions pros and cons when asked | Names the trade-off for each major decision unprompted and says what would change the decision | Weighs trade-offs across teams and time, including reversibility of decisions |
| Failure | Mentions retries and replication | Walks through concrete failures: node loss, dependency slowness, duplicate requests, regional outage | Considers correlated failures, blast radius, disaster recovery testing and operational readiness |
| Change | Adjusts the design when asked | Treats requirement changes as new information, finds affected assumptions quickly | Anticipates likely future changes and designs so they are cheap |
| Communication | Explains the design clearly | Leads the conversation, checks alignment, summarizes decisions | Communicates to engineers and non-engineers, frames decisions for stakeholders |

## How to score a practice session

Score each dimension 1 to 4:
1. Missing or incorrect.
2. Present but generic.
3. Specific to the problem, with reasoning.
4. Specific, with trade-offs and failure awareness, and connected to the rest of the design.

A Staff-level session usually scores 3 or 4 on trade-offs, failure and change, not only on architecture. A candidate with a clean architecture but no failure discussion often lands at Senior.

## Signals interviewers write down

Interview feedback tends to quote specific moments. These are the kinds of moments that read as Staff level:
- "Asked whether duplicate payment requests were possible before designing the API, then made idempotency keys part of the contract."
- "Estimated that storage, not throughput, forces partitioning, and chose the shard key based on the read path."
- "When told the cache was down, computed the load that would hit the database and proposed request coalescing."

And moments that read as below level:
- "Listed components without explaining why each was needed."
- "Said the system is consistent and available without discussing partitions."
- "Did not consider what happens when a downstream service is slow."

## Practice loop

1. Pick a design from [designs](../designs/01-url-shortener-at-scale.md).
2. Run 45 minutes with a timer, speaking out loud, drawing as you go.
3. Score yourself on the eight dimensions.
4. Compare against the worked design, focusing on the follow-up questions.
5. Repeat the same design a week later and compare scores.
