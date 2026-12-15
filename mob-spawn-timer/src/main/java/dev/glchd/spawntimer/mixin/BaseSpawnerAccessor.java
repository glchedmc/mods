package dev.glchd.spawntimer.mixin;

import net.minecraft.world.level.BaseSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BaseSpawner.class)
public interface BaseSpawnerAccessor {
	@Accessor("spawnDelay")
	int spawntimer$getSpawnDelay();

	@Accessor("minSpawnDelay")
	int spawntimer$getMinSpawnDelay();

	@Accessor("maxSpawnDelay")
	int spawntimer$getMaxSpawnDelay();

	@Accessor("requiredPlayerRange")
	int spawntimer$getRequiredPlayerRange();
}
