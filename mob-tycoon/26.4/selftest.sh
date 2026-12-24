#!/bin/sh
# Plain-Java self-test of Mob Tycoon progression math, upgrade scaling, prestige, offline earnings, save/load, number formatting and the ~mty1~ protocol/queue/sprint logic.
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/mobtycoon/core/*.java src/selftest/java/dev/glchd/mobtycoon/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.mobtycoon.selftest.SelfTest
rm -rf "$OUT"
