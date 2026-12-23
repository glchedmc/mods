#!/bin/sh
# Plain-Java self-test of the Weather Forecast maths, multiplayer tracker, alerts and config (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON="${GSON:-/home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.13.1/}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/weatherforecast/core/*.java src/selftest/java/dev/glchd/weatherforecast/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.weatherforecast.selftest.SelfTest
rm -rf "$OUT"
