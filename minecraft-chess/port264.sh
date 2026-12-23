#!/bin/bash
# Rebuilds the 26.4 port in /workspace/port-26.4/minecraft-chess from this 26.3 project (only Ver.java and gradle settings differ).
set -e
cd /workspace/port-26.4 && bash port.sh minecraft-chess >/dev/null
cd /workspace/port-26.4/minecraft-chess
rm -f port264.sh
sed -i 's/^minecraft_dep=.*/minecraft_dep=~26.4/' gradle.properties
sed -i 's/SimpleSoundInstance.forUI(sound, pitch, volume)/SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), pitch, volume)/; s/(26.3 copy)/(26.4 copy)/' src/client/java/dev/glchd/chess/client/Ver.java
grep -q 'Holder.direct' src/client/java/dev/glchd/chess/client/Ver.java
