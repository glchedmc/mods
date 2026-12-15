package dev.glchd.mannequin;

import dev.glchd.mannequin.mixin.MannequinAccessor;
import dev.glchd.mannequin.net.Packets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-side spawn, line/grid formations, equipment, clear, and combat tick. */
public final class MannequinActions {
	public static final String TAG_MARKER = "mm";
	public static final String TAG_OWNER = "owner";
	public static final String TAG_COMBAT = "combat";
	public static final String TAG_FACE = "face";
	public static final String TAG_TOTEMS = "totems";
	public static final int MAX_FORMATION = 500;
	private static final int BATCH = 20;
	private static final double COMBAT_RANGE = 12.0;

	/** 8 horizontal block steps, indexed by yaw octant (0 = south / +Z). */
	private static final int[] OCT_DX = {0, -1, -1, -1, 0, 1, 1, 1};
	private static final int[] OCT_DZ = {1, 1, 0, -1, -1, -1, 0, 1};

	private static final List<FormationJob> JOBS = new ArrayList<>();
	private static final Map<UUID, List<UUID>> LAST_FORMATION = new ConcurrentHashMap<>();

	private MannequinActions() {
	}

	public static void handleSummon(ServerPlayer player, Packets.SummonRequest req) {
		if (!checkAllowed(player)) {
			return;
		}
		if (Profiles.normalize(req.target()).isEmpty()) {
			player.sendSystemMessage(Component.literal("Enter a player name or UUID first.").withStyle(ChatFormatting.RED));
			return;
		}
		summon(player, req.target(), req.combat(), req.nameVisible(), req.invulnerable(), req.facePlayer(), loadoutFrom(req));
	}

	public static void handleGiveHead(ServerPlayer player, String target) {
		if (!checkAllowed(player)) {
			return;
		}
		if (Profiles.normalize(target).isEmpty()) {
			player.sendSystemMessage(Component.literal("Enter a player name or UUID first.").withStyle(ChatFormatting.RED));
			return;
		}
		giveHead(player, target);
	}

