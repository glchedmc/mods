#!/bin/sh
# Plain-Java self-test of Mob Guess Who mobs & trait uniqueness, question elimination, Smart AI 50/50 split, simulated AI games,
# the ~mgw1~ multiplayer protocol, online match simulation, queue pairing and config/stats persistence (no Minecraft launch).
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/mobguesswho/core/*.java src/selftest/java/dev/glchd/mobguesswho/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.mobguesswho.selftest.SelfTest
rm -rf "$OUT"
