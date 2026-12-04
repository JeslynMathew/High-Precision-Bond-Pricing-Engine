#!/bin/sh
# Runs the whole automated suite (unit, edge-case, randomized invariant, concurrency, HTTP). Exit code 1 on any failure.
set -eu
cd "$(dirname "$0")/.."
java -cp build/classes:build/test-classes com.yubi.testkit.TestRunner build/test-classes
