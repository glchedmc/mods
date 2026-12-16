#!/bin/bash
# 26.3 -> 26.4: port.sh + minecraft_dep + the version-specific Ver.java (textures, UI sound)
set -e
/workspace/port-26.4/port.sh phone-mod > /dev/null
D=/workspace/port-26.4/phone-mod
sed -i 's/^minecraft_dep=.*/minecraft_dep=~26.4/' $D/gradle.properties
cp /workspace/phone-mod/thumbs-26.4/Ver.java $D/src/client/java/dev/glchd/phone/client/Ver.java
# tests: screenshots and results still go to the 26.3 project's shots folder (files are tagged with the version)
sed -i 's#/workspace/port-26.4/phone-mod/shots#/workspace/phone-mod/shots#g' $D/build.gradle $D/run-gametest.sh
cat >> $D/build.gradle <<'EOF'

loom {
	runs {
		configureEach {
			vmArg "-Drenderpearl.vulkan.allowcpudevice=true"
		}
	}
}
EOF
# 26.4: GuiGraphicsExtractor.blit takes GuiPipeline (GuiPipeline.TEXTURED) instead of RenderPipeline
sed -i 's/com.mojang.renderpearl.api.pipeline.RenderPipeline/net.minecraft.client.gui.GuiPipeline/g; s/net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED/net.minecraft.client.gui.GuiPipeline.TEXTURED/g' $D/src/client/java/dev/glchd/phone/client/Held.java
