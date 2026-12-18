#!/usr/bin/env bash
# Builds the calculator with javac and runs the standalone test suite. No Maven or Gradle needed.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf out
mkdir -p out
javac --release 21 -Xlint:all -Werror -d out \
  src/main/java/dev/prodrescue/capacity/*.java \
  src/test/java/dev/prodrescue/capacity/*.java
java -cp out dev.prodrescue.capacity.EstimateTest
