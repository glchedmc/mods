#!/bin/bash
# 26.3 -> 26.4: port.sh + minecraft_dep + the version-specific Ver.java
set -e
/workspace/port-26.4/port.sh laptop > /dev/null
D=/workspace/port-26.4/laptop
sed -i 's/^minecraft_dep=.*/minecraft_dep=~26.4/' $D/gradle.properties
cp /workspace/laptop/ver-26.4/Ver.java $D/src/client/java/dev/glchd/laptop/client/Ver.java
rm -rf $D/ver-26.4 $D/shots
# screenshots and results go to the 26.3 project's shots folder (files are tagged with the version)
sed -i 's#/workspace/port-26.4/laptop/shots#/workspace/laptop/shots#g' $D/build.gradle $D/run-gametest.sh
cat >> $D/build.gradle <<'EOF'

loom {
	runs {
		configureEach {
			vmArg "-Drenderpearl.vulkan.allowcpudevice=true"
		}
	}
}
EOF
