package dev.glchd.items3d.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.glchd.items3d.core.Items3dConfig;
import dev.glchd.items3d.mixin.ItemStackRenderStateAccessor;
import dev.glchd.items3d.mixin.LayerRenderStateAccessor;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.UnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Loads the custom 3D models as Fabric extra models and swaps them into the item render state at runtime,
 * or thickens vanilla flat generated item sprites. Everything is decided per frame from the config, so
 * toggles apply instantly without reloading resources.
 */
public final class Items3dModels {
	private Items3dModels() {}

	public static final class Baked {
		public final ItemQuads quads;
		public final Vector3fc[] extents;
		public final ModelRenderProperties props;
		Baked(ItemQuads quads, Vector3fc[] extents, ModelRenderProperties props) {
			this.quads = quads; this.extents = extents; this.props = props;
		}
	}

	public static final class Loaded {
		public final Map<String, Baked> models = new HashMap<>();
		public final Map<String, String> categories = new HashMap<>();
		/** Falling-reaction variants (screaming chests / chest boats / chest minecart, wide-eyed axolotl), keyed by item id. */
		public final Map<String, Baked> falling = new HashMap<>();
		public final Map<String, String> fallingCategories = new HashMap<>();
	}

	public static final ExtraModelKey<Loaded> KEY = ExtraModelKey.create(() -> "items3d custom 3D item models");

	private static final Map<Object, String> ITEM_IDS = new IdentityHashMap<>();
	private static final Map<ItemQuads, Boolean> FLAT = new IdentityHashMap<>();
	private static final Map<ItemQuads, ItemQuads> THICK = new IdentityHashMap<>();
	private static final Map<ItemQuads, Vector3fc[]> THICK_EXTENTS = new IdentityHashMap<>();
	private static float cachedMultiplier = Float.NaN;
	private static int swaps;
	private static int thickenings;

	public static int swaps() { return swaps; }
	public static int thickenings() { return thickenings; }

	public static void register() {
		ModelLoadingPlugin.register(ctx -> {
			ctx.addModel(KEY, new Unbaked());
			ctx.modifyItemModelAfterBake().register((model, context) -> new Wrapped(model));
		});
	}

	private static final class Unbaked implements UnbakedExtraModel<Loaded> {
		private final Map<String, Identifier> ids = new HashMap<>();
		private final Map<String, String> categories = new HashMap<>();
		private final Map<String, Identifier> variantIds = new HashMap<>();
		private final Map<String, String> variantCategories = new HashMap<>();

		private static void readSection(JsonObject root, String section, Map<String, Identifier> ids, Map<String, String> cats) {
			if (!root.has(section)) return;
			JsonObject models = root.getAsJsonObject(section);
			for (Map.Entry<String, JsonElement> e : models.entrySet()) {
				JsonObject o = e.getValue().getAsJsonObject();
				ids.put(e.getKey(), Identifier.parse(o.get("model").getAsString()));
				cats.put(e.getKey(), o.get("category").getAsString());
			}
		}

		@Override
		public void resolveDependencies(ResolvableModel.Resolver resolver) {
			ids.clear();
			categories.clear();
			variantIds.clear();
			variantCategories.clear();
			try {
				Identifier index = Identifier.fromNamespaceAndPath("items3d", "models_index.json");
				Resource res = Minecraft.getInstance().getResourceManager().getResource(index).orElse(null);
				if (res == null) return;
				try (Reader r = res.openAsReader()) {
					JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
					readSection(root, "models", ids, categories);
					readSection(root, "variants", variantIds, variantCategories);
					for (Identifier id : ids.values()) resolver.markDependency(id);
					for (Identifier id : variantIds.values()) resolver.markDependency(id);
				}
			} catch (Exception e) {
				Items3dClient.LOGGER.warn("Could not read 3D Items model index", e);
			}
		}

