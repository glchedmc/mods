#!/bin/bash
# 26.3 -> 26.4: port.sh + minecraft dep + the version-specific files in ver-26.4/
set -e
/workspace/port-26.4/port.sh replay-studio > /dev/null
D=/workspace/port-26.4/replay-studio
P=$D/src/main/java/dev/glchd/replaystudio
sed -i 's/"minecraft": "~26.3"/"minecraft": "~26.4"/' $D/src/main/resources/fabric.mod.json
cp /workspace/replay-studio/ver-26.4/Ver.java $P/Ver.java
cp /workspace/replay-studio/ver-26.4/LevelRendererMixin.java $P/mixin/LevelRendererMixin.java
cp /workspace/replay-studio/ver-26.4/ChunkSectionsMixin.java $P/mixin/ChunkSectionsMixin.java
rm -rf $D/ver-26.4 $D/port264.sh
