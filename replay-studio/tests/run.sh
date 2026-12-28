#!/bin/bash
# Pure-Java tests for the core package (no Minecraft needed): ./tests/run.sh
set -e
cd "$(dirname "$0")/.."
J=${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}/bin
rm -rf /tmp/replaystudio-tests-$(basename "$PWD") && mkdir -p /tmp/replaystudio-tests-$(basename "$PWD")
GSON=$(find ~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson -name "gson-*.jar" ! -name "*sources*" | sort | tail -1)
$J/javac -cp "$GSON" -d /tmp/replaystudio-tests-$(basename "$PWD") src/main/java/dev/glchd/replaystudio/core/*.java src/main/java/dev/glchd/replaystudio/social/*.java tests/CoreTests.java
$J/java -cp "/tmp/replaystudio-tests-$(basename "$PWD"):$GSON" CoreTests
