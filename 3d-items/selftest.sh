#!/bin/sh
# Plain-Java self-test of 3D Items: generated 3D models, texture references vs the vanilla jar + atlas, config, categories, thickness maths.
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}"
GSON=$(ls /home/box/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/*/*/gson-*.jar | grep -v sources | head -1)
MCVER=$(grep '^minecraft_version=' gradle.properties | cut -d= -f2)
VANILLA=$(ls .gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-clientOnly-*/$MCVER/*.jar 2>/dev/null | head -1)
if [ -z "$VANILLA" ]; then
  if [ "$MCVER" = "26.4" ]; then VANILLA=/workspace/items3d-work/mc264.jar; else VANILLA=/workspace/items3d-work/mc263.jar; fi
fi
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -cp "$GSON" -d "$OUT" src/client/java/dev/glchd/items3d/core/*.java src/selftest/java/dev/glchd/items3d/selftest/SelfTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$GSON" dev.glchd.items3d.selftest.SelfTest src/main/resources "$VANILLA"
rm -rf "$OUT"
