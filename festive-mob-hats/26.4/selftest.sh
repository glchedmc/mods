#!/bin/sh
# Plain-Java self-test of Festive Mob Hats config, categories, head offsets, UUID hat assignment and range filtering (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/festivemobhats/core/*.java src/selftest/java/dev/glchd/festivemobhats/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.festivemobhats.selftest.SelfTest
rm -rf "$OUT"
