#!/bin/sh
# Plain-Java self-test of Santa Sleigh Sky config, flight path maths, sky timing/scheduler and command registration (no Minecraft launch). Usage: ./selftest.sh
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
BRIG=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.mojang/brigadier/*/*/brigadier-*.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$BRIG" ] || BRIG=/workspace/donut-server/libraries/com/mojang/brigadier/1.3.11/brigadier-1.3.11.jar
MC=".gradle/loom-cache/minecraftMaven/net/minecraft"
FAPI=$(ls /home/box/.gradle/caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api/*26.*/**/*.jar | grep -v sources | grep -v 26.4 | head -1)
LIBS="$(mktemp -d)/libs"; mkdir -p "$LIBS"; (cd "$LIBS" && "$JAVA_HOME/bin/jar" xf "$FAPI" META-INF/jars)
CP="/home/box/.gradle/caches/modules-2/files-2.1/com.mojang/datafixerupper/11.0.22/3c61a2e1ccacac02467cf86fbba804af62588b6b/datafixerupper-11.0.22.jar:/home/box/.gradle/caches/modules-2/files-2.1/org.jspecify/jspecify/1.0.0/7425a601c1c7ec76645a78d22b8c6a627edee507/jspecify-1.0.0.jar:/home/box/.gradle/caches/modules-2/files-2.1/org.slf4j/slf4j-api/2.0.17/d9e58ac9c7779ba3bf8142aff6c830617a7fe60f/slf4j-api-2.0.17.jar:$GSON:$BRIG:$(ls $MC/minecraft-common-*/*/*.jar | head -1):$(ls $MC/minecraft-clientOnly-*/*/*.jar | head -1):$FAPI:$LIBS/META-INF/jars/*:$(ls /home/box/.gradle/caches/modules-2/files-2.1/net.fabricmc/fabric-loader/*/*/*.jar 2>/dev/null | grep -v sources | head -1)"
flock /workspace/mc-test.lock ./gradlew classes --no-daemon -Dorg.gradle.jvmargs=-Xmx3G -q
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$OUT:build/classes/java/client:$CP" -d "$OUT" src/client/java/dev/glchd/santasleigh/core/*.java src/selftest/java/dev/glchd/santasleigh/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:build/classes/java/client:$CP" dev.glchd.santasleigh.selftest.SelfTest
rm -rf "$OUT"
