package dev.glchd.rapidrampart;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RapidRampartMod implements ClientModInitializer {
	public static final String MOD_ID = "rapid_rampart";
	public static final Logger LOGGER = LoggerFactory.getLogger("RapidRampart");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static KeyMapping TOGGLE;
	public static KeyMapping OPEN_MENU;
	public static KeyMapping CYCLE;
	public static KeyMapping CANCEL;
	public static KeyMapping WHEEL;

	/** Build mode is per session, never saved: you always start in normal play. */
	public static boolean buildMode;
	/** Point A, or null when nothing is selected. */
	public static BlockPos pointA;
	/** Live preview of the shape (what would be built if you clicked now). */
	public static List<BlockPos> preview = List.of();
	/** Where the cursor would put point A / point B this tick. */
	public static BlockPos cursor;
	public static boolean previewTooBig;
	/** Axis the current preview runs along (X, Y, Z, diagonal, 3D, XZ). */
	public static String axisLabel = "";
	private static boolean awaitRelease;
	private static int statusTick;

	@Override
	public void onInitializeClient() {
		RampartConfig.load();
		TOGGLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rapid_rampart.toggle", InputConstants.KEY_NUMPAD9, CATEGORY));
		OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rapid_rampart.open_menu", InputConstants.KEY_ADD, CATEGORY));
		CYCLE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rapid_rampart.cycle", 86, CATEGORY));
		WHEEL = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rapid_rampart.wheel", InputConstants.KEY_RALT, CATEGORY));
		CANCEL = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rapid_rampart.cancel", InputConstants.KEY_NUMPADENTER, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(RapidRampartMod::onTick);
		LOGGER.info("Wall Builder ready. Numpad 9 build mode, Numpad - preset, Numpad + settings.");
	}

	public static void say(Minecraft mc, String msg, boolean good) {
		if (mc.player != null && RampartConfig.get().actionBar) {
			mc.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(good ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
		}
	}

	public static void sayPreset(Minecraft mc) {
		Preset p = RampartConfig.get().active();
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(Component.literal("Wall Builder: ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(p.name).withStyle(ChatFormatting.GOLD))
				.append(Component.literal("  (" + p.shapeName() + (buildMode ? "" : ", build mode off") + ")").withStyle(ChatFormatting.GRAY)), false);
		}
	}

	private static void click(Minecraft mc, float pitch) {
		if (RampartConfig.get().sounds && mc.player != null) {
			mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.25f, pitch);
		}
	}

	public static void clearSelection() {
		pointA = null;
		preview = List.of();
	}

	private static void onTick(Minecraft mc) {
		if (mc.gui.screen() == null) {
			while (OPEN_MENU.consumeClick()) {
				if (mc.player != null) {
					mc.gui.setScreen(new RampartScreen(null));
				}
			}
			while (TOGGLE.consumeClick()) {
				if (!RampartConfig.get().enabled) {
					RampartConfig.get().enabled = true;
					RampartConfig.save();
					buildMode = false;
				}
				buildMode = !buildMode;
				clearSelection();
				if (!buildMode && Builder.active()) {
					Builder.cancel(mc, "Build cancelled");
				} else {
					say(mc, "Build mode: " + (buildMode ? "ON  (" + RampartConfig.get().active().name + ")" : "OFF"), buildMode);
				}
			}
			while (CYCLE.consumeClick()) {
				RampartConfig cfg = RampartConfig.get();
				cfg.activePreset = Math.floorMod(cfg.activePreset + 1, cfg.presets.size());
				RampartConfig.save();
				clearSelection();
				sayPreset(mc);
				click(mc, 1.4f);
			}
			while (WHEEL.consumeClick()) {
				if (!RampartConfig.get().enabled) {
					say(mc, "Wall Builder is off (turn it on in Mod Hub, F8)", false);
				} else if (mc.player != null) {
					mc.gui.setScreen(new RampartWheelScreen(false));
				}
			}
			while (CANCEL.consumeClick()) {
				if (Builder.active()) {
					Builder.cancel(mc, "Build cancelled");
				} else if (pointA != null) {
					clearSelection();
					say(mc, "Selection cleared", false);
				}
			}
		} else {
			while (TOGGLE.consumeClick() || OPEN_MENU.consumeClick() || CYCLE.consumeClick() || CANCEL.consumeClick() || WHEEL.consumeClick()) {
			}
		}
		if (!mc.options.keyUse.isDown()) {
			awaitRelease = false;
		}
		if (!RampartConfig.get().enabled) {
			if (buildMode || Builder.active()) {
				buildMode = false;
				if (Builder.active()) {
					Builder.cancel(mc, "Wall Builder turned off");
				}
			}
			clearSelection();
			cursor = null;
			return;
		}
		if (mc.player == null || mc.level == null) {
			clearSelection();
			cursor = null;
			return;
		}
		Builder.tick(mc);
		updatePreview(mc);
		if (++statusTick % 10 == 0 && mc.gui.screen() == null) {
			if (Builder.active()) {
				say(mc, Builder.status(), true);
			} else if (buildMode && pointA != null && cursor != null) {
				Preset p = RampartConfig.get().active();
				int n = preview.size();
				String msg = previewTooBig
					? "Too big: over " + RampartConfig.get().maxBlocks + " blocks (raise Max blocks in Numpad +)"
					: "Placing " + p.shapeName() + " blocks (" + Shapes.dims(p, pointA, cursor) + " = " + n + ")  axis " + axisLabel
						+ (RampartConfig.get().axisLock != Shapes.AXIS_AUTO ? " (locked)" : "");
				say(mc, msg, !previewTooBig);
			}
		}
	}

	private static boolean holdingBlock(LocalPlayer player) {
		ItemStack s = player.getMainHandItem();
		return !s.isEmpty() && s.getItem() instanceof BlockItem;
	}

	/** Where a click on this hit would put a block. */
	private static BlockPos placeAt(Minecraft mc, BlockHitResult hit) {
		BlockState s = mc.level.getBlockState(hit.getBlockPos());
		return s.canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
	}

	/** Long-range look-at for point A and point B (up to Point B range; placing still only happens in reach). */
	private static BlockHitResult farHit(Minecraft mc) {
		HitResult hr = mc.player.pick(RampartConfig.get().pointRange, 1.0f, false);
		if (hr instanceof BlockHitResult bh && hr.getType() == HitResult.Type.BLOCK) {
			return bh;
		}
		return null;
	}

	private static BlockPos lookTarget(Minecraft mc, boolean far) {
		BlockHitResult bh = farHit(mc);
		return bh == null ? null : placeAt(mc, bh);
	}

	private static void updatePreview(Minecraft mc) {
		LocalPlayer player = mc.player;
		RampartConfig cfg = RampartConfig.get();
		if (!buildMode || Builder.active() || !holdingBlock(player)) {
			cursor = null;
			if (!Builder.active()) {
				preview = List.of();
			}
			previewTooBig = false;
			return;
		}
		Preset p = cfg.active();
		if (p.shape == Preset.PANIC) {
			cursor = player.blockPosition();
			preview = Shapes.compute(p, cursor, cursor, cursor);
			previewTooBig = false;
			return;
		}
		cursor = lookTarget(mc, pointA != null);
		if (cursor == null) {
			preview = pointA == null ? List.of() : List.of(pointA);
			return;
		}
		BlockPos a = pointA != null ? pointA : cursor;
		axisLabel = Shapes.resolve(p, a, cursor, cfg.axisLock).axis();
		BlockPos b = pointA != null ? cursor : (p.oneClick() ? cursor : cursor);
		List<BlockPos> all = Shapes.compute(p, a, b, player.blockPosition());
		previewTooBig = all.size() > cfg.maxBlocks;
		if (pointA == null && !p.oneClick()) {
			preview = List.of(cursor);
		} else {
			preview = all;
		}
	}

	/** Right-click hook. Returns true to swallow the vanilla click. */
	public static boolean onUse(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (!buildMode || player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
			return false;
		}
		if (awaitRelease) {
			return true;
		}
		HitResult vanillaHit = mc.hitResult;
		boolean lookingAtAir = vanillaHit == null || vanillaHit.getType() == HitResult.Type.MISS;
		if (Builder.active()) {
			awaitRelease = true;
			BlockPos far = lookTarget(mc, true);
			if (far == null) {
				Builder.cancel(mc, "Build cancelled");
			}
			return true;
		}
		if (!holdingBlock(player)) {
			if (pointA != null && lookingAtAir) {
				clearSelection();
				say(mc, "Selection cleared", false);
				return true;
			}
			return false;
		}
		RampartConfig cfg = RampartConfig.get();
		Preset p = cfg.active();
		awaitRelease = true;
		if (p.shape == Preset.PANIC) {
			BlockPos feet = player.blockPosition();
			startBuild(mc, Shapes.compute(p, feet, feet, feet));
			return true;
		}
		if (pointA == null) {
			BlockHitResult bh = farHit(mc);
			if (bh == null) {
				return false; // normal use on air (nothing to anchor to)
			}
			BlockPos a = placeAt(mc, bh);
			if (p.oneClick()) {
				if (p.shape == Preset.PILLAR) {
					// clicking the underside of a block builds the pillar downward
					boolean down = bh.getDirection() == net.minecraft.core.Direction.DOWN;
					Preset tmp = p.copy();
					tmp.height = 0;
					BlockPos end = down ? a.below(p.height - 1) : a.above(p.height - 1);
					startBuild(mc, Shapes.compute(tmp, a, end, player.blockPosition()));
				} else {
					startBuild(mc, Shapes.compute(p, a, a, player.blockPosition()));
				}
				return true;
			}
			pointA = a;
			click(mc, 1.2f);
			say(mc, "Point A set. Look at the end and right-click (air cancels)", true);
			return true;
		}
		BlockPos b = lookTarget(mc, true);
		if (b == null) {
			clearSelection();
			say(mc, "Selection cleared", false);
			return true;
		}
		List<BlockPos> all = Shapes.compute(p, pointA, b, player.blockPosition());
		startBuild(mc, all);
		return true;
	}

	private static void startBuild(Minecraft mc, List<BlockPos> all) {
		RampartConfig cfg = RampartConfig.get();
		if (all.size() > cfg.maxBlocks) {
			say(mc, "Too big: " + all.size() + " blocks, max is " + cfg.maxBlocks + ". Change it with Numpad +", false);
			return;
		}
		List<BlockPos> todo = all.stream().filter(pos -> Builder.isTarget(mc.level, pos, cfg)).toList();
		clearSelection();
		if (todo.isEmpty()) {
			say(mc, "Nothing to place there", false);
			return;
		}
		click(mc, 0.9f);
		Builder.start(mc, todo, mc.player.getMainHandItem().getItem());
		preview = List.of();
	}

	/** Small helper used by the renderer for the cursor box. */
	public static Vec3 eye(Minecraft mc) {
		return mc.player.getEyePosition();
	}
}
