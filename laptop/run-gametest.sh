#!/bin/bash
# usage: run-gametest.sh [display]   (run under: flock /workspace/mc-test.lock ./run-gametest.sh)
cd "$(dirname "$0")"
export JAVA_HOME=/workspace/mc/jdk-25.0.5+8
export PATH="$JAVA_HOME/bin:$PATH"
D=${1:-157}
export DISPLAY=:$D
export VK_ICD_FILENAMES=/workspace/vk/lvp.json
export LIBGL_ALWAYS_SOFTWARE=1
MC=$(grep '^minecraft_version=' gradle.properties | cut -d= -f2)
mkdir -p /workspace/laptop/shots
rm -f /tmp/.X$D-lock
Xvfb :$D -screen 0 1280x720x24 -ac +extension GLX +render -noreset >/tmp/lt-xvfb-$D.log 2>&1 &
XP=$!
sleep 1
./gradlew --no-daemon runClientGameTest $EXTRA_GRADLE --console=plain > /workspace/laptop/shots/gametest-$MC.log 2>&1
RC=$?
kill $XP 2>/dev/null
echo "exit $RC"
exit $RC
