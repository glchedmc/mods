#!/bin/bash
# Rebuilds the 26.4 port in /workspace/port-26.4/winter-sky-and-aurora from this 26.3 project (only Ver.java and gradle settings differ).
set -e
cd /workspace/port-26.4 && bash port.sh winter-sky-and-aurora >/dev/null
cd /workspace/port-26.4/winter-sky-and-aurora
rm -f port264.sh
sed -i 's/^minecraft_dep=.*/minecraft_dep=~26.4/' gradle.properties
sed -i 's/SimpleSoundInstance.forUI(sound, pitch, volume)/SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), pitch, volume)/; s/(26.3 copy)/(26.4 copy)/' src/client/java/dev/glchd/winteraurora/client/Ver.java
grep -q 'Holder.direct' src/client/java/dev/glchd/winteraurora/client/Ver.java
