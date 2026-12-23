#!/bin/bash
# usage: run-gametest.sh [display]   (one Minecraft at a time on the box: flock /workspace/mc-test.lock)
cd "$(dirname "$0")"
export JAVA_HOME=/workspace/mc/jdk-25.0.5+8
export PATH="$JAVA_HOME/bin:$PATH"
D=${1:-151}
export DISPLAY=:$D
export VK_ICD_FILENAMES=/workspace/vk/lvp.json
export LIBGL_ALWAYS_SOFTWARE=1
MC=$(grep '^minecraft_version=' gradle.properties | cut -d= -f2)
mkdir -p /workspace/port-26.4/minecraft-chess/shots
rm -f /tmp/.X$D-lock
Xvfb :$D -screen 0 1280x720x24 -ac +extension GLX +render -noreset >/tmp/chess-xvfb-$D.log 2>&1 &
XP=$!
sleep 1
./gradlew --no-daemon runClientGameTest $EXTRA_GRADLE --console=plain > /workspace/port-26.4/minecraft-chess/shots/gametest-$MC.log 2>&1
RC=$?
true
kill $XP 2>/dev/null
echo "exit $RC"
exit $RC
