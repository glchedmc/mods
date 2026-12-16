package dev.glchd.laptop.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.laptop.LaptopMod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/**
 * The Find My map: a small square of terrain around you. Explored ground comes from the client world (always works);
 * when the seed is known, the rest is filled with terrain predicted by vanilla's own noise generator on a background
 * thread (a light version of the Seed Map mod's approach). Client-only: nothing is asked of the server.
 */
public final class TerrainMap {
	public static final int N = 96;
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "laptop-findmy-map");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});

	/** Current grid: world block at pixel (i, j) = (x0 + i * step, z0 + j * step). */
	private static int x0, z0, step = 0;
	private static String dim = "";
	private static final int[] explored = new int[N * N];
	private static volatile int[] seeded = new int[N * N];
	private static int scanPos;
	private static volatile int job;
	/** bumped when the seed or dimension changes (separate from job, which also moves with the view) */
	private static volatile int genJob;
	public static volatile String seedStatus = "";
	private static Ver.@Nullable Img tex;
	private static long lastUpload;
	private static Ver.@Nullable Img prevTex;
	private static boolean dirty;

	// seed state
	private static @Nullable Long seed;
	private static String seedKey = "";
	private static volatile @Nullable Gen gen;
	private static @Nullable CompletableFuture<Gen> genLoading;

	private TerrainMap() {
	}

	private record Gen(long seed, NoiseBasedChunkGenerator noise, RandomState random, LevelHeightAccessor height) {
	}

	// ============================================================================================ seed
	/** Server id like Seed Map's ("sp_World" / "mp_host"). */
	static String worldId() {
		Minecraft mc = Minecraft.getInstance();
		MinecraftServer s = mc.getSingleplayerServer();
		if (s != null) {
			return "sp_" + s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize().getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_");
		}
		ServerData sd = mc.getCurrentServer();
		return sd != null ? "mp_" + sd.ip.replaceAll("[^A-Za-z0-9._-]", "_") : "mp_unknown";
	}

	/** Seed typed in Find My for this server, else Seed Map's saved seed (read only), else null. */
	public static @Nullable String savedSeedText() {
		String mine = LaptopData.get().seeds.get(worldId());
		if (mine != null && !mine.isBlank()) {
			return mine;
		}
		try {
			Path f = FabricLoader.getInstance().getGameDir().resolve("seedmap").resolve(worldId()).resolve("world.json");
			if (Files.isRegularFile(f)) {
				JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
				if (o.has("seedText") && !o.get("seedText").isJsonNull()) {
					return o.get("seedText").getAsString();
				}
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	public static boolean fromSeedMap() {
		String mine = LaptopData.get().seeds.get(worldId());
		return (mine == null || mine.isBlank()) && savedSeedText() != null;
	}

	public static void setSeed(String text) {
		LaptopData.get().seeds.put(worldId(), text.strip());
		LaptopData.touch();
		seedKey = "";
	}

	private static @Nullable Long resolveSeed() {
		Minecraft mc = Minecraft.getInstance();
		String t = savedSeedText();
		if (t != null && !t.isBlank()) {
			var p = WorldOptions.parseSeed(t.strip());
			if (p.isPresent()) {
				return p.getAsLong();
			}
		}
		MinecraftServer s = mc.getSingleplayerServer();
		if (s != null && s.overworld() != null) {
			return s.overworld().getSeed();
		}
		return null;
	}

	public static @Nullable Long seed() {
		return seed;
	}

	private static void ensureGen(String dimId) {
		Long sd = resolveSeed();
		String key = sd + "|" + dimId;
		if (key.equals(seedKey)) {
			return;
		}
		seedKey = key;
		seed = sd;
		gen = null;
		seeded = new int[N * N];
		job++;
		genJob++;
		if (sd == null) {
			seedStatus = "";
			return;
		}
		if (!dimId.equals("minecraft:overworld")) {
			seedStatus = "Seed terrain: Overworld only";
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		MinecraftServer server = mc.getSingleplayerServer();
		final long theSeed = sd;
		seedStatus = "Loading world generator...";
		if (server != null && server.overworld() != null && resolveSeedIsServers(sd, server)) {
			ServerLevel lvl = server.overworld();
			ChunkGenerator g = lvl.getChunkSource().getGenerator();
			RegistryAccess access = server.registryAccess();
			genLoading = CompletableFuture.supplyAsync(() -> make(g, access, theSeed, lvl.dimensionType().minY(), lvl.dimensionType().height()), WORKER);
		} else {
			genLoading = CompletableFuture.supplyAsync(() -> {
				Vanilla v = Vanilla.load();
				LevelStem stem = v.stem(WorldPresets.NORMAL, LevelStem.OVERWORLD).orElseThrow();
				var type = stem.type().value();
				return make(stem.generator(), v.lookup, theSeed, type.minY(), type.height());
			}, WORKER);
		}
		final int myGen = genJob;
		genLoading.whenComplete((gg, err) -> {
			if (myGen != genJob) {
				return;
			}
			if (gg == null && err == null) {
				seedStatus = "Seed terrain: not a normal world";
			} else if (err != null) {
				seedStatus = "Seed terrain unavailable";
				LaptopMod.LOGGER.warn("Laptop: Find My could not run the world generator", err);
			} else {
				gen = gg;
				seedStatus = "";
			}
		});
	}

	private static boolean resolveSeedIsServers(long sd, MinecraftServer server) {
		return server.overworld().getSeed() == sd;
	}

	private static @Nullable Gen make(ChunkGenerator g, HolderLookup.Provider lookup, long seed, int minY, int height) {
		if (!(g instanceof NoiseBasedChunkGenerator n)) {
			return null;
		}
		NoiseGeneratorSettings set = n.generatorSettings().value();
		int lo = Math.max(minY, set.noiseSettings().minY());
		int hi = Math.min(minY + height, set.noiseSettings().minY() + set.noiseSettings().height());
		LevelHeightAccessor h = LevelHeightAccessor.create(lo, hi - lo);
		RandomState rs = Ver.randomState(lookup.lookupOrThrow(Registries.NOISE), seed, n, set, h);
		return new Gen(seed, n, rs, h);
	}

	/** Vanilla's world generation data from the built-in data pack, loaded once (like Seed Map's VanillaWorldgen). */
	private static final class Vanilla {
		private static @Nullable Vanilla instance;
		final RegistryAccess.Frozen registries;
		final HolderLookup.Provider lookup;

		private Vanilla(RegistryAccess.Frozen r, HolderLookup.Provider l) {
			registries = r;
			lookup = l;
		}

		static synchronized Vanilla load() {
			if (instance != null) {
				return instance;
			}
			try {
				PackRepository repo = ServerPacksSource.createVanillaTrustedRepository();
				repo.reload();
				repo.setSelected(List.of("vanilla"));
				CloseableResourceManager res = new MultiPackResourceManager(PackType.SERVER_DATA, repo.openAllSelected());
				LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
				List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(res, layers.getLayer(RegistryLayer.STATIC));
				RegistryAccess.Frozen ctxAccess = layers.getAccessForLoading(RegistryLayer.WORLD);
				List<HolderLookup.RegistryLookup<?>> ctx = TagLoader.buildUpdatedLookups(ctxAccess, tags);
				RegistryAccess.Frozen world = RegistryDataLoader.load(res, ctx, RegistryDataLoader.WORLD_REGISTRIES, java.util.concurrent.ForkJoinPool.commonPool()).get();
				List<HolderLookup.RegistryLookup<?>> all = Stream.concat(ctx.stream(), world.listRegistries()).toList();
				instance = new Vanilla(world, HolderLookup.Provider.create(all.stream()));
				return instance;
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		}

		Optional<LevelStem> stem(ResourceKey<WorldPreset> preset, ResourceKey<LevelStem> d) {
			var p = registries.lookupOrThrow(Registries.WORLD_PRESET).get(preset);
			if (p.isEmpty()) {
				return Optional.empty();
			}
			Map<ResourceKey<LevelStem>, LevelStem> dims = p.get().value().createWorldDimensions().dimensions();
			return Optional.ofNullable(dims.get(d));
		}
	}

	// ============================================================================================ grid
	/**
	 * Make sure the grid covers (cx, cz) with the given radius in blocks. Called every frame the map is shown; cheap
	 * unless the view moved a lot.
	 */
	public static void view(int cx, int cz, int radius) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		String d = mc.level.dimension().identifier().toString();
		int st = Math.max(1, (radius * 2 + N - 1) / N);
		// snap so small moves do not rebuild
		int nx0 = Math.floorDiv(cx - st * N / 2, st * 8) * st * 8, nz0 = Math.floorDiv(cz - st * N / 2, st * 8) * st * 8;
		boolean moved = st != step || !d.equals(dim) || Math.abs(nx0 - x0) > st * N / 6 || Math.abs(nz0 - z0) > st * N / 6;
		ensureGen(d);
		if (moved) {
			step = st;
			dim = d;
			x0 = nx0;
			z0 = nz0;
			java.util.Arrays.fill(explored, 0);
			seeded = new int[N * N];
			scanPos = 0;
			job++;
			dirty = true;
		}
		scanExplored(mc, 900);
		Gen g = gen;
		if (g != null && (moved || seededJob != job)) {
			startSeedJob(g);
		}
	}

	private static volatile int seededJob = -1;

	private static void startSeedJob(Gen g) {
		final int myJob = job, sx = x0, sz = z0, st = step;
		seededJob = myJob;
		final int[] out = seeded;
		WORKER.execute(() -> {
			try {
				Object res = Ver.resolver(g.noise(), g.random());
				int[] h = new int[N * N];
				// spiral-ish: rows from the middle out, so the area around you fills first
				for (int k = 0; k < N; k++) {
					int j = N / 2 + ((k & 1) == 0 ? k / 2 : -(k / 2 + 1));
					if (j < 0 || j >= N) {
						continue;
					}
					for (int i = 0; i < N; i++) {
						if (job != myJob) {
							return;
						}
						int x = sx + i * st + st / 2, z = sz + j * st + st / 2;
						out[j * N + i] = sample(g, res, x, z, h, j * N + i);
					}
					dirty = true;
				}
				// relief shading like vanilla maps: darker where the ground drops toward the north-west
				for (int j = 1; j < N; j++) {
					for (int i = 0; i < N; i++) {
						int c = out[j * N + i];
						if (c == 0 || (c & 0x01000000) != 0) {
							continue;
						}
						int dh = h[j * N + i] - h[(j - 1) * N + i];
						out[j * N + i] = shade(c, dh > 0 ? 1.08f : dh < 0 ? 0.86f : 1f);
					}
				}
				dirty = true;
			} catch (Throwable t) {
				seedStatus = "Seed terrain unavailable";
				LaptopMod.LOGGER.warn("Laptop: Find My map generation failed", t);
			}
		});
	}

	/** One predicted column: ARGB (alpha 0xFE marks water so relief shading skips it). */
	private static int sample(Gen g, Object res, int x, int z, int[] h, int idx) {
		var col = g.noise().getBaseColumn(x, z, g.height(), g.random());
		int min = g.height().getMinY(), top = min + g.height().getHeight() - 1;
		int y = top, waterY = Integer.MIN_VALUE;
		boolean lava = false;
		for (; y >= min; y--) {
			BlockState s = col.getBlock(y);
			if (s == null || s.isAir()) { // 26.4 columns can be shorter than the world: outside = nothing
				continue;
			}
			if (!s.getFluidState().isEmpty()) {
				if (waterY == Integer.MIN_VALUE) {
					waterY = y;
					lava = s.getFluidState().is(FluidTags.LAVA);
				}
				continue;
			}
			break;
		}
		h[idx] = y;
		Holder<Biome> b = Ver.biome(res, x >> 2, (waterY != Integer.MIN_VALUE ? waterY : y) >> 2, z >> 2);
		String name = b.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		if (waterY != Integer.MIN_VALUE) {
			if (lava) {
				return 0xFEFF6A00;
			}
			int depth = waterY - y;
			int base = name.contains("frozen") ? 0xFF8FB6E8 : name.contains("warm") ? 0xFF3FA6D9 : 0xFF3A6FD8;
			return shade(base, Math.max(0.55f, 1.05f - depth / 40f)) & 0x00FFFFFF | 0xFE000000;
		}
		return biomeColor(name, y);
	}

	static int biomeColor(String n, int y) {
		int c;
		if (n.contains("snowy") || n.contains("frozen") || n.contains("ice") || n.contains("peaks") && !n.contains("stony")) {
			c = 0xFFE9EEF2;
		} else if (n.contains("stony") || n.contains("windswept") || n.contains("gravel")) {
			c = 0xFF8E9296;
		} else if (n.contains("desert") || n.contains("beach")) {
			c = 0xFFDCCB8A;
		} else if (n.contains("badlands")) {
			c = 0xFFC86E3A;
		} else if (n.contains("jungle")) {
			c = 0xFF3E8F2A;
		} else if (n.contains("dark_forest")) {
			c = 0xFF2F5E26;
		} else if (n.contains("taiga") || n.contains("grove")) {
			c = 0xFF4E7A5A;
		} else if (n.contains("swamp")) {
			c = 0xFF5E6E3A;
		} else if (n.contains("savanna")) {
			c = 0xFFA9A85A;
		} else if (n.contains("mushroom")) {
			c = 0xFF9A7DA8;
		} else if (n.contains("cherry")) {
			c = 0xFFE7A8C8;
		} else if (n.contains("forest") || n.contains("birch")) {
			c = 0xFF4F8B3A;
		} else if (n.contains("meadow")) {
			c = 0xFF7DB85A;
		} else {
			c = 0xFF79B356; // plains and friends
		}
		// higher ground a little lighter
		return shade(c, 0.9f + Math.max(0, Math.min(0.25f, (y - 63) / 300f)));
	}

	static int shade(int c, float k) {
		int r = Math.min(255, (int) (((c >> 16) & 255) * k)), g = Math.min(255, (int) (((c >> 8) & 255) * k)), b = Math.min(255, (int) ((c & 255) * k));
		return c & 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** Explored ground from the client world: map colours of the top block in loaded chunks. */
	private static void scanExplored(Minecraft mc, int budget) {
		Level lvl = mc.level;
		if (lvl == null || step == 0) {
			return;
		}
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int n = 0; n < budget; n++) {
			int idx = scanPos;
			scanPos = (scanPos + 1) % (N * N);
			int i = idx % N, j = idx / N;
			int x = x0 + i * step + step / 2, z = z0 + j * step + step / 2;
			if (!lvl.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			int y = lvl.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
			if (y <= lvl.getMinY()) {
				continue;
			}
			p.set(x, y, z);
			BlockState s = lvl.getBlockState(p);
			MapColor mcol = s.getMapColor(lvl, p);
			if (mcol == MapColor.NONE) {
				continue;
			}
			int c = 0xFF000000 | mcol.col;
			if (!s.getFluidState().isEmpty()) {
				c = 0xFE000000 | mcol.col;
			} else {
				int yn = lvl.getHeight(Heightmap.Types.WORLD_SURFACE, x, z - step) - 1;
				c = shade(c, y > yn ? 1.08f : y < yn ? 0.86f : 1f);
			}
			if (explored[idx] != c) {
				explored[idx] = c;
				dirty = true;
			}
		}
	}

	/** Pixel colour: explored ground wins, then the seed prediction (slightly faded), else 0. */
	static int pixel(int idx) {
		int e = explored[idx];
		if (e != 0) {
			return e | 0xFF000000;
		}
		int s = seeded[idx];
		return s == 0 ? 0 : shade(s, 0.92f) | 0xFF000000;
	}

	public static int exploredCount() {
		int n = 0;
		for (int c : explored) {
			if (c != 0) {
				n++;
			}
		}
		return n;
	}

	public static int seededCount() {
		int n = 0;
		for (int c : seeded) {
			if (c != 0) {
				n++;
			}
		}
		return n;
	}

	/** Texture of the current grid (re-uploaded at most 4 times a second while it changes). */
	public static Ver.@Nullable Img texture(int bg) {
		long now = System.currentTimeMillis();
		if (tex == null || dirty && now - lastUpload > 600) {
			dirty = false;
			lastUpload = now;
			NativeImage img = new NativeImage(N, N, false);
			for (int j = 0; j < N; j++) {
				for (int i = 0; i < N; i++) {
					int c = pixel(j * N + i);
					img.setPixel(i, j, c == 0 ? bg : c);
				}
			}
			// the previous texture is released one upload later, so a frame never points at a freed texture
			if (prevTex != null) {
				Ver.release(prevTex);
			}
			prevTex = tex;
			tex = Ver.upload(img);
		}
		return tex;
	}

	/** Screen position of a world x/z inside a map drawn at (mx, my) with size (mw, mh). */
	public static float[] toScreen(double x, double z, int mx, int my, int mw, int mh) {
		return new float[] {(float) (mx + (x - x0) / (step * N) * mw), (float) (my + (z - z0) / (step * N) * mh)};
	}

	public static int span() {
		return step * N;
	}

	@SuppressWarnings("unused")
	private static final Identifier KEEP = null;
}
