package dev.glchd.rapidrampart;

import dev.glchd.rapidrampart.mixin.LocalPlayerAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Runs one build job: places queued blocks with real use-item-on packets, only within reach. */
public final class Builder {
	private Builder() {
	}

	private static final Direction[] SUPPORT_ORDER = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};

	private static List<BlockPos> remaining = new ArrayList<>();
	private static final Map<BlockPos, Integer> attempts = new HashMap<>();
	/** Tick each block was last placed; it only counts as done once the server has kept it for CONFIRM_TICKS. */
	private static final Map<BlockPos, Integer> placedAt = new HashMap<>();
	private static final int CONFIRM_TICKS = 20;
	private static int now;
	private static Item item;
	private static boolean active;
	private static int placed;
	private static int total;
	private static int cooldown;
	private static int ticksSincePlace;
	private static boolean placedViaHookThisTick;
	private static String status = "";
	/** Verbose placement log, used by the in-game test. */
	public static boolean debug = false;

	// planned placements for this tick
	private static final List<Plan> plans = new ArrayList<>();
	private static float realYaw, realPitch;
	private static boolean aimed;

	private record Plan(BlockPos target, BlockHitResult hit, float yaw, float pitch) {
	}

	public static boolean active() {
		return active;
	}

	public static List<BlockPos> remaining() {
		return remaining;
	}

	public static String status() {
		return status;
	}

	public static int placed() {
		return placed;
	}

	public static int total() {
		return total;
	}

	public static void start(Minecraft mc, List<BlockPos> targets, Item it) {
		remaining = new ArrayList<>(targets);
		attempts.clear();
		placedAt.clear();
		item = it;
		active = true;
		placed = 0;
		total = targets.size();
		cooldown = 0;
		ticksSincePlace = 0;
		status = "";
	}

	public static void cancel(Minecraft mc, String why) {
		if (!active) {
			return;
		}
		active = false;
		remaining = new ArrayList<>();
		plans.clear();
		RapidRampartMod.say(mc, why + " (" + placed + " placed)", false);
	}

	private static void finish(Minecraft mc) {
		active = false;
		remaining = new ArrayList<>();
		plans.clear();
		RapidRampartMod.say(mc, "Built " + placed + " block" + (placed == 1 ? "" : "s"), true);
		if (RampartConfig.get().sounds && mc.player != null) {
			mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.4f, 1.4f);
		}
	}

	/** End of client tick: timers, stall checks, and the fallback path when riding something. */
	public static void tick(Minecraft mc) {
		if (!active) {
			return;
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null) {
			active = false;
			return;
		}
		RampartConfig cfg = RampartConfig.get();
		if (!placedViaHookThisTick && player.isPassenger() && mc.gui.screen() == null) {
			// sendPosition is not called while riding; place here with an explicit look packet instead.
			if (cooldown <= 0) {
				planPlacements(mc, player);
				doPlacements(mc, player, true);
			}
		}
		placedViaHookThisTick = false;
		now++;
		if (cooldown > 0) {
			cooldown--;
		}
		ticksSincePlace++;
		pruneDone(mc.level);
		if (remaining.isEmpty()) {
			finish(mc);
			return;
		}
		if (ticksSincePlace > cfg.stallTimeout * 20) {
			cancel(mc, "Build stopped: nothing in reach for " + cfg.stallTimeout + "s");
			return;
		}
		if (!cfg.continueWhileWalking && ticksSincePlace > 10 && !anyReachable(mc, player)) {
			cancel(mc, "Build finished: rest is out of reach");
			return;
		}
		if (ticksSincePlace > 10) {
			BlockPos next = nextSupported(mc);
			status = "Walk closer: " + remaining.size() + " left" + (next == null ? "" : ", next at " + next.getX() + " " + next.getY() + " " + next.getZ());
		} else {
			status = "Building " + placed + "/" + total;
		}
	}

	public static void beforeSendPosition(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		plans.clear();
		aimed = false;
		if (!active || player != mc.player || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
			return;
		}
		if (cooldown > 0) {
			return;
		}
		planPlacements(mc, player);
		RampartConfig cfg = RampartConfig.get();
		if (!plans.isEmpty() && cfg.rotateMode != 0) {
			Plan first = plans.get(0);
			realYaw = player.getYRot();
			realPitch = player.getXRot();
			player.setYRot(first.yaw);
			player.setXRot(first.pitch);
			aimed = true;
		}
	}

	public static void afterSendPosition(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		if (plans.isEmpty() || player != mc.player) {
			return;
		}
		RampartConfig cfg = RampartConfig.get();
		if (aimed && cfg.rotateMode == 1) {
			// silent: the server saw the aim; put the camera back. The next movement packet sends the real look once.
			player.setYRot(realYaw);
			player.setXRot(realPitch);
		} else if (aimed && cfg.rotateMode == 2) {
			player.setYHeadRot(player.getYRot());
		}
		aimed = false;
		doPlacements(mc, player, false);
		placedViaHookThisTick = true;
	}

	/**
	 * Drops finished blocks. A block we placed is only finished once it has survived CONFIRM_TICKS, so a placement
	 * the server rejects (lag, a setback, a protected area) turns back into air and is retried instead of lost.
	 */
	private static void pruneDone(ClientLevel level) {
		RampartConfig cfg = RampartConfig.get();
		remaining.removeIf(p -> {
			if (attempts.getOrDefault(p, 0) >= 4) {
				return true;
			}
			if (isTarget(level, p, cfg)) {
				return false;
			}
			Integer at = placedAt.get(p);
			if (at == null) {
				return true; // someone else filled it
			}
			if (now - at >= CONFIRM_TICKS) {
				placed++;
				return true;
			}
			return false;
		});
	}

	public static boolean isTarget(ClientLevel level, BlockPos pos, RampartConfig cfg) {
		BlockState s = level.getBlockState(pos);
		if (s.isAir()) {
			return true;
		}
		if (!s.canBeReplaced()) {
			return false;
		}
		boolean fluid = !s.getFluidState().isEmpty();
		return fluid ? cfg.replaceFluids : cfg.replacePlants;
	}

	private static double reach(LocalPlayer player) {
		return player.blockInteractionRange() - RampartConfig.get().reachMargin;
	}

	private static boolean anyReachable(Minecraft mc, LocalPlayer player) {
		for (BlockPos p : remaining) {
			if (findHit(mc.level, player, p) != null) {
				return true;
			}
		}
		return false;
	}

	private static void planPlacements(Minecraft mc, LocalPlayer player) {
		plans.clear();
		pruneDone(mc.level);
		if (remaining.isEmpty()) {
			return;
		}
		RampartConfig cfg = RampartConfig.get();
		Vec3 eye = player.getEyePosition();
		// lowest first, then nearest, so every block has something under or beside it
		List<BlockPos> order = new ArrayList<>(remaining);
		order.sort((a, b) -> {
			if (a.getY() != b.getY()) {
				return Integer.compare(a.getY(), b.getY());
			}
			return Double.compare(a.distToCenterSqr(eye), b.distToCenterSqr(eye));
		});
		AABB body = player.getBoundingBox();
		if (debug && now % 20 == 0) {
			BlockPos f = order.get(0);
			StringBuilder sb = new StringBuilder();
			for (Direction d : SUPPORT_ORDER) {
				BlockPos n = f.relative(d);
				BlockState ns = mc.level.getBlockState(n);
				Vec3 loc = Vec3.atCenterOf(f).add(d.getStepX() * 0.5, d.getStepY() * 0.5, d.getStepZ() * 0.5);
				sb.append(d).append(':').append(ns.getBlock().getName().getString()).append('@').append(String.format("%.2f", loc.distanceTo(eye))).append(' ');
			}
			RapidRampartMod.LOGGER.info("[plan] eye={} first={} body={} reach={} {}", eye, f, body, reach(player), sb);
		}
		List<BlockPos> claimed = new ArrayList<>();
		for (BlockPos p : order) {
			if (plans.size() >= cfg.placementsPerTick) {
				break;
			}
			if (!isTarget(mc.level, p, cfg)) {
				continue; // placed, waiting for the server to confirm
			}
			if (new AABB(p).intersects(body)) {
				continue;
			}
			BlockHitResult hit = findHit(mc.level, player, p);
			if (hit == null) {
				continue;
			}
			// a later placement this tick may need one placed earlier this tick as support; only allow existing support
			if (!claimed.isEmpty() && claimed.contains(hit.getBlockPos())) {
				continue;
			}
			Vec3 d = hit.getLocation().subtract(eye);
			float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0f;
			float pitch = (float) (-(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG));
			plans.add(new Plan(p, hit, Mth.wrapDegrees(yaw), Math.clamp(pitch, -90f, 90f)));
			claimed.add(p);
		}
	}

	private static void doPlacements(Minecraft mc, LocalPlayer player, boolean explicitLook) {
		RampartConfig cfg = RampartConfig.get();
		boolean any = false;
		for (int i = 0; i < plans.size(); i++) {
			Plan plan = plans.get(i);
			if (!isTarget(mc.level, plan.target, cfg)) {
				continue;
			}
			if (!ensureItem(mc, player)) {
				plans.clear();
				cancel(mc, "Out of blocks");
				return;
			}
			if (cfg.rotateMode != 0 && (explicitLook || i > 0)) {
				mc.getConnection().send(new ServerboundMovePlayerPacket.Rot(plan.yaw, plan.pitch, player.onGround(), player.horizontalCollision));
				((LocalPlayerAccessor) player).rapidRampart$setYRotLast(plan.yaw);
				((LocalPlayerAccessor) player).rapidRampart$setXRotLast(plan.pitch);
				if (cfg.rotateMode == 2) {
					player.setYRot(plan.yaw);
					player.setXRot(plan.pitch);
				}
			}
			ItemStack held = player.getMainHandItem();
			InteractionResult r = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, plan.hit);
			attempts.merge(plan.target, 1, Integer::sum);
			if (debug) {
				RapidRampartMod.LOGGER.info("[place] target={} click={} face={} loc={} dist={} result={} nowTarget={} attempts={}",
					plan.target, plan.hit.getBlockPos(), plan.hit.getDirection(), plan.hit.getLocation(),
					String.format("%.2f", player.getEyePosition().distanceTo(plan.hit.getLocation())), r, isTarget(mc.level, plan.target, cfg), attempts.get(plan.target));
			}
			if (r.consumesAction()) {
				if (cfg.swingHand) {
					player.swing(InteractionHand.MAIN_HAND, held.getInteractAnimation(), false);
				}
				any = true;
				if (!isTarget(mc.level, plan.target, cfg)) {
					placedAt.put(plan.target, now);
				}
			}
		}
		plans.clear();
		if (any) {
			ticksSincePlace = 0;
			cooldown = cfg.delayTicks;
		}
	}

	/** Makes sure the main hand holds the build block, pulling more from the hotbar or inventory with normal clicks. */
	private static boolean ensureItem(Minecraft mc, LocalPlayer player) {
		RampartConfig cfg = RampartConfig.get();
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty() && main.is(item)) {
			return true;
		}
		if (cfg.refillAnyBlock && main.getItem() instanceof BlockItem && !main.isEmpty()) {
			item = main.getItem();
			return true;
		}
		Inventory inv = player.getInventory();
		int slot = find(inv, 0, Inventory.SELECTION_SIZE, false);
		if (slot < 0 && cfg.refillAnyBlock) {
			slot = find(inv, 0, Inventory.SELECTION_SIZE, true);
		}
		if (slot >= 0) {
			item = inv.getItem(slot).getItem();
			inv.setSelectedSlot(slot);
			return true;
		}
		if (!cfg.refillFromInventory || mc.gui.screen() != null || player.containerMenu != player.inventoryMenu) {
			return false;
		}
		int src = find(inv, Inventory.SELECTION_SIZE, Inventory.INVENTORY_SIZE, false);
		if (src < 0 && cfg.refillAnyBlock) {
			src = find(inv, Inventory.SELECTION_SIZE, Inventory.INVENTORY_SIZE, true);
		}
		if (src < 0) {
			return false;
		}
		item = inv.getItem(src).getItem();
		mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, src, inv.getSelectedSlot(), ContainerInput.SWAP, player);
		return player.getMainHandItem().is(item);
	}

	private static int find(Inventory inv, int from, int to, boolean anyBlock) {
		for (int i = from; i < to; i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty()) {
				continue;
			}
			if (anyBlock ? isBuildBlock(s) : s.is(item)) {
				return i;
			}
		}
		return -1;
	}

	public static boolean isBuildBlock(ItemStack s) {
		return !s.isEmpty() && s.getItem() instanceof BlockItem bi && bi.getBlock().defaultBlockState().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
	}

	/** Finds a vanilla-valid click for placing at pos: a solid neighbour's face, in reach, preferring faces you can see. */
	public static BlockHitResult findHit(ClientLevel level, LocalPlayer player, BlockPos pos) {
		return findHit(level, player, pos, reach(player));
	}

	/** Nearest unfinished block that already has something to be placed against (where to walk next). */
	public static BlockPos nextSupported(Minecraft mc) {
		if (!active || mc.player == null) {
			return null;
		}
		RampartConfig cfg = RampartConfig.get();
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : remaining) {
			if (!isTarget(mc.level, p, cfg) || findHit(mc.level, mc.player, p, 1.0e6) == null) {
				continue;
			}
			double d = p.distToCenterSqr(mc.player.getEyePosition());
			if (d < bestD) {
				bestD = d;
				best = p;
			}
		}
		return best;
	}

	private static BlockHitResult findHit(ClientLevel level, LocalPlayer player, BlockPos pos, double reach) {
		RampartConfig cfg = RampartConfig.get();
		Vec3 eye = player.getEyePosition();
		double reachSq = reach * reach;
		Vec3 center = Vec3.atCenterOf(pos);
		BlockHitResult best = null;
		boolean bestVisible = false;
		for (Direction d : SUPPORT_ORDER) {
			BlockPos n = pos.relative(d);
			BlockState ns = level.getBlockState(n);
			if (ns.isAir() || ns.canBeReplaced()) {
				continue;
			}
			if (cfg.avoidClickingInteractables && interactable(level, n, ns)) {
				continue;
			}
			Vec3 loc = center.add(d.getStepX() * 0.5, d.getStepY() * 0.5, d.getStepZ() * 0.5);
			if (loc.distanceToSqr(eye) > reachSq) {
				continue;
			}
			Direction face = d.getOpposite();
			Vec3 toEye = eye.subtract(loc);
			boolean visible = toEye.x * face.getStepX() + toEye.y * face.getStepY() + toEye.z * face.getStepZ() > 0;
			if (best == null || (visible && !bestVisible)) {
				best = new BlockHitResult(loc, face, n, false);
				bestVisible = visible;
			}
		}
		return best;
	}

	private static boolean interactable(ClientLevel level, BlockPos pos, BlockState s) {
		if (level.getBlockEntity(pos) != null) {
			return true;
		}
		Block b = s.getBlock();
		return b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock || b instanceof ButtonBlock
			|| b instanceof LeverBlock || b instanceof BedBlock || b instanceof CraftingTableBlock || b instanceof NoteBlock
			|| b instanceof RepeaterBlock || b instanceof ComparatorBlock || b instanceof AnvilBlock || b instanceof GrindstoneBlock
			|| b instanceof StonecutterBlock || b instanceof LoomBlock || b instanceof CartographyTableBlock
			|| b instanceof SmithingTableBlock || b instanceof CakeBlock || b instanceof RespawnAnchorBlock
			|| b instanceof FlowerPotBlock || b instanceof ComposterBlock || b instanceof AbstractCauldronBlock
			|| b instanceof CandleBlock || b instanceof DragonEggBlock;
	}
}
