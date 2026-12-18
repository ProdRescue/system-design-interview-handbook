
# Capacity calculator (Java 21)

A small command line calculator for the arithmetic in this handbook. It has no dependencies: build it with `javac` and run the tests with a standalone runner.

## Requirements

- JDK 21 or newer (`java -version`)
- bash (for `run-tests.sh`)

## Build and test

~~~bash
cd capacity-estimation/calculator
./run-tests.sh
~~~

Expected last line:

~~~
passed: 23, failed: 0
~~~

The script exits with a non-zero status if compilation fails or any check fails. CI runs the same script on every push and pull request.

Manual equivalent:

~~~bash
javac --release 21 -d out src/main/java/dev/prodrescue/capacity/*.java src/test/java/dev/prodrescue/capacity/*.java
java -cp out dev.prodrescue.capacity.EstimateTest
~~~

## Commands

~~~bash
# Rates: 100,000,000 events per day, 3x peak
java -cp out dev.prodrescue.capacity.Cli qps --per-day 100000000 --peak-factor 3
# average per second: 1157.41
# peak per second:    3472.22

# Storage: 6 billion records of 500 bytes, 3 replicas, 30% overhead
java -cp out dev.prodrescue.capacity.Cli storage --records 6000000000 --bytes 500 --replication 3 --overhead 1.3
# raw:   3 TB
# total: 11.7 TB (replication 3, overhead x1.3)

# Bandwidth
java -cp out dev.prodrescue.capacity.Cli bandwidth --rps 11574 --bytes 500

# Node count with 30% headroom
java -cp out dev.prodrescue.capacity.Cli nodes --peak 11574 --node-capacity 5000 --headroom 0.3
# nodes: 4

# Downtime budget for an availability target
java -cp out dev.prodrescue.capacity.Cli availability --target 0.999

# Little's law
java -cp out dev.prodrescue.capacity.Cli concurrency --rps 2000 --latency-ms 25
# concurrent requests: 50
~~~

Add `--rounded-day` to `qps` to divide by 100,000 seconds instead of 86,400.

## Code layout

~~~
src/main/java/dev/prodrescue/capacity/Estimate.java     # pure functions for the math
src/main/java/dev/prodrescue/capacity/Cli.java          # argument parsing and output
src/test/java/dev/prodrescue/capacity/EstimateTest.java
run-tests.sh
~~~
