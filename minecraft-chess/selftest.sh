#!/bin/sh
# Plain-Java self-test of the chess rules, AI, Elo, stats, clock and whisper protocol (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -d "$OUT" src/client/java/dev/glchd/chess/core/*.java src/selftest/java/dev/glchd/chess/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT" dev.glchd.chess.selftest.SelfTest
rm -rf "$OUT"
