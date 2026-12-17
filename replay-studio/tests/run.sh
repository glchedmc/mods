#!/bin/bash
# Pure-Java tests for the core package (no Minecraft needed): ./tests/run.sh
set -e
cd "$(dirname "$0")/.."
J=${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}/bin
rm -rf /tmp/replaystudio-tests && mkdir -p /tmp/replaystudio-tests
$J/javac -d /tmp/replaystudio-tests src/main/java/dev/glchd/replaystudio/core/*.java tests/CoreTests.java
$J/java -cp /tmp/replaystudio-tests CoreTests
