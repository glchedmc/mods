#!/bin/sh
# Plain-Java self-test of the scanner/aggregator (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON="$(find "$HOME/.gradle/caches/modules-2" -name 'gson-2.*.jar' | sort | tail -1)"
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -d "$OUT" -cp "$GSON" src/client/java/dev/glchd/wrapped/core/*.java src/selftest/java/dev/glchd/wrapped/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.wrapped.selftest.SelfTest
rm -rf "$OUT"
