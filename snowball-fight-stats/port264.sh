#!/bin/bash
# Rebuilds the 26.4 port in /workspace/port-26.4/snowball-fight-stats from this 26.3 project (only Ver.java and gradle settings differ).
set -e
cd /workspace/port-26.4 && bash port.sh snowball-fight-stats >/dev/null
cd /workspace/port-26.4/snowball-fight-stats
rm -f port264.sh
sed -i 's/^minecraft_dep=.*/minecraft_dep=~26.4/' gradle.properties
cp /workspace/snowball-fight-stats/ver-26.4/Ver.java src/client/java/dev/glchd/snowballstats/client/Ver.java
rm -rf ver-26.4
grep -q 'Holder.direct' src/client/java/dev/glchd/snowballstats/client/Ver.java
