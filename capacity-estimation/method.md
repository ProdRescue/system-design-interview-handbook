# Capacity estimation method

Estimation in a design round is not about precision. It is about finding which resource runs out first: throughput, storage, bandwidth, memory, connections, or the operational capacity of the team. The numbers only matter if they change a decision.

## Conventions used in this handbook

- One day is 86,400 seconds. Rounding to 100,000 is common in interviews and makes you about 16% high (100,000 / 86,400 = 1.157). Either is fine if you say which one you use.
- Storage is decimal: 1 KB = 1,000 bytes, 1 GB = 10^9 bytes, 1 TB = 10^12 bytes.
- Bandwidth is in bits per second, because network links are sold and sized in bits.
- Peak is average multiplied by a peak factor. Use 2-3x for consumer traffic with a daily cycle unless the interviewer gives a better number; state the assumption.

## Step 1: Convert volume to rates

~~~
average per second = events per day / 86,400
peak per second    = average per second x peak factor
~~~

Useful anchor: 1 million events per day is about 11.6 per second. 100 million per day is about 1,157 per second. 1 billion per day is about 11,574 per second.

Split reads and writes. A 100:1 read/write ratio means reads dominate capacity planning, but writes often dominate correctness concerns.

## Step 2: Storage over the retention period

~~~
raw bytes   = records x bytes per record
total bytes = raw bytes x replication factor x overhead factor
~~~

Include what people forget: indexes, metadata, tombstones, replicas, and derived data such as caches and search indexes. A 500 byte record with 3 replicas and 30% overhead occupies 1,950 bytes.

Estimate bytes per record from the fields, and say so: "short code 7 bytes, long URL 200 bytes on average, owner, timestamps and flags, rounded up to 500 bytes".

## Step 3: Bandwidth

~~~
bits per second = requests per second x bytes per request x 8
~~~

Bandwidth rarely decides the design for small JSON APIs. It matters for media, large payloads, cross-region replication and fan-out to many consumers.

## Step 4: Memory and cache

~~~
cache bytes = working set items x bytes per item
~~~

Estimate the working set, not the whole dataset. If 20% of items receive 80% of reads, caching that 20% may be enough. Then check whether the working set fits in memory on a realistic number of cache nodes.

## Step 5: Concurrency and pools (Little's law)

~~~
concurrent requests = arrival rate x average time in system
~~~

A service receiving 2,000 requests per second where each request holds a database connection for 25 ms needs about 50 connections in steady state. If the database slows to 250 ms per query, the same arrival rate needs 500 connections, which is how a slow dependency exhausts a pool and turns into an outage. This link between latency and pool sizing is one of the most useful things to mention in a failure discussion.

## Step 6: Node counts with headroom

~~~
nodes = ceil(peak per second / (capacity per node x (1 - headroom)))
~~~

Keep headroom for failures and rolling deploys. With 30% headroom, a node rated for 5,000 requests per second contributes 3,500.

Treat "capacity per node" as an assumption to be validated by load testing, not a fact. Say that.

## Step 7: Availability arithmetic

- Independent replicas, any one sufficient: `1 - (1 - a)^n`. Two replicas at 99% give 99.99%.
- Dependencies in series, all required: multiply. Three dependencies at 99.9% give about 99.7%.
- Downtime budget per year: `(1 - availability) x 365.25 x 24 x 60` minutes. 99.9% allows about 526 minutes per year; 99.99% about 52.6 minutes.

The series formula is why adding dependencies lowers availability unless each one is redundant or optional.

## Step 8: End with the implication

Finish with one or two sentences:
- Which resource is the constraint?
- Which design decision follows from it?

Example: "Writes are about 39 per second and reads about 3,900 per second. Throughput does not force sharding; 6 billion records over five years (about 12 TB with replication) is manageable on a modest cluster, so I would start with a primary, replicas and a cache, and choose a partition key now so sharding later does not require a data migration."

## Latency numbers worth knowing as orders of magnitude

These are rough orders of magnitude for reasoning, not measurements of any specific system. Hardware changes them over time.

| Operation | Order of magnitude |
|---|---|
| Main memory reference | ~100 ns |
| Read 1 MB sequentially from memory | ~10-100 us |
| Round trip within a datacenter | ~0.5 ms |
| SSD random read | ~100 us |
| Read 1 MB sequentially from SSD | ~1 ms |
| Round trip across continents | ~100-150 ms |

Use them to compare options ("a cache hit avoids a disk read and possibly a cross-zone round trip"), not to predict exact latency.

Next: [worked examples](worked-examples.md), [calculator](calculator/README.md).
