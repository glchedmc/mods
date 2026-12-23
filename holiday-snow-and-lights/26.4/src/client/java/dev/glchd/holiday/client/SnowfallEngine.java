package dev.glchd.holiday.client;

import dev.glchd.holiday.core.HolidayConfig;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;

/** Gentle client-only snowflake particles around the player. */
public final class SnowfallEngine {
	private static final Random RNG = new Random();
	private static double carry;

	private SnowfallEngine() {
	}

	static void tick(Minecraft mc) {
		HolidayConfig c = HolidayConfigStore.get();
		if (!c.enabled || !c.snow || mc.level == null || mc.player == null) {
			return;
		}
		Level level = mc.level;
		if (c.snowOnlyOverworld && level.dimension() != Level.OVERWORLD) {
			return;
		}
		if (c.snowSkipWhenSnowing && level.isRaining() && level.precipitationAt(mc.player.blockPosition()) == net.minecraft.world.level.biome.Biome.Precipitation.SNOW) {
			return; // vanilla is already snowing here
		}
		carry += 7.0 * c.snowDensity;
		int n = (int) carry;
		carry -= n;
		double px = mc.player.getX(), py = mc.player.getEyeY(), pz = mc.player.getZ();
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		for (int i = 0; i < n; i++) {
			double a = RNG.nextDouble() * Math.PI * 2;
			double r = 2.0 + Math.sqrt(RNG.nextDouble()) * 16.0;
			double x = px + Math.cos(a) * r;
			double z = pz + Math.sin(a) * r;
			double y = py + 3.0 + RNG.nextDouble() * 7.0;
			if (c.snowOnlyOutdoors) {
				mp.set(x, y, z);
				if (!level.canSeeSky(mp)) {
					continue;
				}
			}
			level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, (RNG.nextDouble() - 0.5) * 0.02, -0.04 - RNG.nextDouble() * 0.03, (RNG.nextDouble() - 0.5) * 0.02);
		}
	}
}
