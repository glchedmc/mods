#!/bin/sh
# Plain-Java unit tests (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON:/home/box/.gradle/caches/fabric-loom/26.4/minecraft-merged.jar" -d "$OUT" src/main/java/dev/glchd/crumblingfootsteps/core/*.java src/selftest/java/dev/glchd/crumblingfootsteps/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON:/home/box/.gradle/caches/fabric-loom/26.4/minecraft-merged.jar" dev.glchd.crumblingfootsteps.selftest.SelfTest
rm -rf "$OUT"
