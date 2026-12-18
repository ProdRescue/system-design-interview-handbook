# Worked capacity estimates

Four estimates, one per design in this handbook, with every step shown. The same numbers appear in the design documents. Commands use the [calculator](calculator/README.md) so you can reproduce each result.

## 1. URL shortener

Assumptions: 100 million new short links per month, 30 day month, read/write ratio 100:1, 3x peak, 500 bytes per record, 5 year retention, replication factor 3, 30% storage overhead.

**Writes**
~~~
per month  = 100,000,000
per day    = 100,000,000 / 30            = 3,333,333
per second = 3,333,333 / 86,400         = 38.6 writes/s
~~~

**Reads**
~~~
average    = 38.6 x 100                 = 3,858 reads/s
peak       = 3,858 x 3                  = 11,574 reads/s
~~~

**Storage**
~~~
records    = 100,000,000 x 12 x 5       = 6,000,000,000
raw        = 6,000,000,000 x 500 B      = 3 TB
total      = 3 TB x 3 x 1.3             = 11.7 TB
~~~

~~~
java -cp out dev.prodrescue.capacity.Cli storage --records 6000000000 --bytes 500 --replication 3 --overhead 1.3
raw:   3 TB
total: 11.7 TB (replication 3, overhead x1.3)
~~~

**Redirect bandwidth at peak**
~~~
11,574 reads/s x 500 B x 8              = 46.3 Mbit/s
~~~

**Implication:** neither throughput nor bandwidth is hard. Storage is moderate. The design should optimize read latency and availability, and pick a partition key (the short code) that spreads reads evenly.

## 2. News feed

Assumptions: 50 million daily active users (DAU), each loads the feed 10 times per day, each post is delivered to 200 followers on average, each user creates 0.2 posts per day, 3x peak.

**Feed reads**
~~~
per day    = 50,000,000 x 10            = 500,000,000
average    = 500,000,000 / 86,400       = 5,787 reads/s
peak       = 5,787 x 3                  = 17,361 reads/s
~~~

**Posts and fan-out writes**
~~~
posts/day  = 50,000,000 x 0.2           = 10,000,000   (116 posts/s)
fan-out    = 10,000,000 x 200           = 2,000,000,000 deliveries/day
average    = 2,000,000,000 / 86,400     = 23,148 writes/s
peak       = 23,148 x 3                 = 69,444 writes/s
~~~

**Feed cache memory**, if each user keeps 500 post IDs of 8 bytes plus 16 bytes of metadata per entry:
~~~
per user   = 500 x 24 B                 = 12,000 B
total      = 50,000,000 x 12,000 B      = 600 GB
~~~

**Implication:** fan-out writes outnumber posts by 200x. A single celebrity with 30 million followers turns one post into 30 million writes, so pure push fan-out needs a hybrid for high-follower accounts. 600 GB of feed cache fits on a small cluster of memory-optimized nodes.

## 3. Payment ledger

Assumptions: 20 million payment requests per day, 5x peak because of checkout bursts, each payment writes 1 payment row, 2 ledger entries and 1 idempotency record, average 400 bytes per row including indexes, 7 year retention, replication factor 3, 30% overhead.

**Payments**
~~~
average    = 20,000,000 / 86,400        = 231 payments/s
peak       = 231 x 5                    = 1,157 payments/s
~~~

**Row writes**
~~~
rows/payment = 1 + 2 + 1                = 4
peak writes  = 1,157 x 4                = 4,630 row writes/s
~~~

**Storage**
~~~
rows/day   = 20,000,000 x 4             = 80,000,000
rows/7y    = 80,000,000 x 365 x 7       = 204,400,000,000
raw        = 204,400,000,000 x 400 B    = 81.76 TB
total      = 81.76 TB x 3 x 1.3         = 318.9 TB
~~~

**Connection pool by Little's law**, if each payment holds a database connection for 20 ms at peak:
~~~
concurrency = 1,157 x 0.020             = 23 connections
~~~
If lock contention pushes that to 400 ms:
~~~
concurrency = 1,157 x 0.400             = 463 connections
~~~

**Implication:** throughput is modest for a relational database, but storage over seven years and correctness under retries dominate. Partition by merchant for locality, archive old ledger entries to cheaper storage, and size pools for the degraded case, not the happy path.

## 4. Distributed rate limiter

Assumptions: 200,000 API requests per second at peak across the fleet, 40 gateway instances, 10 million distinct rate-limit keys active per hour.

**Checks per gateway**
~~~
per gateway = 200,000 / 40              = 5,000 checks/s
~~~

**Central counter store load**, if every check updates the central store:
~~~
operations  = 200,000 per second
~~~

Batching reduces this. If each gateway aggregates counts per key and syncs every 100 ms, the central operations per second equal the number of distinct keys changed in that window across gateways, divided by 0.1. If 40,000 key-gateway pairs change per 100 ms window, that is 400,000 operations per second, which is worse than one per request. So sync intervals and batching must be tuned, and batching across keys in one round trip matters more than the interval alone.

**Counter memory**, token bucket state of about 32 bytes per key plus key and overhead, about 100 bytes:
~~~
10,000,000 x 100 B                      = 1 GB
~~~

**Implication:** the limiter's own state is small. The constraint is latency added to every request and the load on the central store, which argues for local decisions with periodic reconciliation and a defined tolerance for overshoot.

## Cross-check habit

After any estimate, check one order-of-magnitude sanity point:
- Is the per-second rate plausible for the stated daily volume? (1M/day is about 12/s.)
- Does storage per year match records per year times record size?
- Did replication get counted?