		@Override
		public Loaded bake(ModelBaker baker) {
			Loaded loaded = new Loaded();
			for (Map.Entry<String, Identifier> e : ids.entrySet()) {
				Baked b = bakeOne(baker, e.getValue(), e.getKey());
				if (b == null) continue;
				loaded.models.put(e.getKey(), b);
				loaded.categories.put(e.getKey(), categories.get(e.getKey()));
			}
			for (Map.Entry<String, Identifier> e : variantIds.entrySet()) {
				Baked b = bakeOne(baker, e.getValue(), e.getKey() + " (falling)");
				if (b == null) continue;
				loaded.falling.put(e.getKey(), b);
				loaded.fallingCategories.put(e.getKey(), variantCategories.get(e.getKey()));
			}
			synchronized (FLAT) {
				FLAT.clear();
				THICK.clear();
				THICK_EXTENTS.clear();
			}
			Items3dClient.LOGGER.info("3D Items baked {} custom 3D item models and {} falling-reaction variants", loaded.models.size(), loaded.falling.size());
			return loaded;
		}
	}

	private static Baked bakeOne(ModelBaker baker, Identifier id, String label) {
		try {
			ResolvedModel resolved = baker.getModel(id);
			TextureSlots slots = resolved.getTopTextureSlots();
			QuadCollection quads = resolved.bakeTopGeometry(slots, baker, BlockModelRotation.IDENTITY);
			ModelRenderProperties props = ModelRenderProperties.fromResolvedModel(baker, resolved, slots);
			List<BakedQuad> all = quads.getAll();
			if (all.isEmpty()) return null;
			return new Baked(ItemQuads.split(all), computeExtents(all), props);
		} catch (Exception ex) {
			Items3dClient.LOGGER.warn("Could not bake 3D model for {}", label, ex);
			return null;
		}
	}

	private static Vector3fc[] computeExtents(List<BakedQuad> quads) {
		List<Vector3fc> result = new ArrayList<>();
		for (BakedQuad q : quads) for (int v = 0; v < 4; v++) result.add(q.position(v));
		return result.toArray(Vector3fc[]::new);
	}

	static Loaded loaded() {
		try {
			return Minecraft.getInstance().getModelManager().getModel(KEY);
		} catch (Exception e) {
			return null;
		}
	}

	public static String itemId(ItemStack stack) {
		var item = stack.getItem();
		String id = ITEM_IDS.get(item);
		if (id == null) {
			id = BuiltInRegistries.ITEM.getKey(item).getPath();
			synchronized (ITEM_IDS) { ITEM_IDS.put(item, id); }
		}
		return id;
	}

	/** Called after the vanilla item model filled the render state. */
	public static void apply(ItemStackRenderState state, ItemStack stack, ItemDisplayContext ctx) {
		Items3dConfig cfg = Items3dClient.config();
		if (!cfg.enabled || stack.isEmpty()) return;
		String ctxName = ctx.getSerializedName();
		if (!cfg.contextEnabled(ctxName)) return;
		ItemStackRenderStateAccessor acc = (ItemStackRenderStateAccessor) state;
		int count = acc.items3d$activeLayerCount();
		if (count <= 0) return;
		ItemStackRenderState.LayerRenderState[] layers = acc.items3d$layers();
		String id = itemId(stack);
		Loaded loaded = loaded();
		if (loaded != null && cfg.customModels) {
			Baked baked = loaded.models.get(id);
			String category = loaded.categories.get(id);
			// Falling reactions: swap to the screaming / wide-eyed variant while the local player is falling.
			if (cfg.fallingReactions() && FallingReactions.isFalling() && loaded.falling.containsKey(id)) {
				baked = loaded.falling.get(id);
				category = loaded.fallingCategories.get(id);
			}
			if (baked != null && cfg.categoryEnabled(category)) {
				LayerRenderStateAccessor first = (LayerRenderStateAccessor) layers[0];
				ItemQuads vanilla = first.items3d$quads();
				// Special-rendered items (chests, ender chest, copper chests) have no quads on their layer.
				if (vanilla != null) {
					first.items3d$setQuads(baked.quads);
					final Baked shown = baked;
					first.items3d$setExtents(() -> shown.extents);
					baked.props.applyToLayer(layers[0], ctx);
					first.items3d$setSpecialRenderer(null);
					first.items3d$localTransform().identity();
					for (int i = 1; i < count; i++) {
						LayerRenderStateAccessor l = (LayerRenderStateAccessor) layers[i];
						l.items3d$setQuads(ItemQuads.EMPTY);
						l.items3d$setSpecialRenderer(null);
					}
					swaps++;
					return;
				}
			}
		}
		if (!cfg.thickness) return;
		String cat = Items3dConfig.categoryOf(id, loaded == null ? Map.of() : loaded.categories);
		if (!cat.equals("other") && !cfg.categoryEnabled(cat)) return;
		float mult = Items3dConfig.clampThickness(cfg.thicknessMultiplier);
		if (Math.abs(mult - 1.0f) < 1e-3f) return;
		for (int i = 0; i < count; i++) {
			LayerRenderStateAccessor l = (LayerRenderStateAccessor) layers[i];
			ItemQuads q = l.items3d$quads();
			if (q == null || q.all().isEmpty()) continue;
			if (!isFlat(q)) continue;
			ItemQuads thick = thickened(q, mult);
			l.items3d$setQuads(thick);
			Vector3fc[] ext = THICK_EXTENTS.get(thick);
			if (ext != null) l.items3d$setExtents(() -> ext);
			thickenings++;
		}
	}

