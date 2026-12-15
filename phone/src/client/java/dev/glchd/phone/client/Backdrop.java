package dev.glchd.phone.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import org.joml.Vector3fc;

/** The scenery behind the selfie: the real sky and fog colour where you stand, and ground in the colour of the biome's grass. */
final class Backdrop {
	private Backdrop() {
	}

	private static int rgb(Vector3fc v) {
		int r = Math.max(0, Math.min(255, (int) (v.x() * 255f)));
		int g = Math.max(0, Math.min(255, (int) (v.y() * 255f)));
		int b = Math.max(0, Math.min(255, (int) (v.z() * 255f)));
		return (r << 16) | (g << 8) | b;
	}

	private static int scale(int rgb, float k) {
		int r = Math.min(255, (int) ((rgb >> 16 & 255) * k));
		int g = Math.min(255, (int) ((rgb >> 8 & 255) * k));
		int b = Math.min(255, (int) ((rgb & 255) * k));
		return (r << 16) | (g << 8) | b;
	}

	static void draw(GuiGraphicsExtractor g, Minecraft mc, int x0, int y0, int x1, int y1) {
		int sky = 0x78A7FF;
		int fog = 0xC0D8FF;
		try {
			var probe = mc.gameRenderer.mainCamera().attributeProbe();
			sky = rgb(probe.getValue(EnvironmentAttributes.SKY_COLOR, 1.0f));
			fog = rgb(probe.getValue(EnvironmentAttributes.FOG_COLOR, 1.0f));
		} catch (RuntimeException ignored) {
		}
		float lum = ((sky >> 16 & 255) * 0.3f + (sky >> 8 & 255) * 0.59f + (sky & 255) * 0.11f) / 255f;
		float k = Math.max(0.3f, Math.min(1f, 0.3f + lum * 0.9f));
		int ground = 0x5E9A3C;
		if (mc.level != null && mc.player != null) {
			if (mc.level.dimension() == Level.NETHER) {
				ground = 0x5A1E1E;
				k = 1f;
			} else if (mc.level.dimension() == Level.END) {
				ground = 0xD8D8A0;
				k = Math.max(k, 0.45f);
			} else {
				try {
					ground = BiomeColors.getAverageGrassColor(mc.level, mc.player.blockPosition()) & 0xFFFFFF;
				} catch (RuntimeException ignored) {
				}
			}
		}
		int hz = y0 + (y1 - y0) * 60 / 100;
		g.fillGradient(x0, y0, x1, hz, 0xFF000000 | sky, 0xFF000000 | fog);
		int gnd = scale(ground, k);
		g.fillGradient(x0, hz, x1, y1, 0xFF000000 | gnd, 0xFF000000 | scale(gnd, 0.55f));
		g.fill(x0, hz - 1, x1, hz + 1, 0x33FFFFFF);
	}
}
