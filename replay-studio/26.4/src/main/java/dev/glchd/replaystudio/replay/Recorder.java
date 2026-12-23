package dev.glchd.replaystudio.replay;

import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.core.ReplayIO;
import dev.glchd.replaystudio.core.Snap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Records what this client sees, 20 times a second: the camera, time of day, weather, and the state of every entity within
 * the record radius (position, rotations, walk animation, pose, swing, held items and armour), written as changes only.
 * No packets are sent and nothing is read from the server that the client doesn't already have, so it works anywhere.
 * Terrain is NOT recorded (see README).
 */
public final class Recorder {
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
		EquipmentSlot.FEET};
	private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Replay Studio replay writer");
		t.setDaemon(true);
		return t;
	});
	private static ReplayIO.@Nullable Writer writer;
	private static ReplayIO.@Nullable Sink sink;
	private static @Nullable Path file;
	private static @Nullable ClientLevel level;
	private static double ox, oy, oz;
	private static long startedAt;
	private static long pausedAt;
	private static long pausedTotal;
	private static boolean paused;
	private static int markerCount;
	private static int joinDelay = -1;

	private Recorder() {
	}

	public static boolean recording() {
		return writer != null;
	}

	public static boolean paused() {
		return recording() && paused;
	}

	public static int markerCount() {
		return recording() ? markerCount : 0;
	}

	public static void togglePause() {
		if (!recording()) {
			Hud.toast("Not recording a replay", Hud.WARN);
			return;
		}
		if (paused) {
			pausedTotal += System.currentTimeMillis() - pausedAt;
			paused = false;
			Hud.toast("Replay recording resumed", Hud.GOOD);
		} else {
			pausedAt = System.currentTimeMillis();
			paused = true;
			Hud.toast("Replay recording paused", Hud.WARN);
		}
	}

	public static double seconds() {
		if (!recording()) return 0;
		long now = paused ? pausedAt : System.currentTimeMillis();
		return Math.max(0, (now - startedAt - pausedTotal) / 1000.0);
	}

	public static @Nullable Path latestReplay() {
		try (var s = Files.list(Studio.replays())) {
			return s.filter(p -> p.getFileName().toString().endsWith(".rsr"))
				.max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified()))
				.orElse(null);
		} catch (Exception e) {
			return null;
		}
	}

	public static void onJoin() {
		joinDelay = 40;
	}

	public static void toggle() {
		if (recording()) {
			stop("stopped");
		} else {
			start();
		}
	}

	private static String worldName(Minecraft mc) {
		ServerData sd = mc.getCurrentServer();
		if (sd != null) {
			return sd.ip;
		}
		if (mc.getSingleplayerServer() != null) {
			return mc.getSingleplayerServer().getWorldData().getLevelName();
		}
		return "world";
	}

	public static void start() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || Playback.active()) {
			return;
		}
		try {
			level = mc.level;
			Vec3 p = mc.player.position();
			ox = Math.floor(p.x);
			oy = Math.floor(p.y);
			oz = Math.floor(p.z);
			String world = worldName(mc);
			String dim = mc.level.dimension().identifier().toString();
			Map<String, String> meta = new LinkedHashMap<>();
			meta.put("world", world);
			meta.put("dimension", dim);
			meta.put("recorder", mc.player.getGameProfile().name());
			meta.put("minecraft", SharedConstants.getCurrentVersion().name());
			meta.put("started", Long.toString(System.currentTimeMillis()));
			meta.put("mod", "Replay and Clip Studio 1.2.0");
			Path f = Studio.unique(Studio.replays(), "Replay_" + Studio.stamp() + "_" + Studio.safe(world), ".rsr");
			sink = new ReplayIO.Sink(Files.newOutputStream(f));
			writer = new ReplayIO.Writer(meta, ox, oy, oz);
			file = f;
			startedAt = System.currentTimeMillis();
			pausedAt = 0;
			pausedTotal = 0;
			paused = false;
			markerCount = 0;
			Capture.still(img -> Capture.writeThumb(img, f));
			Hud.toast("Replay recording started", Hud.BAD);
		} catch (IOException e) {
			writer = null;
			sink = null;
			Hud.toast("Could not start replay: " + e.getMessage(), Hud.BAD);
		}
	}

	public static void stop(String why) {
		ReplayIO.Writer w = writer;
		ReplayIO.Sink s = sink;
		Path f = file;
		if (w == null || s == null) {
			return;
		}
		writer = null;
		sink = null;
		paused = false;
		w.end();
		byte[] last = w.drain();
		IO.execute(() -> {
			try {
				s.write(last);
				s.close();
			} catch (IOException e) {
				ReplayStudio.LOG.warn("Replay Studio: closing replay failed", e);
			}
		});
		Hud.toast("Replay saved (" + why + "): " + (f == null ? "" : f.getFileName()), Hud.GOOD);
	}

	public static void marker() {
		marker(null);
	}

	public static void marker(@Nullable String customLabel) {
		ReplayIO.Writer w = writer;
		if (w != null) {
			String lbl = (customLabel == null || customLabel.isBlank())
				? "Marker " + Studio.fmtTime(seconds()).replaceAll("\\.\\d+$", "")
				: customLabel.trim();
			w.marker(lbl);
			markerCount++;
			Hud.toast("Marker added: " + lbl, Hud.INFO);
		} else {
			Hud.toast("Not recording a replay", Hud.WARN);
		}
	}

	public static void tick(Minecraft mc) {
		if (joinDelay > 0 && --joinDelay == 0) {
			joinDelay = -1;
			if (Config.get().autoRecord && !recording() && mc.level != null) {
				start();
			}
		}
		ReplayIO.Writer w = writer;
		if (w == null || paused) {
			return;
		}
		if (mc.level == null || mc.player == null) {
			stop("left the world");
			return;
		}
		if (mc.level != level) {
			// new dimension or world: positions would not line up, so start a new file
			stop("changed dimension");
			if (Config.get().autoRecord) {
				start();
			}
			return;
		}
		if (Playback.active()) {
			return;
		}
		Camera cam = mc.gameRenderer.mainCamera();
		Vec3 cp = cam.position();
		w.tick((float) (cp.x - ox), (float) (cp.y - oy), (float) (cp.z - oz), cam.yRot(), cam.xRot(), cam.getFov(), mc.level.getOverworldClockTime(),
			mc.level.getRainLevel(1f), mc.level.getThunderLevel(1f));
		float[] cur = dev.glchd.replaystudio.Ver.cursor(mc);
		w.cursor(cur[0], cur[1], cur[2] > 0.5f);
		double r = Config.get().recordRadius;
		double r2 = r * r;
		Set<Integer> seen = new HashSet<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (Playback.isGhost(e) || e.distanceToSqr(mc.player) > r2) {
				continue;
			}
			int id = e.getId();
			seen.add(id);
			if (!w.known(id)) {
				UUID u = e.getUUID();
				String name = e instanceof Player pl ? pl.getGameProfile().name() : (e.hasCustomName() && e.getCustomName() != null ? e.getCustomName().getString() : "");
				w.spawn(id, EntityType.getKey(e.getType()).toString(), u.getMostSignificantBits(), u.getLeastSignificantBits(), name);
			}
			w.state(id, snap(e));
		}
		List<Integer> gone = new ArrayList<>();
		for (Integer id : w.ids()) {
			if (!seen.contains(id)) {
				gone.add(id);
			}
		}
		for (Integer id : gone) {
			w.remove(id);
		}
		byte[] chunk = w.drain();
		ReplayIO.Sink s = sink;
		boolean flush = w.tick() % 40 == 0;
		IO.execute(() -> {
			try {
				s.write(chunk);
				if (flush) {
					s.flush();
				}
			} catch (IOException e) {
				ReplayStudio.LOG.warn("Replay Studio: writing replay failed", e);
			}
		});
	}

	private static String item(ItemStack s) {
		return s == null || s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
	}

	private static Snap snap(Entity e) {
		Snap s = new Snap();
		s.x = (float) (e.getX() - ox);
		s.y = (float) (e.getY() - oy);
		s.z = (float) (e.getZ() - oz);
		s.yRot = e.getYRot();
		s.xRot = e.getXRot();
		s.headRot = e.getYHeadRot();
		s.bodyRot = e.getYRot();
		s.pose = (byte) e.getPose().ordinal();
		int f = 0;
		if (e.onGround()) f |= Snap.F_GROUND;
		if (e.isShiftKeyDown()) f |= Snap.F_SNEAK;
		if (e.isSprinting()) f |= Snap.F_SPRINT;
		if (e.isInvisible()) f |= Snap.F_INVIS;
		if (e instanceof LivingEntity le) {
			s.bodyRot = le.yBodyRot;
			s.walkPos = le.walkAnimation.position();
			s.walkSpeed = le.walkAnimation.speed();
			s.attack = le.getSwingAnimation(1f);
			if (le.isFallFlying()) f |= Snap.F_FLYING;
			for (int i = 0; i < SLOTS.length; i++) {
				s.items[i] = item(le.getItemBySlot(SLOTS[i]));
			}
		} else if (e instanceof ItemEntity ie) {
			s.items[0] = item(ie.getItem());
		}
		s.flags = (byte) f;
		return s;
	}
}
