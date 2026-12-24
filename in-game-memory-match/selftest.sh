#!/bin/sh
# Plain-Java self-test of In-Game Memory Match decks (sizes/themes/seeds), solo board rules (flips, matches, mismatches,
# peek timer, combos, scoring), online 1v1 turn rules and tie games, the ~mmt1~ multiplayer protocol, queue pairing,
# online match simulation and config/stats persistence (no Minecraft launch).
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/memorymatch/core/*.java src/selftest/java/dev/glchd/memorymatch/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.memorymatch.selftest.SelfTest
rm -rf "$OUT"
