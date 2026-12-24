#!/bin/sh
# Plain-Java self-test of In-Game Pixel Art Studio canvas tools, palette, gallery, PNG export, Pictionary rules and ~pas1~ protocol/queue.
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/pixelartstudio/core/*.java src/selftest/java/dev/glchd/pixelartstudio/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -Djava.awt.headless=true -cp "$OUT:$GSON:src/main/resources" dev.glchd.pixelartstudio.selftest.SelfTest
rm -rf "$OUT"
