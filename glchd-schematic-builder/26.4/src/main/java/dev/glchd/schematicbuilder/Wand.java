package dev.glchd.schematicbuilder;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The schematic tool: a normal vanilla item (stick, or golden hoe when Litematica is installed). While you hold it the
 * left and right clicks are taken over on the client and nothing is sent to the server, so no block is broken or used.
 */
public final class Wand {
	public enum Mode {
		SELECT("Select", "Left-click: corner 1   Right-click: corner 2   (sneak = at your feet)"),
		MOVE("Move placement", "Left-click: push away   Right-click: pull closer   (sneak = 10 blocks)"),
		EDIT("Delete / Fill", "Left-click: delete box   Right-click: fill box   (click twice to confirm)"),
		SWAP("Swap blocks", "Right-click a block you want to build with   Left-click a ghost or red block to swap it to that block");

		public final String label;
		public final String help;

		Mode(String label, String help) {
			this.label = label;
			this.help = help;
		}
	}

	public static Mode mode = Mode.SELECT;
	private static String armed = "";
	private static long armedAt;
	/** Last thing the tool did (tests and HUD). */
	public static String lastAction = "";
	public static int clicksHandled;

	private Wand() {
	}

	public static boolean litematicaLoaded() {
		return FabricLoader.getInstance().isModLoaded("litematica");
	}

	public static Item item() {
		String id = BuilderConfig.get().wandItem.trim();
		if (!id.isEmpty()) {
			Identifier rl = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
			if (rl != null) {
				Item it = BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
				if (it != Items.AIR) {
					return it;
				}
			}
		}
		return litematicaLoaded() ? Items.GOLDEN_HOE : Items.STICK;
	}

	public static String itemName() {
		return new net.minecraft.world.item.ItemStack(item()).getHoverName().getString();
	}

	/** Holding the tool in the main hand, in the world (no screen), with the mod and the tool switched on. */
	public static boolean holding() {
		Minecraft mc = Minecraft.getInstance();
		BuilderConfig c = BuilderConfig.get();
		return c.enabled && c.wandEnabled && mc.player != null && mc.level != null && mc.gui.screen() == null
			&& !mc.player.isSpectator() && mc.player.getMainHandItem().is(item());
	}

	public static void cycleMode(int dir) {
		Mode[] all = Mode.values();
		int i = mode.ordinal();
		for (int k = 0; k < all.length; k++) {
			i = Math.floorMod(i + (dir >= 0 ? 1 : -1), all.length);
			if (all[i] != Mode.EDIT || Selection.canEdit()) {
				break;
			}
		}
		mode = all[i];
		armed = "";
		SchematicBuilderMod.message("Tool mode: " + mode.label, 0x4F8CFF);
	}

