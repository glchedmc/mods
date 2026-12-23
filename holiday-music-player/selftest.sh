#!/bin/sh
# Plain-Java self-test of the Holiday Music Player pitch math, songs, sequencer and config (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/holidaymusic/core/*.java src/selftest/java/dev/glchd/holidaymusic/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.holidaymusic.selftest.SelfTest
rm -rf "$OUT"
