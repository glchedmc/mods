package dev.glchd.schematicbuilder;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.schematicbuilder.schem.Schematic;
import dev.glchd.schematicbuilder.schem.SchematicIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GLCHD Schematic Builder: load .litematic / .schem files, see them as a coloured ghost, build them by hand with a
 * materials list, and select / save / delete / fill areas with a tool. Client-side only. It never places blocks for you;
 * the only thing it ever sends is a vanilla /fill chat command when you click Delete or Fill (singleplayer cheats or op).
 */
public class SchematicBuilderMod implements ClientModInitializer {
	public static final String MOD_ID = "glchd_schematic_builder";
	public static final Logger LOGGER = LoggerFactory.getLogger("GLCHDSchematicBuilder");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping OPEN_MENU;
	public static KeyMapping TOOL_MODE;
	public static KeyMapping TOGGLE_GHOST;
	public static KeyMapping SWAP_KEY;
	public static KeyMapping SNAP_KEY;

	public static @Nullable Placement placement;
	public static String lastMessage = "";
	public static String loadError = "";
	private static String worldKey = "";
	private static boolean useLatch;
	private static int checkBudget = 20000;
	/** Set when the menu key was moved off M because Litematica is installed. */
	public static boolean movedKeyForLitematica;

	@Override
	public void onInitializeClient() {
		BuilderConfig.load();
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.glchd_schematic_builder.open_menu", InputConstants.KEY_M, CATEGORY));
		TOOL_MODE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.glchd_schematic_builder.tool_mode", InputConstants.KEY_LBRACKET, CATEGORY));
		TOGGLE_GHOST = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.glchd_schematic_builder.toggle_ghost", InputConstants.UNKNOWN.getValue(), CATEGORY));
		SWAP_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.glchd_schematic_builder.swap_block", InputConstants.KEY_EQUALS, CATEGORY));
		SNAP_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.glchd_schematic_builder.smart_snap", InputConstants.KEY_DOWN, CATEGORY));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), BuilderHud::render);
		LevelRenderEvents.BEFORE_GIZMOS.register(ctx -> GhostRenderer.emit());
		LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> GhostRenderer.submit(ctx.levelState(), ctx.poseStack(), ctx.submitNodeCollector()));
		ClientTickEvents.END_CLIENT_TICK.register(SchematicBuilderMod::onTick);
		ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> mc.execute(SchematicBuilderMod::onJoin));
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> savePlacement());
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> {
			savePlacement();
			SmartSnap.on = false;
			placement = null;
			lastHash = 0;
			worldKey = "";
			Selection.clear();
			Selection.cancelQueue();
			GhostRenderer.clear();
		}));
		LOGGER.info("GLCHD Schematic Builder ready. Menu: M (Mod Hub F8 / Mod Menu too). Tool: hold a stick (golden hoe if Litematica is installed).");
	}

	/** If Litematica is installed and our menu key is still on M (its key too), move ours to Right Shift once. */
	public static void avoidLitematicaKey(Minecraft mc) {
		if (!Wand.litematicaLoaded() || movedKeyForLitematica) {
			return;
		}
		if (OPEN_MENU.isDefault()) {
			OPEN_MENU.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_RSHIFT));
			KeyMapping.resetMapping();
			mc.options.save();
			LOGGER.info("Litematica is installed and uses M, so the Schematic Builder menu key moved to Right Shift");
		}
		movedKeyForLitematica = true;
	}

	public static Path schematicsDir() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("schematics");
	}

	/** Every schematic file in .minecraft/schematics (and sub folders), sorted by name. */
	public static List<Path> listFiles() {
		Path dir = schematicsDir();
		List<Path> out = new ArrayList<>();
		try {
			Files.createDirectories(dir);
			try (Stream<Path> s = Files.walk(dir, 4)) {
				s.filter(Files::isRegularFile).filter(SchematicIO::supported).forEach(out::add);
			}
		} catch (IOException e) {
			LOGGER.warn("Could not list {}: {}", dir, e.toString());
		}
		out.sort((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString()));
		return out;
	}

	public static void message(String text, int rgb) {
		lastMessage = text;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal(text).withColor(rgb), false);
		}
	}

	/** Loads a file and places it with its corner at your feet. */
	public static boolean load(Path file) {
		Minecraft mc = Minecraft.getInstance();
		try {
			long t0 = System.nanoTime();
			Schematic s = SchematicIO.load(file);
			BlockPos at = mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
			placement = new Placement(s, at);
			applySavedSwaps(placement);
			if (mc.level != null) {
				placement.checkAll(mc.level, BuilderConfig.get().lenientStates, BuilderConfig.get().showExtra);
			}
			GhostRenderer.clear();
			loadError = "";
			savePlacement();
			LOGGER.info("Loaded {} ({}×{}×{}, {} blocks) in {} ms", file.getFileName(), s.sx, s.sy, s.sz, s.solid.length, (System.nanoTime() - t0) / 1_000_000);
			message("Loaded " + s.name + " (" + s.sx + "×" + s.sy + "×" + s.sz + ", " + String.format("%,d", s.solid.length) + " blocks) at your feet", 0x7DDC9A);
			if (!s.unknownBlocks.isEmpty()) {
				LOGGER.warn("Unknown blocks (shown as air): {}", s.unknownBlocks);
			}
			return true;
		} catch (Exception e) {
			loadError = file.getFileName() + ": " + e.getMessage();
			LOGGER.warn("Could not load {}", file, e);
			message("Could not load " + file.getFileName() + ": " + e.getMessage(), 0xFF6B6B);
			return false;
		}
	}

	// ============================================================================================ block swaps
	/** Key of a schematic in the saved swaps: its path relative to the schematics folder. */
	public static String schematicKey(Placement p) {
		Path dir = schematicsDir();
		return p.s.file.startsWith(dir) ? dir.relativize(p.s.file).toString() : p.s.file.toString();
	}

	private static void applySavedSwaps(Placement p) {
		BuilderConfig.SavedSwaps ss = BuilderConfig.get().swaps.get(schematicKey(p));
		if (ss == null) {
			return;
		}
		java.util.Map<Block, Block> m = new java.util.LinkedHashMap<>();
		for (java.util.Map.Entry<String, String> e : ss.map.entrySet()) {
			Block a = BlockSwaps.byId(e.getKey()), b = BlockSwaps.byId(e.getValue());
			if (a != null && b != null && p.s.blockCounts.containsKey(a)) {
				m.put(a, b);
			}
		}
		p.restoreSwaps(m, ss.ignoreType);
	}

	/** Writes the swaps of the loaded schematic to the config (they come back after a restart). */
	public static void saveSwaps() {
		Placement p = placement;
		if (p == null) {
			return;
		}
		String key = schematicKey(p);
		if (p.swaps.isEmpty() && !p.ignoreType) {
			BuilderConfig.get().swaps.remove(key);
		} else {
			BuilderConfig.SavedSwaps ss = new BuilderConfig.SavedSwaps();
			for (java.util.Map.Entry<Block, Block> e : p.swaps.entrySet()) {
				ss.map.put(BlockSwaps.id(e.getKey()), BlockSwaps.id(e.getValue()));
			}
			ss.ignoreType = p.ignoreType;
			BuilderConfig.get().swaps.put(key, ss);
		}
		BuilderConfig.save();
	}

	/** Re-checks the whole schematic right away after a swap so the colors are right at once. */
	public static void afterSwapChange() {
		Minecraft mc = Minecraft.getInstance();
		Placement p = placement;
		if (p != null && mc.level != null) {
			p.checkAll(mc.level, BuilderConfig.get().lenientStates, BuilderConfig.get().showExtra);
		}
		GhostRenderer.clear();
		saveSwaps();
	}

	public static @Nullable Block swapToBlock() {
		return BlockSwaps.byId(BuilderConfig.get().swapTo);
	}

	/** Swaps every block of type "from" in the loaded schematic to "to". Returns true when something changed. */
	public static boolean swapBlock(Block from, Block to, boolean family) {
		Placement p = placement;
		if (p == null) {
			message("Load a schematic first", 0xFFD24A);
			return false;
		}
		Placement.SwapResult r = p.swap(from, to, family);
		if (r.total() == 0) {
			message(from == to ? BlockSwaps.name(from) + " is already " + BlockSwaps.name(to) : "Nothing to swap", 0xFFD24A);
			return false;
		}
		afterSwapChange();
		String extra = r.kinds() > 1 ? " + " + (r.kinds() - 1) + " related (" + String.format("%,d", r.total() - r.primary()) + " blocks)" : "";
		message("Swapped " + BlockSwaps.name(from) + " -> " + BlockSwaps.name(to) + " (" + String.format("%,d", r.primary()) + " blocks)" + extra, 0x7DDC9A);
		return true;
	}

	/** The schematic block you look at (ghost or real) is swapped everywhere to the given block. */
	public static void swapLooked(@Nullable Block to) {
		Minecraft mc = Minecraft.getInstance();
		Placement p = placement;
		if (p == null || mc.player == null || mc.level == null) {
			message("Load a schematic first (press " + OPEN_MENU.getTranslatedKeyMessage().getString() + ")", 0xFFD24A);
			return;
		}
		if (to == null) {
			message("Hold the block you want to build with, or pick one in the menu (Swaps tab)", 0xFFD24A);
			return;
		}
		double reach = BuilderConfig.get().wandReach;
		net.minecraft.world.phys.HitResult hr = mc.player.pick(reach, 1.0f, false);
		net.minecraft.world.phys.Vec3 eye = mc.player.getEyePosition();
		double stop = hr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? eye.distanceTo(hr.getLocation()) : reach;
		int idx = p.traceGhost(eye, mc.player.getViewVector(1.0f), reach, stop);
		if (idx < 0) {
			message("Look at a ghost or red block of the schematic first", 0xFFD24A);
			return;
		}
		Block from = p.expected(idx).getBlock();
		swapBlock(from, to, BuilderConfig.get().swapFamily);
	}

	/** Writes the loaded schematic with its swaps applied as a new .litematic next to the others. */
	public static Path exportWithSwaps() throws IOException {
		Placement p = placement;
		if (p == null) {
			throw new IOException("Load a schematic first");
		}
		BlockState[] blocks = new BlockState[p.s.volume()];
		for (int i = 0; i < blocks.length; i++) {
			blocks[i] = p.swappedState(i);
		}
		String base = p.s.name.replaceAll("[^A-Za-z0-9._ -]", "_");
		Path file = schematicsDir().resolve(base + "-swapped.litematic");
		Files.createDirectories(file.getParent());
		SchematicIO.writeLitematic(file, base + "-swapped", p.s.author.isBlank() ? "GLCHD" : p.s.author, p.s.sx, p.s.sy, p.s.sz, blocks);
		return file;
	}

	public static void unload() {
		placement = null;
		GhostRenderer.clear();
		BuilderConfig.get().placements.remove(worldKey);
		BuilderConfig.save();
	}

	private static String currentWorldKey(Minecraft mc) {
		String dim = mc.level == null ? "" : mc.level.dimension().identifier().toString();
		if (mc.getSingleplayerServer() != null) {
			return "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName() + "|" + dim;
		}
		if (mc.getCurrentServer() != null) {
			return "mp:" + mc.getCurrentServer().ip + "|" + dim;
		}
		return "other|" + dim;
	}

	public static void savePlacement() {
		Placement p = placement;
		if (p == null || worldKey.isEmpty()) {
			return;
		}
		BuilderConfig.SavedPlacement sp = new BuilderConfig.SavedPlacement();
		Path dir = schematicsDir();
		sp.file = p.s.file.startsWith(dir) ? dir.relativize(p.s.file).toString() : p.s.file.toString();
		sp.x = p.origin().getX();
		sp.y = p.origin().getY();
		sp.z = p.origin().getZ();
		sp.rotation = p.rotation().ordinal();
		sp.mirror = p.mirror().ordinal();
		sp.visible = p.visible;
		sp.layerMode = p.layerMode.ordinal();
		sp.layer = p.layer;
		sp.hideBelow = p.hideBelow;
		BuilderConfig.get().placements.put(worldKey, sp);
		BuilderConfig.save();
	}

	private static int lastHash;
	private static int dirtyTicks;
	private static int keyCheck;

	private static int placementHash(Placement p) {
		return java.util.Objects.hash(p.s.file.toString(), p.origin(), p.rotation(), p.mirror(), p.visible, p.layerMode, p.layer, p.hideBelow);
	}

	private static void onJoin() {
		Minecraft mc = Minecraft.getInstance();
		avoidLitematicaKey(mc);
		restoreForWorld(mc);
	}

	/** Brings back the placement saved for this world / server / dimension (config dir), if any. */
	private static void restoreForWorld(Minecraft mc) {
		worldKey = currentWorldKey(mc);
		BuilderConfig.SavedPlacement sp = BuilderConfig.get().placements.get(worldKey);
		if (sp == null || sp.file.isEmpty()) {
			return;
		}
		Path f = schematicsDir().resolve(sp.file);
		if (!Files.exists(f)) {
			return;
		}
		try {
			Schematic s = SchematicIO.load(f);
			Placement p = new Placement(s, new BlockPos(sp.x, sp.y, sp.z));
			p.setRotation(Rotation.values()[Math.floorMod(sp.rotation, 4)]);
			p.setMirror(Mirror.values()[Math.floorMod(sp.mirror, 3)]);
			p.visible = sp.visible;
			p.layerMode = Placement.LayerMode.values()[Math.floorMod(sp.layerMode, 3)];
			p.layer = sp.layer;
			p.hideBelow = sp.hideBelow;
			p.clampLayers();
			applySavedSwaps(p);
			placement = p;
			lastHash = placementHash(p);
			LOGGER.info("Restored placement of {} at {}", s.name, p.origin());
		} catch (Exception e) {
			LOGGER.warn("Could not restore placement {}: {}", f, e.toString());
		}
	}

	/** Called from the Minecraft mixin each tick so a held right-click only counts once. */
	public static boolean consumeUseLatch() {
		if (useLatch) {
			return false;
		}
		useLatch = true;
		return true;
	}

	private static void onTick(Minecraft mc) {
		BuilderConfig c = BuilderConfig.get();
		if (!mc.options.keyUse.isDown()) {
			useLatch = false;
		}
		if (mc.player != null && mc.level != null) {
			if (worldKey.isEmpty()) {
				restoreForWorld(mc);
			} else if (++keyCheck >= 20) {
				keyCheck = 0;
				String now = currentWorldKey(mc);
				if (!now.equals(worldKey)) {
					// another dimension: keep this one's placement, load the other one's
					savePlacement();
					SmartSnap.on = false;
					placement = null;
					GhostRenderer.clear();
					restoreForWorld(mc);
				}
			}
		}
		Placement sp0 = placement;
		if (sp0 != null && !worldKey.isEmpty()) {
			int h = placementHash(sp0);
			if (h != lastHash) {
				lastHash = h;
				dirtyTicks = 10;
			} else if (dirtyTicks > 0 && --dirtyTicks == 0) {
				savePlacement();
			}
		}
		SmartSnap.tick(mc);
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new BuilderScreen(null));
				}
			}
			while (TOOL_MODE.consumeClick()) {
				if (c.enabled && mc.player != null && Wand.holding()) {
					Wand.cycleMode(1);
				}
			}
			while (SWAP_KEY.consumeClick()) {
				if (c.enabled && mc.player != null) {
					Block held = mc.player.getMainHandItem().getItem() instanceof BlockItem bi ? bi.getBlock() : null;
					swapLooked(held != null ? held : swapToBlock());
				}
			}
			while (SNAP_KEY.consumeClick()) {
				if (c.enabled && mc.player != null) {
					SmartSnap.toggle();
				}
			}
			while (TOGGLE_GHOST.consumeClick()) {
				if (c.enabled && placement != null) {
					placement.visible = !placement.visible;
					savePlacement();
					message("Ghost " + (placement.visible ? "shown" : "hidden"), 0x4F8CFF);
				}
			}
		} else {
			while (OPEN_MENU.consumeClick() || TOOL_MODE.consumeClick() || TOGGLE_GHOST.consumeClick() || SWAP_KEY.consumeClick() || SNAP_KEY.consumeClick()) {
			}
		}
		if (mc.player == null || mc.level == null) {
			return;
		}
		Selection.tick(mc);
		if (!c.enabled) {
			GhostRenderer.tick(mc); // drops the drawn faces while switched off
			return;
		}
		if (Wand.mode == Wand.Mode.EDIT && !Selection.canEdit()) {
			Wand.mode = Wand.Mode.SELECT;
		}
		Placement p = placement;
		if (p != null) {
			p.tickCheck(mc.level, checkBudget, c.lenientStates, c.showExtra);
		}
		GhostRenderer.tick(mc);
	}
}
