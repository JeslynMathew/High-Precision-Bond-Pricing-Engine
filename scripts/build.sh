#!/bin/sh
# Compiles main + test sources and packages build/yubi-pricing.jar. JDK 21 only; no downloads, no dependencies.
set -eu
cd "$(dirname "$0")/.."
rm -rf build
mkdir -p build/classes build/test-classes
javac --release 21 -Xlint:all -d build/classes $(find src -name '*.java')
jar --create --file build/yubi-pricing.jar --main-class com.yubi.pricing.Main -C build/classes .
javac --release 21 -Xlint:all -cp build/classes -d build/test-classes $(find tests -name '*.java')
echo "build OK -> build/yubi-pricing.jar"