	public static void handleClear(ServerPlayer player) {
		if (!checkAllowed(player)) {
			return;
		}
		int removed = clearOwned(player);
		player.sendSystemMessage(Component.literal("Removed " + removed + " of your mannequins.")
			.withStyle(removed > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
	}

	public static void handleLine(ServerPlayer player, Packets.LineRequest req) {
		if (!checkAllowed(player)) {
			return;
		}
		if (Profiles.normalize(req.target()).isEmpty()) {
			player.sendSystemMessage(Component.literal("Enter a player name or UUID first.").withStyle(ChatFormatting.RED));
			return;
		}
		int count = Math.clamp(req.count(), 1, MAX_FORMATION);
		Loadout loadout = loadoutFrom(req.head(), req.chest(), req.legs(), req.feet(), req.mainhand(), req.offhand(), req.totemStock());
		queueFormation(player, req.target(), linePositions(player, count, req.snapEight()), req.randomSkins(),
			req.combat(), req.nameVisible(), req.invulnerable(), req.facePlayer(), loadout, "line");
	}

	public static void handleGrid(ServerPlayer player, Packets.GridRequest req) {
		if (!checkAllowed(player)) {
			return;
		}
		if (Profiles.normalize(req.target()).isEmpty()) {
			player.sendSystemMessage(Component.literal("Enter a player name or UUID first.").withStyle(ChatFormatting.RED));
			return;
		}
		int rows = Math.max(1, req.rows());
		int cols = Math.max(1, req.cols());
		if ((long) rows * (long) cols > MAX_FORMATION) {
			player.sendSystemMessage(Component.literal("A grid can have at most " + MAX_FORMATION + " mannequins (rows × columns).")
				.withStyle(ChatFormatting.RED));
			return;
		}
		Loadout loadout = loadoutFrom(req.head(), req.chest(), req.legs(), req.feet(), req.mainhand(), req.offhand(), req.totemStock());
		queueFormation(player, req.target(), gridPositions(player, rows, cols, req.snapEight()), req.randomSkins(),
			req.combat(), req.nameVisible(), req.invulnerable(), req.facePlayer(), loadout, "grid");
	}

	public static void summon(
		ServerPlayer player,
		String target,
		boolean combat,
		boolean nameVisible,
		boolean invulnerable,
		boolean facePlayer,
		Loadout loadout
	) {
		Profiles.resolve(player.level().getServer(), target, (profile, display, resolved) -> {
			if (player.hasDisconnected()) {
				return;
			}
			Mannequin mannequin = spawnOne(player.level(), player.getUUID(), atFront(player), player.getYRot() + 180.0F,
				profile, display, combat, nameVisible, invulnerable, facePlayer, loadout);
			if (mannequin == null) {
				player.sendSystemMessage(Component.literal("Could not spawn the mannequin.").withStyle(ChatFormatting.RED));
				return;
			}
			remember(player.getUUID(), mannequin.getUUID());
			String mode = combat ? "combat" : "dummy";
			String note = resolved ? "" : " (skin will resolve if Mojang knows this name)";
			player.sendSystemMessage(Component.literal("Summoned " + display + " as a " + mode + " mannequin." + note)
				.withStyle(ChatFormatting.GREEN));
		});
	}

	public static void commandLine(ServerPlayer player, int count, String name, boolean combat, boolean netherite) {
		Loadout loadout = commandLoadout(player, netherite);
		queueFormation(player, name, linePositions(player, Math.clamp(count, 1, MAX_FORMATION), true),
			false, combat, true, false, true, loadout, "line");
	}

	public static void commandGrid(ServerPlayer player, int rows, int cols, String name, boolean netherite) {
		if ((long) rows * (long) cols > MAX_FORMATION) {
			player.sendSystemMessage(Component.literal("A grid can have at most " + MAX_FORMATION + " mannequins (rows × columns).")
				.withStyle(ChatFormatting.RED));
			return;
		}
		Loadout loadout = commandLoadout(player, netherite);
		queueFormation(player, name, gridPositions(player, Math.max(1, rows), Math.max(1, cols), true),
			false, false, true, false, true, loadout, "grid");
	}

	public static void giveHead(ServerPlayer player, String target) {
		Profiles.resolve(player.level().getServer(), target, (profile, display, resolved) -> {
			if (player.hasDisconnected()) {
				return;
			}
			ItemStack head = new ItemStack(Items.PLAYER_HEAD);
			head.set(DataComponents.PROFILE, profile);
			head.set(DataComponents.CUSTOM_NAME, Component.literal(display + "'s Head"));
			if (!player.getInventory().add(head)) {
				ItemEntity drop = player.createItemStackToDrop(head, false, false);
				if (drop != null) {
					player.level().addFreshEntity(drop);
				}
			}
			String note = resolved ? "" : " (unresolved profile)";
			player.sendSystemMessage(Component.literal("Gave you " + display + "'s head." + note)
				.withStyle(ChatFormatting.GREEN));
		});
	}

	public static int clearOwned(ServerPlayer player) {
		UUID owner = player.getUUID();
		int n = 0;
		for (ServerLevel level : player.level().getServer().getAllLevels()) {
			List<? extends Mannequin> found = level.getEntities(EntityTypes.MANNEQUIN, m -> isOwnedBy(m, owner));
			for (Mannequin m : found) {
				MannequinMotion.stopEntity(m);
				m.discard();
				n++;
			}
		}
		LAST_FORMATION.remove(owner);
		return n;
	}

	public static void tickWorld(ServerLevel level) {
		List<? extends Mannequin> ours = level.getEntities(EntityTypes.MANNEQUIN, MannequinActions::isOurs);
		for (Mannequin mannequin : ours) {
			if (!MannequinMotion.isBusy(mannequin.getUUID())) {
				tickCombat(mannequin);
			}
		}
	}

	public static void tickServer(MinecraftServer server) {
		Iterator<FormationJob> it = JOBS.iterator();
		while (it.hasNext()) {
			if (it.next().tick(server)) {
				it.remove();
			}
		}
		MannequinMotion.tick(server);
	}

	public static List<UUID> lastFormation(UUID owner) {
		List<UUID> ids = LAST_FORMATION.get(owner);
		return ids == null ? List.of() : List.copyOf(ids);
	}

	public static List<Mannequin> allOwned(ServerPlayer player) {
		List<Mannequin> out = new ArrayList<>();
		UUID owner = player.getUUID();
		for (ServerLevel level : player.level().getServer().getAllLevels()) {
			out.addAll(level.getEntities(EntityTypes.MANNEQUIN, m -> isOwnedBy(m, owner)));
		}
		return out;
	}

	private static void queueFormation(
		ServerPlayer player,
		String target,
		List<Vec3> spots,
		boolean randomSkins,
		boolean combat,
		boolean nameVisible,
		boolean invulnerable,
		boolean facePlayer,
		Loadout loadout,
		String kind
	) {
		if (spots.isEmpty()) {
			player.sendSystemMessage(Component.literal("Nothing to spawn.").withStyle(ChatFormatting.RED));
			return;
		}
		Profiles.resolve(player.level().getServer(), target, (profile, display, resolved) -> {
			if (player.hasDisconnected()) {
				return;
			}
			List<ResolvableProfile> pool = new ArrayList<>();
			pool.add(profile);
			if (randomSkins) {
				for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
					pool.add(ResolvableProfile.createResolved(other.getGameProfile()));
				}
				while (pool.size() < Math.min(16, spots.size())) {
					pool.add(ResolvableProfile.createUnresolved(UUID.randomUUID()));
				}
			}
			FormationJob job = new FormationJob();
			job.owner = player.getUUID();
			job.dimension = player.level().dimension();
			job.spots = spots;
			job.pool = pool;
			job.randomSkins = randomSkins;
			job.display = display;
			job.combat = combat;
			job.nameVisible = nameVisible;
			job.invulnerable = invulnerable;
			job.facePlayer = facePlayer;
			job.loadout = loadout == null ? new Loadout() : loadout.copy();
			job.kind = kind;
			job.ids = new ArrayList<>();
			LAST_FORMATION.put(job.owner, job.ids);
			JOBS.add(job);
			player.sendSystemMessage(Component.literal("Spawning " + spots.size() + " " + display + " mannequins in a " + kind + "…")
				.withStyle(ChatFormatting.GREEN));
		});
	}

	private static List<Vec3> linePositions(ServerPlayer player, int count, boolean snapEight) {
		List<Vec3> spots = new ArrayList<>(count);
		if (snapEight) {
			int oct = octant(player.getYRot());
			int dx = OCT_DX[oct];
			int dz = OCT_DZ[oct];
			BlockPos base = player.blockPosition().offset(dx * 2, 0, dz * 2);
			for (int i = 0; i < count; i++) {
				spots.add(Vec3.atBottomCenterOf(base.offset(dx * i, 0, dz * i)).add(0, player.getY() - player.getBlockY(), 0));
			}
		} else {
			Vec3 dir = player.getLookAngle();
			if (dir.lengthSqr() < 1.0E-6) {
				dir = new Vec3(0, 0, 1);
			}
			Vec3 start = player.position().add(dir.scale(2.0));
			for (int i = 0; i < count; i++) {
				spots.add(start.add(dir.scale(i)));
			}
		}
		return spots;
	}

	private static List<Vec3> gridPositions(ServerPlayer player, int rows, int cols, boolean snapEight) {
		List<Vec3> spots = new ArrayList<>(rows * cols);
		Vec3 origin;
		Vec3 forward;
		Vec3 right;
		if (snapEight) {
			int oct = octant(player.getYRot());
			forward = new Vec3(OCT_DX[oct], 0, OCT_DZ[oct]);
			right = new Vec3(-OCT_DZ[oct], 0, OCT_DX[oct]);
			BlockPos base = player.blockPosition().offset(OCT_DX[oct] * 2, 0, OCT_DZ[oct] * 2);
			origin = Vec3.atBottomCenterOf(base);
		} else {
			Vec3 look = player.getLookAngle();
			forward = new Vec3(look.x, 0, look.z);
			if (forward.lengthSqr() < 1.0E-6) {
				forward = new Vec3(0, 0, 1);
			} else {
				forward = forward.normalize();
			}
			right = new Vec3(-forward.z, 0, forward.x);
			origin = player.position().add(forward.scale(2.0));
		}
		int mid = (cols - 1) / 2;
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols; c++) {
				spots.add(origin.add(forward.scale(r)).add(right.scale(c - mid)));
			}
		}
		return spots;
	}

	static int octant(float yaw) {
		return Math.floorMod(Math.round(yaw / 45.0F), 8);
	}

	private static Vec3 atFront(ServerPlayer player) {
		Vec3 look = player.getLookAngle();
		return new Vec3(player.getX() + look.x * 2.5, player.getY(), player.getZ() + look.z * 2.5);
	}

	static Mannequin spawnOne(
		ServerLevel level,
		UUID owner,
		Vec3 pos,
		float yaw,
		ResolvableProfile profile,
		String display,
		boolean combat,
		boolean nameVisible,
		boolean invulnerable,
		boolean facePlayer,
		Loadout loadout
	) {
		level.getChunk(Mth.floor(pos.x) >> 4, Mth.floor(pos.z) >> 4);
		double y = groundY(level, pos.x, pos.z, pos.y);
		Mannequin mannequin = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
		if (mannequin == null) {
			return null;
		}
		mannequin.snapTo(pos.x, y, pos.z, yaw, 0.0F);
		mannequin.setYHeadRot(yaw);
		mannequin.setYBodyRot(yaw);
		mannequin.setComponent(DataComponents.PROFILE, profile);
		mannequin.setCustomName(Component.literal(display));
		mannequin.setCustomNameVisible(nameVisible);
		mannequin.setPermanentlyInvulnerable(invulnerable);
		if (mannequin instanceof MannequinAccessor acc) {
			acc.mannequinmaker$setImmovable(!combat);
			acc.mannequinmaker$setHideDescription(true);
		}
		var step = mannequin.getAttribute(Attributes.STEP_HEIGHT);
		if (step != null) {
			step.setBaseValue(1.0);
		}
		applyLoadout(mannequin, loadout);
		writeData(mannequin, owner, combat, facePlayer, loadout == null ? 0 : Math.max(0, loadout.totemStock));
		if (!level.addFreshEntity(mannequin)) {
			return null;
		}
		return mannequin;
	}

	static double groundY(ServerLevel level, double x, double z, double hintY) {
		int bx = Mth.floor(x);
		int bz = Mth.floor(z);
		int hint = Mth.floor(hintY);
		int min = level.getMinY();
		int max = level.getMaxY();
		for (int y = Math.min(max - 1, hint + 8); y >= Math.max(min + 1, hint - 24); y--) {
			if (canStand(level, bx, y, bz)) {
				return y;
			}
		}
		int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
		if (canStand(level, bx, surface, bz) || surface >= min && surface <= max) {
			return surface;
		}
		return hintY;
	}

	private static boolean canStand(ServerLevel level, int x, int y, int z) {
		BlockPos feet = new BlockPos(x, y, z);
		BlockPos below = feet.below();
		BlockPos head = feet.above();
		BlockState floor = level.getBlockState(below);
		if (floor.getCollisionShape(level, below).isEmpty()) {
			return false;
		}
		return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
			&& level.getBlockState(head).getCollisionShape(level, head).isEmpty();
	}

	private static void applyLoadout(Mannequin mannequin, Loadout loadout) {
		if (loadout == null) {
			return;
		}
		setSlot(mannequin, EquipmentSlot.HEAD, loadout.head);
		setSlot(mannequin, EquipmentSlot.CHEST, loadout.chest);
		setSlot(mannequin, EquipmentSlot.LEGS, loadout.legs);
		setSlot(mannequin, EquipmentSlot.FEET, loadout.feet);
		setSlot(mannequin, EquipmentSlot.MAINHAND, loadout.mainhand);
		setSlot(mannequin, EquipmentSlot.OFFHAND, loadout.offhand);
	}

	private static void setSlot(Mannequin mannequin, EquipmentSlot slot, ItemStack stack) {
		mannequin.setItemSlot(slot, stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
	}

	private static void writeData(Mannequin mannequin, UUID owner, boolean combat, boolean face, int totems) {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(TAG_MARKER, true);
		tag.putString(TAG_OWNER, owner.toString());
		tag.putBoolean(TAG_COMBAT, combat);
		tag.putBoolean(TAG_FACE, face);
		tag.putInt(TAG_TOTEMS, totems);
		mannequin.setComponent(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	static CompoundTag data(Mannequin mannequin) {
		CustomData custom = mannequin.get(DataComponents.CUSTOM_DATA);
		return custom == null ? new CompoundTag() : custom.copyTag();
	}

	public static boolean isOurs(Mannequin mannequin) {
		return data(mannequin).getBooleanOr(TAG_MARKER, false);
	}

	public static boolean isOwnedBy(Mannequin mannequin, UUID owner) {
		return isOurs(mannequin) && owner != null && owner.toString().equals(data(mannequin).getStringOr(TAG_OWNER, ""));
	}

	private static void tickCombat(Mannequin mannequin) {
		CompoundTag tag = data(mannequin);
		boolean combat = tag.getBooleanOr(TAG_COMBAT, false);
		boolean face = tag.getBooleanOr(TAG_FACE, false);
		if (!combat) {
			if (face) {
				faceNearestPlayer(mannequin);
			}
			if (mannequin.isUsingItem()) {
				mannequin.stopUsingItem();
			}
			return;
		}
		LivingEntity attacker = currentAttacker(mannequin);
		if (attacker != null) {
			mannequin.lookAt(EntityAnchorArgument.Anchor.EYES, attacker.getEyePosition());
			InteractionHand shieldHand = shieldHand(mannequin);
			if (shieldHand != null && !mannequin.isUsingItem()) {
				mannequin.startUsingItem(shieldHand);
			}
		} else {
			if (face) {
				faceNearestPlayer(mannequin);
			}
			if (mannequin.isUsingItem()) {
				mannequin.stopUsingItem();
			}
		}
		int stock = tag.getIntOr(TAG_TOTEMS, 0);
		ItemStack off = mannequin.getItemBySlot(EquipmentSlot.OFFHAND);
		if ((off.isEmpty() || !off.has(DataComponents.DEATH_PROTECTION)) && stock > 0) {
			mannequin.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
			tag.putInt(TAG_TOTEMS, stock - 1);
			mannequin.setComponent(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		}
	}

	private static LivingEntity currentAttacker(Mannequin mannequin) {
		LivingEntity last = mannequin.getLastHurtByMob();
		if (last != null && last.isAlive() && mannequin.tickCount - mannequin.getLastHurtByMobTimestamp() < 80) {
			return last;
		}
		AABB box = mannequin.getBoundingBox().inflate(COMBAT_RANGE);
		List<LivingEntity> nearby = mannequin.level().getEntities(
			net.minecraft.world.level.entity.EntityTypeTest.forClass(LivingEntity.class),
			box,
			e -> e != mannequin && e.isAlive() && e instanceof net.minecraft.world.entity.player.Player
		);
		LivingEntity closest = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : nearby) {
			double d = e.distanceToSqr(mannequin);
			if (d < best) {
				best = d;
				closest = e;
			}
		}
		return closest;
	}

	private static void faceNearestPlayer(Mannequin mannequin) {
		AABB box = mannequin.getBoundingBox().inflate(16.0);
		List<LivingEntity> nearby = mannequin.level().getEntities(
			net.minecraft.world.level.entity.EntityTypeTest.forClass(LivingEntity.class),
			box,
			e -> e instanceof net.minecraft.world.entity.player.Player && e.isAlive()
		);
		LivingEntity closest = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : nearby) {
			double d = e.distanceToSqr(mannequin);
			if (d < best) {
				best = d;
				closest = e;
			}
		}
		if (closest != null) {
			mannequin.lookAt(EntityAnchorArgument.Anchor.EYES, closest.getEyePosition());
		}
	}

	static InteractionHand shieldHand(Mannequin mannequin) {
		if (mannequin.getOffhandItem().is(Items.SHIELD)) {
			return InteractionHand.OFF_HAND;
		}
		if (mannequin.getMainHandItem().is(Items.SHIELD)) {
			return InteractionHand.MAIN_HAND;
		}
		return null;
	}

	static boolean checkAllowed(ServerPlayer player) {
		if (MannequinMaker.isAllowed(player)) {
			return true;
		}
		player.sendSystemMessage(Component.literal(
			"Mannequin Maker needs operator permission or cheats enabled (singleplayer, LAN, or a server with the mod).")
			.withStyle(ChatFormatting.RED));
		return false;
	}

	private static Loadout commandLoadout(ServerPlayer player, boolean netherite) {
		Loadout loadout = new Loadout();
		if (netherite) {
			loadout.fillNetherite(player.level().registryAccess());
		}
		return loadout;
	}

	private static Loadout loadoutFrom(Packets.SummonRequest req) {
		return loadoutFrom(req.head(), req.chest(), req.legs(), req.feet(), req.mainhand(), req.offhand(), req.totemStock());
	}

	private static Loadout loadoutFrom(ItemStack head, ItemStack chest, ItemStack legs, ItemStack feet, ItemStack main, ItemStack off, int totems) {
		Loadout loadout = new Loadout();
		loadout.head = head.copy();
		loadout.chest = chest.copy();
		loadout.legs = legs.copy();
		loadout.feet = feet.copy();
		loadout.mainhand = main.copy();
		loadout.offhand = off.copy();
		loadout.totemStock = Math.max(0, Math.min(64, totems));
		return loadout;
	}

	private static void remember(UUID owner, UUID id) {
		LAST_FORMATION.computeIfAbsent(owner, k -> new ArrayList<>()).add(id);
	}

	private static final class FormationJob {
		UUID owner;
		net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
		List<Vec3> spots;
		List<ResolvableProfile> pool;
		boolean randomSkins;
		String display;
		boolean combat, nameVisible, invulnerable, facePlayer;
		Loadout loadout;
		String kind;
		List<UUID> ids;
		int index;
		int spawned;

		boolean tick(MinecraftServer server) {
			ServerLevel level = server.getLevel(dimension);
			if (level == null) {
				return true;
			}
			int budget = BATCH;
			while (budget-- > 0 && index < spots.size()) {
				Vec3 pos = spots.get(index);
				ResolvableProfile profile = pool.get(randomSkins ? index % pool.size() : 0);
				String name = display;
				if (randomSkins) {
					name = profile.name().orElse(display);
				}
				float yaw = yawTowardPrevious(index, pos);
				Mannequin mannequin = spawnOne(level, owner, pos, yaw, profile, name, combat, nameVisible, invulnerable, facePlayer, loadout);
				index++;
				if (mannequin != null) {
					ids.add(mannequin.getUUID());
					spawned++;
				}
			}
			if (index >= spots.size()) {
				ServerPlayer player = server.getPlayerList().getPlayer(owner);
				if (player != null) {
					player.sendSystemMessage(Component.literal("Finished spawning " + spawned + " mannequins in a " + kind + ".")
						.withStyle(ChatFormatting.GREEN));
				}
				return true;
			}
			return false;
		}

		private float yawTowardPrevious(int i, Vec3 pos) {
			if (i == 0 && spots.size() > 1) {
				Vec3 next = spots.get(1);
				return yawFrom(next.x - pos.x, next.z - pos.z) + 180.0F;
			}
			if (i > 0) {
				Vec3 prev = spots.get(i - 1);
				return yawFrom(pos.x - prev.x, pos.z - prev.z) + 180.0F;
			}
			return 0.0F;
		}

		private static float yawFrom(double dx, double dz) {
			return (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
		}
	}
}
