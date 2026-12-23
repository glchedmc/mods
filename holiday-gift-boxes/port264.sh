#!/bin/bash
# Rebuilds the 26.4 port in /workspace/port-26.4/holiday-gift-boxes from this 26.3 project
# (port.sh retargets Gradle + runs the 26.4 codemod on the ui-kit screen; no other version-specific code).
set -e
/workspace/port-26.4/port.sh holiday-gift-boxes > /dev/null
D=/workspace/port-26.4/holiday-gift-boxes
sed -i 's/^minecraft_dep=.*/minecraft_dep=~26.4/' $D/gradle.properties
sed -i 's#holiday-snow-and-lights#holiday-gift-boxes#g' $D/port264.sh 2>/dev/null || true
rm -f $D/port264.sh
