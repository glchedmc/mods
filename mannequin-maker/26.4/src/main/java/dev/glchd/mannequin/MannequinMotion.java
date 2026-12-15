package dev.glchd.mannequin;

import dev.glchd.mannequin.mixin.MannequinAccessor;
import dev.glchd.mannequin.net.Packets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;

/** Queued walk/run/turn/etc actions. Ticks only busy mannequins so a line of 500 stays cheap when idle. */
public final class MannequinMotion {
	private static final double WALK_SPEED = 0.216;
	private static final double RUN_SPEED = 0.281;
	private static final double BACK_SPEED = 0.18;
	private static final int TURN_TICKS = 6;
	private static final Map<UUID, Controller> ACTIVE = new ConcurrentHashMap<>();

	private MannequinMotion() {
	}

	public static boolean isBusy(UUID id) {
		return ACTIVE.containsKey(id);
	}

	public static void handleDo(ServerPlayer player, Packets.DoRequest req) {
		if (!MannequinActions.checkAllowed(player)) {
			return;
		}
		List<Step> steps = new ArrayList<>();
		for (Packets.ActionStep s : req.steps()) {
			Step step = Step.parse(s.type(), s.amount());
			if (step != null) {
				steps.add(step);
			}
		}
		if (steps.isEmpty()) {
			player.sendSystemMessage(Component.literal("No actions to play.").withStyle(ChatFormatting.RED));
			return;
		}
		play(player, req.target(), req.loop(), steps);
	}

	public static void play(ServerPlayer player, String target, boolean loop, List<Step> steps) {
		if (steps.isEmpty()) {
			return;
		}
		boolean stopOnly = steps.size() == 1 && steps.get(0).type == Kind.STOP;
		List<Mannequin> found = resolveTargets(player, target);
		if (found.isEmpty()) {
			player.sendSystemMessage(Component.literal("No mannequins matched \"" + target + "\".").withStyle(ChatFormatting.RED));
			return;
		}
		int n = 0;
		for (Mannequin mannequin : found) {
			if (stopOnly) {
				stopEntity(mannequin);
				n++;
				continue;
			}
			Controller c = new Controller();
			c.id = mannequin.getUUID();
			c.dimension = mannequin.level().dimension();
			c.owner = player.getUUID();
			c.steps = new ArrayList<>(steps);
			c.loop = loop;
			c.index = 0;
			c.wasImmovable = MannequinActions.data(mannequin).getBooleanOr(MannequinActions.TAG_COMBAT, false) ? false : true;
			if (mannequin instanceof MannequinAccessor acc) {
				acc.mannequinmaker$setImmovable(false);
			}
			c.begin(mannequin, player);
			ACTIVE.put(c.id, c);
			n++;
		}
		String loopNote = loop ? " (looping)" : "";
		player.sendSystemMessage(Component.literal("Told " + n + " mannequin" + (n == 1 ? "" : "s") + " to " + describe(steps) + loopNote + ".")
			.withStyle(ChatFormatting.GREEN));
	}

	public static void stopEntity(Mannequin mannequin) {
		Controller c = ACTIVE.remove(mannequin.getUUID());
		resetMotion(mannequin, c == null || c.wasImmovable, false);
	}

