#!/bin/sh
# Plain-Java self-test of Ocean Battleship placement, shots, win detection, AI difficulties, salvo mode and config/stats (no Minecraft launch).
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/oceanbattleship/core/*.java src/selftest/java/dev/glchd/oceanbattleship/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.oceanbattleship.selftest.SelfTest
rm -rf "$OUT"