	/** A vanilla generated (flat extruded sprite) layer: every vertex sits within the 7.5..8.5 slice. */
	private static boolean isFlat(ItemQuads q) {
		synchronized (FLAT) {
			Boolean b = FLAT.get(q);
			if (b != null) return b;
		}
		boolean flat = true;
		boolean front = false, back = false;
		for (BakedQuad quad : q.all()) {
			for (int v = 0; v < 4; v++) {
				float z = quad.position(v).z();
				if (z < 7.49f / 16f || z > 8.51f / 16f) { flat = false; break; }
				if (z < 7.75f / 16f) back = true;
				if (z > 8.25f / 16f) front = true;
			}
			if (!flat) break;
		}
		flat = flat && front && back;
		synchronized (FLAT) {
			if (FLAT.size() > 4096) FLAT.clear();
			FLAT.put(q, flat);
		}
		return flat;
	}

	private static ItemQuads thickened(ItemQuads q, float mult) {
		synchronized (THICK) {
			if (mult != cachedMultiplier) {
				THICK.clear();
				THICK_EXTENTS.clear();
				cachedMultiplier = mult;
			}
			ItemQuads cached = THICK.get(q);
			if (cached != null) return cached;
		}
		List<BakedQuad> out = new ArrayList<>(q.all().size());
		for (BakedQuad quad : q.all()) {
			boolean side = quad.direction() != Direction.NORTH && quad.direction() != Direction.SOUTH;
			Vector3fc[] p = new Vector3fc[4];
			for (int v = 0; v < 4; v++) {
				Vector3fc pos = quad.position(v);
				float z = pos.z();
				float nz;
				if (side) {
					nz = 0.5f + (z - 0.5f) * mult;
				} else {
					nz = z > 0.5f ? 0.5f + 0.5f * mult / 16f : 0.5f - 0.5f * mult / 16f;
				}
				p[v] = new Vector3f(pos.x(), pos.y(), nz);
			}
			out.add(new BakedQuad(p[0], p[1], p[2], p[3], quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(),
				quad.direction(), quad.materialInfo()));
		}
		ItemQuads result = ItemQuads.split(out);
		Vector3fc[] ext = computeExtents(out);
		synchronized (THICK) {
			THICK.put(q, result);
			THICK_EXTENTS.put(result, ext);
		}
		return result;
	}

	private record Wrapped(ItemModel delegate) implements ItemModel {
		@Override
		public void update(ItemStackRenderState output, ItemStack item, net.minecraft.client.renderer.item.ItemModelResolver resolver,
				ItemDisplayContext displayContext, net.minecraft.client.multiplayer.ClientLevel level, net.minecraft.world.entity.ItemOwner owner, int seed) {
			delegate.update(output, item, resolver, displayContext, level, owner, seed);
			try {
				apply(output, item, displayContext);
			} catch (Throwable t) {
				// never break vanilla rendering
			}
		}
	}
}
