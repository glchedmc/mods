package dev.glchd.seedmap.seed;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Loads vanilla's own world generation data (biomes, noise settings, density functions, world presets) from the
 * game's built-in data pack - exactly the way the game does it when it creates a world - so the seed map can run
 * the real generator locally without needing a server.
 */
public final class VanillaWorldgen {
	private static volatile CompletableFuture<VanillaWorldgen> INSTANCE;

	public final RegistryAccess.Frozen registries;
	/** Static (blocks, items...) + world registries together. */
	public RegistryAccess.Frozen full;
	public final HolderLookup.Provider lookup;
	public final net.minecraft.server.packs.resources.ResourceManager resources;
	private volatile net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates;

	private VanillaWorldgen(RegistryAccess.Frozen registries, HolderLookup.Provider lookup, net.minecraft.server.packs.resources.ResourceManager resources) {
		this.resources = resources;
		this.registries = registries;
		this.lookup = lookup;
	}

	/** Loads (once) on the given executor. */
	public static synchronized CompletableFuture<VanillaWorldgen> get(Executor executor) {
		if (INSTANCE == null) {
			INSTANCE = CompletableFuture.supplyAsync(() -> {
				try {
					return loadBlocking(executor);
				} catch (Exception e) {
					throw new RuntimeException(e);
				}
			}, executor);
		}
		return INSTANCE;
	}

	private static VanillaWorldgen loadBlocking(Executor executor) throws Exception {
		net.minecraft.server.packs.repository.PackRepository repo = ServerPacksSource.createVanillaTrustedRepository();
		repo.reload();
		repo.setSelected(List.of("vanilla"));
		{
			// kept open for the lifetime of the game: structure templates are read from it lazily
			CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, repo.openAllSelected());
			LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
			List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
			RegistryAccess.Frozen loadCtx = layers.getAccessForLoading(RegistryLayer.WORLD);
			List<HolderLookup.RegistryLookup<?>> ctx = TagLoader.buildUpdatedLookups(loadCtx, tags);
			RegistryAccess.Frozen world = RegistryDataLoader.load(resources, ctx, RegistryDataLoader.WORLD_REGISTRIES, executor).get();
			List<HolderLookup.RegistryLookup<?>> all = Stream.concat(ctx.stream(), world.listRegistries()).toList();
			VanillaWorldgen vw = new VanillaWorldgen(world, HolderLookup.Provider.create(all.stream()), resources);
			vw.full = layers.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
			return vw;
		}
	}

	/** Template manager over vanilla's structure files (villages etc. need their piece sizes). */
	public synchronized net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates(java.nio.file.Path scratch) throws java.io.IOException {
		if (templates == null) {
			java.nio.file.Files.createDirectories(scratch);
			var access = net.minecraft.world.level.storage.LevelStorageSource.createDefault(scratch).createAccess("templates");
			templates = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager(resources, access,
				net.minecraft.util.datafix.DataFixers.getDataFixer(), net.minecraft.core.registries.BuiltInRegistries.BLOCK);
		}
		return templates;
	}

	public Optional<LevelStem> stem(ResourceKey<WorldPreset> preset, ResourceKey<LevelStem> dimension) {
		Optional<Holder.Reference<WorldPreset>> p = registries.lookupOrThrow(Registries.WORLD_PRESET).get(preset);
		if (p.isEmpty()) {
			return Optional.empty();
		}
		Map<ResourceKey<LevelStem>, LevelStem> dims = p.get().value().createWorldDimensions().dimensions();
		return Optional.ofNullable(dims.get(dimension));
	}

	public static ResourceKey<WorldPreset> presetKey(String name) {
		return switch (name) {
			case "large_biomes" -> WorldPresets.LARGE_BIOMES;
			case "amplified" -> WorldPresets.AMPLIFIED;
			default -> WorldPresets.NORMAL;
		};
	}
}