	/** Block the tool points at (up to the reach in settings), or your feet when sneaking. */
	public static @Nullable BlockPos target() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return null;
		}
		if (mc.player.isShiftKeyDown()) {
			return mc.player.blockPosition();
		}
		return lookedAt(BuilderConfig.get().wandReach);
	}

	public static @Nullable BlockPos lookedAt(double reach) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return null;
		}
		HitResult hr = mc.player.pick(reach, 1.0f, false);
		if (hr instanceof BlockHitResult bh && hr.getType() == HitResult.Type.BLOCK) {
			return bh.getBlockPos();
		}
		return null;
	}

	public static void leftClick() {
		clicksHandled++;
		switch (mode) {
			case SELECT -> setCorner(1);
			case MOVE -> nudge(1);
			case EDIT -> edit(false);
			case SWAP -> SchematicBuilderMod.swapLooked(SchematicBuilderMod.swapToBlock());
		}
	}

	public static void rightClick() {
		clicksHandled++;
		switch (mode) {
			case SELECT -> setCorner(2);
			case MOVE -> nudge(-1);
			case EDIT -> edit(true);
			case SWAP -> pickSwapBlock();
		}
	}

	/** Swap mode, right-click: the block you look at becomes the block to swap to. */
	private static void pickSwapBlock() {
		BlockPos p = lookedAt(BuilderConfig.get().wandReach);
		Minecraft mc = Minecraft.getInstance();
		if (p == null || mc.level == null) {
			SchematicBuilderMod.message("Aim at a block you want to build with, then right-click", 0xFFD24A);
			lastAction = "swap: no block";
			return;
		}
		net.minecraft.world.level.block.Block b = mc.level.getBlockState(p).getBlock();
		BuilderConfig.get().swapTo = BlockSwaps.id(b);
		BuilderConfig.save();
		lastAction = "swap-to " + BlockSwaps.id(b);
		SchematicBuilderMod.message("Swap to: " + BlockSwaps.name(b) + ". Now left-click a ghost or red block to swap it", 0x4FC3F7);
	}

	public static void setCorner(int which) {
		BlockPos p = target();
		if (p == null) {
			SchematicBuilderMod.message("No block in range. Aim at a block, or sneak and click to use your feet", 0xFFD24A);
			lastAction = "no target";
			return;
		}
		setCorner(which, p);
	}

	public static void setCorner(int which, BlockPos p) {
		if (which == 1) {
			Selection.c1 = p.immutable();
		} else {
			Selection.c2 = p.immutable();
		}
		lastAction = "corner " + which + " " + Selection.pos(p);
		String extra = Selection.complete() ? "   box " + Selection.sizeText() : "";
		SchematicBuilderMod.message("Corner " + which + " set (" + Selection.pos(p) + ")" + extra, which == 1 ? 0x7DDC9A : 0x4FC3F7);
	}

	private static void nudge(int sign) {
		Placement p = SchematicBuilderMod.placement;
		Minecraft mc = Minecraft.getInstance();
		if (p == null || mc.player == null) {
			SchematicBuilderMod.message("Load a schematic first (open the menu)", 0xFFD24A);
			return;
		}
		int amount = mc.player.isShiftKeyDown() ? 10 : 1;
		float pitch = mc.player.getXRot();
		Direction d = pitch < -50 ? Direction.UP : pitch > 50 ? Direction.DOWN : mc.player.getDirection();
		int n = amount * sign;
		p.move(d.getStepX() * n, d.getStepY() * n, d.getStepZ() * n);
		SchematicBuilderMod.savePlacement();
		lastAction = "moved " + d.getName() + " " + n;
		SchematicBuilderMod.message("Moved " + Math.abs(n) + " " + (sign > 0 ? d.getName() : d.getOpposite().getName()) + "  corner at " + Selection.pos(p.origin()), 0x4F8CFF);
	}

	private static void edit(boolean fill) {
		if (!Selection.canEdit()) {
			SchematicBuilderMod.message("Delete and Fill only work in singleplayer with cheats or when you are op", 0xFF6B6B);
			mode = Mode.SELECT;
			return;
		}
		if (!Selection.complete()) {
			SchematicBuilderMod.message("Set both corners first (Select mode)", 0xFFD24A);
			return;
		}
		String what = fill ? "fill" : "delete";
		long now = System.currentTimeMillis();
		if (!armed.equals(what) || now - armedAt > 5000) {
			armed = what;
			armedAt = now;
			lastAction = "armed " + what;
			SchematicBuilderMod.message((fill ? "Fill " + Selection.sizeText() + " with " + BuilderConfig.get().fillBlock : "Delete " + Selection.sizeText())
				+ "? Click again to confirm", 0xFFD24A);
			return;
		}
		armed = "";
		int n = fill ? Selection.queueFill(Selection.parseBlock(BuilderConfig.get().fillBlock)) : Selection.queueDelete();
		lastAction = what + " " + n;
		SchematicBuilderMod.message(n < 0 ? "Unknown fill block: " + BuilderConfig.get().fillBlock : (fill ? "Filling" : "Deleting") + " in " + n + " /fill command" + (n == 1 ? "" : "s"), 0x7DDC9A);
	}
}