	public static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Controller>> it = ACTIVE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Controller> e = it.next();
			Controller c = e.getValue();
			ServerLevel level = server.getLevel(c.dimension);
			if (level == null) {
				continue;
			}
			Entity entity = level.getEntity(c.id);
			if (!(entity instanceof Mannequin mannequin) || mannequin.isRemoved()) {
				it.remove();
				continue;
			}
			ServerPlayer commander = server.getPlayerList().getPlayer(c.owner);
			if (!c.tick(mannequin, commander)) {
				it.remove();
				resetMotion(mannequin, c.wasImmovable, c.blockingHold);
			}
		}
	}

	public static List<Mannequin> resolveTargets(ServerPlayer player, String raw) {
		String target = Profiles.normalize(raw).toLowerCase(Locale.ROOT);
		if (target.isEmpty() || target.equals("all")) {
			return MannequinActions.allOwned(player);
		}
		if (target.equals("line") || target.equals("grid") || target.equals("last")) {
			List<UUID> ids = MannequinActions.lastFormation(player.getUUID());
			List<Mannequin> out = new ArrayList<>();
			for (UUID id : ids) {
				Entity e = player.level().getEntityInAnyDimension(id);
				if (e instanceof Mannequin m && MannequinActions.isOwnedBy(m, player.getUUID())) {
					out.add(m);
				}
			}
			return out;
		}
		if (target.equals("looking") || target.equals("look") || target.equals("aim")) {
			Mannequin hit = lookingAt(player);
			return hit == null ? List.of() : List.of(hit);
		}
		List<Mannequin> owned = MannequinActions.allOwned(player);
		List<Mannequin> match = new ArrayList<>();
		UUID uuid = Profiles.parseUuid(target).orElse(null);
		for (Mannequin m : owned) {
			if (uuid != null && (uuid.equals(m.getUUID()) || profileUuid(m, uuid))) {
				match.add(m);
				continue;
			}
			String name = m.getCustomName() == null ? "" : m.getCustomName().getString();
			if (name.equalsIgnoreCase(raw.trim())) {
				match.add(m);
			}
		}
		return match;
	}

	private static boolean profileUuid(Mannequin m, UUID uuid) {
		try {
			return uuid.equals(m.getProfile().partialProfile().id());
		} catch (Exception e) {
			return false;
		}
	}

	private static Mannequin lookingAt(ServerPlayer player) {
		Vec3 from = player.getEyePosition();
		Vec3 dir = player.getLookAngle();
		Vec3 to = from.add(dir.scale(64.0));
		AABB box = player.getBoundingBox().expandTowards(dir.scale(64.0)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(
			player.level(),
			player,
			from,
			to,
			box,
			e -> e instanceof Mannequin m && MannequinActions.isOwnedBy(m, player.getUUID()),
			0.0F
		);
		return hit != null && hit.getEntity() instanceof Mannequin m ? m : null;
	}

	private static void resetMotion(Mannequin mannequin, boolean immovable, boolean keepBlock) {
		mannequin.setSprinting(false);
		mannequin.setDeltaMovement(Vec3.ZERO);
		if (mannequin.isUsingItem() && !keepBlock) {
			mannequin.stopUsingItem();
		}
		if (mannequin instanceof MannequinAccessor acc) {
			acc.mannequinmaker$setImmovable(immovable);
		}
	}

	private static String describe(List<Step> steps) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < steps.size(); i++) {
			if (i > 0) {
				b.append(", ");
			}
			b.append(steps.get(i).type.name().toLowerCase(Locale.ROOT));
			if (steps.get(i).amount != 0 && steps.get(i).type != Kind.FACE && steps.get(i).type != Kind.STOP) {
				b.append(' ').append(trim(steps.get(i).amount));
			}
		}
		return b.toString();
	}

	private static String trim(double v) {
		if (Math.abs(v - Math.rint(v)) < 1.0E-6) {
			return Integer.toString((int) Math.rint(v));
		}
		return Double.toString(v);
	}

	public enum Kind {
		WALK, RUN, BACK, TURN, FACE, SWING, BLOCK, JUMP, SNEAK, STAND, STOP
	}

	public static final class Step {
		public final Kind type;
		public final double amount;

		public Step(Kind type, double amount) {
			this.type = type;
			this.amount = amount;
		}

		public static Step parse(String raw, double amount) {
			String t = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
			return switch (t) {
				case "walk" -> new Step(Kind.WALK, amount <= 0 ? 10 : amount);
				case "run" -> new Step(Kind.RUN, amount <= 0 ? 10 : amount);
				case "back", "backward" -> new Step(Kind.BACK, amount <= 0 ? 10 : amount);
				case "turn", "turnright", "right" -> new Step(Kind.TURN, amount == 0 ? 90 : amount);
				case "left", "turnleft" -> new Step(Kind.TURN, amount == 0 ? -90 : -Math.abs(amount));
				case "around", "turnaround" -> new Step(Kind.TURN, 180);
				case "face", "faceme" -> new Step(Kind.FACE, 0);
				case "swing" -> new Step(Kind.SWING, amount <= 0 ? 1 : amount);
				case "block" -> new Step(Kind.BLOCK, amount);
				case "jump" -> new Step(Kind.JUMP, amount <= 0 ? 1 : amount);
				case "sneak" -> new Step(Kind.SNEAK, amount);
				case "stand", "unsneak" -> new Step(Kind.STAND, 0);
				case "stop" -> new Step(Kind.STOP, 0);
				default -> null;
			};
		}
	}

	private static final class Controller {
		UUID id;
		net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
		UUID owner;
		List<Step> steps;
		boolean loop;
		boolean wasImmovable;
		int index;
		Kind kind;
		double remaining;
		int ticks;
		int stuck;
		float startYaw, targetYaw;
		double lastX, lastZ;
		boolean blockingHold;

		void begin(Mannequin mannequin, ServerPlayer commander) {
			startStep(mannequin, commander, steps.get(index));
		}

		/** @return false when finished and should be removed */
		boolean tick(Mannequin mannequin, ServerPlayer commander) {
			if (kind == Kind.STOP) {
				return false;
			}
			boolean done = switch (kind) {
				case WALK, RUN, BACK -> tickMove(mannequin);
				case TURN, FACE -> tickTurn(mannequin);
				case SWING -> tickSwing(mannequin);
				case BLOCK -> tickBlock(mannequin);
				case JUMP -> tickJump(mannequin);
				case SNEAK, STAND -> {
					ticks--;
					yield ticks <= 0;
				}
				default -> true;
			};
			if (!done) {
				return true;
			}
			index++;
			if (index >= steps.size()) {
				if (loop) {
					index = 0;
				} else {
					return false;
				}
			}
			startStep(mannequin, commander, steps.get(index));
			return kind != Kind.STOP;
		}

		private void startStep(Mannequin mannequin, ServerPlayer commander, Step step) {
			kind = step.type;
			remaining = step.amount;
			ticks = 0;
			stuck = 0;
			lastX = mannequin.getX();
			lastZ = mannequin.getZ();
			mannequin.setSprinting(kind == Kind.RUN);
			switch (kind) {
				case WALK, RUN, BACK -> remaining = Math.max(0.25, step.amount);
				case TURN -> {
					startYaw = mannequin.getYRot();
					targetYaw = startYaw + (float) step.amount;
					ticks = 0;
				}
				case FACE -> {
					startYaw = mannequin.getYRot();
					if (commander != null) {
						double dx = commander.getX() - mannequin.getX();
						double dz = commander.getZ() - mannequin.getZ();
						targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
					} else {
						targetYaw = startYaw;
					}
					ticks = 0;
				}
				case SWING -> {
					remaining = Math.max(1, Math.rint(step.amount));
					swingNow(mannequin);
					ticks = 6;
				}
				case BLOCK -> {
					// amount > 0: raise and hold; amount < 0: lower; 0: toggle.
					// Hold until Stop when this is the last / only step, so
					// "/mannequin do all block" actually keeps the shield up.
					boolean raise;
					if (step.amount < 0) {
						raise = false;
					} else if (step.amount > 0) {
						raise = true;
					} else {
						raise = !mannequin.isUsingItem();
					}
					applyBlock(mannequin, raise);
					blockingHold = raise;
					ticks = 2;
				}
				case JUMP -> {
					remaining = Math.max(1, Math.rint(step.amount));
					if (mannequin.onGround()) {
						mannequin.jumpFromGround();
					}
					ticks = 0;
				}
				case SNEAK -> {
					boolean on = step.amount >= 0 && (step.amount > 0 || mannequin.getPose() != Pose.CROUCHING);
					if (step.amount == 0) {
						on = mannequin.getPose() != Pose.CROUCHING;
					}
					applySneak(mannequin, on || step.amount > 0);
					if (step.amount == 0) {
						applySneak(mannequin, mannequin.getPose() != Pose.CROUCHING);
					}
					if (step.amount < 0) {
						applySneak(mannequin, false);
					}
					ticks = 2;
				}
				case STAND -> {
					applySneak(mannequin, false);
					ticks = 2;
				}
				case STOP -> {
				}
			}
		}

		private boolean tickMove(Mannequin mannequin) {
			applyGravity(mannequin);
			double speed = kind == Kind.RUN ? RUN_SPEED : kind == Kind.BACK ? BACK_SPEED : WALK_SPEED;
			if (mannequin.getPose() == Pose.CROUCHING) {
				speed *= 0.3;
			}
			if (kind == Kind.RUN) {
				mannequin.setSprinting(true);
			}
			Vec3 fwd = Vec3.directionFromRotation(0.0F, mannequin.getYRot());
			if (kind == Kind.BACK) {
				fwd = fwd.scale(-1);
			}
			double yVel = mannequin.getDeltaMovement().y;
			Vec3 delta = new Vec3(fwd.x * speed, yVel, fwd.z * speed);
			double x0 = mannequin.getX();
			double z0 = mannequin.getZ();
			mannequin.move(MoverType.SELF, delta);
			double moved = Math.hypot(mannequin.getX() - x0, mannequin.getZ() - z0);
			remaining -= moved;
			if (moved < 0.01 && mannequin.onGround()) {
				stuck++;
				if (stuck > 15) {
					mannequin.setSprinting(false);
					return true;
				}
			} else {
				stuck = 0;
			}
			if (mannequin.onGround()) {
				mannequin.setDeltaMovement(mannequin.getDeltaMovement().x, 0, mannequin.getDeltaMovement().z);
			}
			return remaining <= 0;
		}

		private boolean tickTurn(Mannequin mannequin) {
			ticks++;
			float t = Math.min(1.0F, ticks / (float) TURN_TICKS);
			float yaw = Mth.rotLerp(t, startYaw, targetYaw);
			mannequin.setYRot(yaw);
			mannequin.setYHeadRot(yaw);
			mannequin.setYBodyRot(yaw);
			return t >= 1.0F;
		}

		private boolean tickSwing(Mannequin mannequin) {
			ticks--;
			if (ticks > 0) {
				return false;
			}
			remaining -= 1;
			if (remaining <= 0) {
				return true;
			}
			swingNow(mannequin);
			ticks = 6;
			return false;
		}

		private boolean tickBlock(Mannequin mannequin) {
			if (blockingHold) {
				applyBlock(mannequin, true);
				boolean moreSteps = index < steps.size() - 1 || (loop && steps.size() > 1);
				if (!moreSteps) {
					return false; // hold until Stop
				}
			}
			ticks--;
			return ticks <= 0;
		}

		private boolean tickJump(Mannequin mannequin) {
			applyGravity(mannequin);
			mannequin.move(MoverType.SELF, mannequin.getDeltaMovement());
			ticks++;
			if (!mannequin.onGround() && ticks < 40) {
				return false;
			}
			remaining -= 1;
			if (remaining <= 0 || ticks >= 40) {
				return true;
			}
			if (mannequin.onGround()) {
				mannequin.jumpFromGround();
				ticks = 0;
			}
			return false;
		}

		private void applyGravity(Mannequin mannequin) {
			Vec3 v = mannequin.getDeltaMovement();
			if (!mannequin.onGround()) {
				mannequin.setDeltaMovement(v.x, v.y - 0.08, v.z);
			}
		}

		private void swingNow(Mannequin mannequin) {
			mannequin.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}

		private void applyBlock(Mannequin mannequin, boolean raise) {
			if (raise) {
				InteractionHand hand = MannequinActions.shieldHand(mannequin);
				if (hand != null && !mannequin.isUsingItem()) {
					mannequin.startUsingItem(hand);
				}
			} else if (mannequin.isUsingItem()) {
				mannequin.stopUsingItem();
			}
		}

		private void applySneak(Mannequin mannequin, boolean on) {
			mannequin.setShiftKeyDown(on);
			mannequin.setPose(on ? Pose.CROUCHING : Pose.STANDING);
		}
	}
}
