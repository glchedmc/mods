package dev.glchd.replaystudio.replay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.ReplayStudio;
import dev.glchd.replaystudio.capture.Capture;
import dev.glchd.replaystudio.core.Channel;
import dev.glchd.replaystudio.core.Project;
import dev.glchd.replaystudio.core.ProjectHistory;
import dev.glchd.replaystudio.core.ReplayData;
import dev.glchd.replaystudio.core.ReplayIO;
import dev.glchd.replaystudio.core.Snap;
import dev.glchd.replaystudio.screen.EditorScreen;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A replay open in the editor. Playback happens inside the world you are currently in: recorded entities are re-created as
 * client-only "ghost" entities (negative ids, silent, never sent anywhere) and moved every frame; the live world's own
 * entities are hidden; the camera, time of day and weather are overridden locally. Terrain is whatever is loaded now.
 */
public final class Playback {
	public enum Cam {
		FREE("Free"), FOLLOW("Follow"), PATH("Path"), POV("POV");

		public final String label;

		Cam(String l) {
			label = l;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
		EquipmentSlot.FEET};
	private static @Nullable Session S;
	private static int nextGhostId = -1_000_000;

	public static final class Session {
		public final ReplayData data;
		public Project proj;
		public final Path file;
		public final ProjectHistory history = new ProjectHistory();
		public boolean viewerMode;
		public double playbackSpeed = 1.0;
		public double t;
		public boolean playing;
		public Cam mode = Cam.FREE;
		public int povId = Integer.MIN_VALUE;
		public int followTarget = Integer.MIN_VALUE;
		public double followDist = 5.5;
		public double followYaw = 0.0;
		public double followPitch = 18.0;
		public int selected = Integer.MIN_VALUE;
		public final double[] free = new double[6];
		public final double[] pose = new double[6];
		public double inFwd, inStrafe, inUp;
		public boolean inFast;
		final Map<Integer, Entity> ghosts = new HashMap<>(); // recorded id -> ghost
		final Map<Integer, Integer> ghostToRec = new HashMap<>();
		final Map<Integer, UUID> ghostOrig = new HashMap<>();
		final Map<Integer, String[]> ghostItems = new HashMap<>();
		final ClientLevel level;
		long lastNanos = System.nanoTime();
		final boolean hideGui0;
		final CameraType camType0;
		@Nullable CloudStatus clouds0;
		final float rain0, thunder0;

		Session(ReplayData data, Project proj, Path file, ClientLevel level) {
			this.data = data;
			this.proj = proj;
			this.file = file;
			this.level = level;
			Minecraft mc = Minecraft.getInstance();
			hideGui0 = mc.gui.hud.isHidden();
			camType0 = mc.options.getCameraType();
			rain0 = level.getRainLevel(1f);
			thunder0 = level.getThunderLevel(1f);
		}
	}

	private Playback() {
	}

	public static boolean active() {
		return S != null;
	}

	public static @Nullable Session session() {
		return S;
	}

	public static boolean isGhost(Entity e) {
		Session s = S;
		return s != null && s.ghostToRec.containsKey(e.getId());
	}

	public static int recIdOf(Entity e) {
		Session s = S;
		Integer i = s == null ? null : s.ghostToRec.get(e.getId());
		return i == null ? Integer.MIN_VALUE : i;
	}

	public static @Nullable Entity ghost(int recId) {
		Session s = S;
		return s == null ? null : s.ghosts.get(recId);
	}

	public static @Nullable UUID originalUuid(Entity e) {
		Session s = S;
		return s == null ? null : s.ghostOrig.get(e.getId());
	}

	private static void hud(boolean hidden) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.hud.isHidden() != hidden) {
			mc.gui.hud.toggle();
		}
	}

	static Path projectFile(Path replay) {
		return replay.resolveSibling(replay.getFileName() + ".json");
	}

	// ============================================================================================ open / close
	public static void open(Path file, @Nullable Screen parent) {
		open(file, parent, false);
	}

	public static void openLatest(@Nullable Screen parent, boolean viewerMode) {
		Path latest = Recorder.latestReplay();
		if (latest == null) {
			Hud.toast("No saved replays yet - start one with /replay start or '", Hud.WARN);
			Minecraft.getInstance().gui.setScreen(new dev.glchd.replaystudio.screen.GalleryScreen(parent, 1));
			return;
		}
		open(latest, parent, viewerMode);
	}

	public static void open(Path file, @Nullable Screen parent, boolean viewerMode) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			Hud.toast("Join the world where you recorded, then open the replay", Hud.WARN);
			return;
		}
		Hud.toast("Loading " + file.getFileName() + "...", Hud.INFO);
		Thread th = new Thread(() -> {
			try {
				ReplayData d;
				try (InputStream in = Files.newInputStream(file)) {
					d = ReplayIO.read(in);
				}
				Project p = null;
				Path pf = projectFile(file);
				if (Files.exists(pf)) {
					try {
						p = GSON.fromJson(Files.readString(pf), Project.class);
					} catch (Exception e) {
						ReplayStudio.LOG.warn("Replay Studio: project file unreadable, starting fresh", e);
					}
				}
				Project proj = p == null ? new Project() : p;
				proj.normalize(d.ticks);
				mc.execute(() -> begin(d, proj, file, parent, viewerMode));
			} catch (Exception e) {
				ReplayStudio.LOG.warn("Replay Studio: could not open replay", e);
				Hud.toast("Could not open replay: " + e.getMessage(), Hud.BAD);
			}
		}, "Replay Studio loader");
		th.setDaemon(true);
		th.start();
	}

	private static void begin(ReplayData d, Project proj, Path file, @Nullable Screen parent, boolean viewerMode) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		close();
		if (d.ticks == 0) {
			Hud.toast("That replay is empty", Hud.WARN);
			return;
		}
		if (Recorder.recording()) {
			Recorder.stop("opened the editor");
		}
		Capture.stopVideo();
		Session s = new Session(d, proj, file, mc.level);
		S = s;
		s.viewerMode = viewerMode;
		s.t = proj.in;
		s.playing = viewerMode;
		for (ReplayData.Ent e : d.ents.values()) {
			if ("minecraft:player".equals(e.type)) {
				s.followTarget = e.id;
				if (e.name != null && e.name.equals(d.meta.get("recorder"))) break;
			}
		}
		double[] c = d.camera(s.t);
		System.arraycopy(c, 0, s.free, 0, 6);
		System.arraycopy(c, 0, s.pose, 0, 6);
		hud(true);
		mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		String dim = d.meta.getOrDefault("dimension", "");
		String here = mc.level.dimension().identifier().toString();
		double dist = mc.player.position().distanceTo(new Vec3(d.ox, d.oy, d.oz));
		if (!dim.isEmpty() && !dim.equals(here)) {
			Hud.toast("Recorded in " + dim + " - you're in " + here + ", terrain won't match", Hud.WARN);
		} else if (dist > mc.options.getEffectiveRenderDistance() * 16) {
			Hud.toast("You're " + (int) dist + " blocks from where this was recorded - terrain there isn't loaded", Hud.WARN);
		}
		mc.gui.setScreen(new EditorScreen(parent));
	}

	public static void saveProject() {
		Session s = S;
		if (s == null) {
			return;
		}
		try {
			Files.writeString(projectFile(s.file), GSON.toJson(s.proj));
		} catch (Exception e) {
			ReplayStudio.LOG.warn("Replay Studio: could not save project", e);
		}
	}

	public static void close() {
		Session s = S;
		if (s == null) {
			return;
		}
		RenderJob.cancel();
		saveProject();
		S = null;
		Minecraft mc = Minecraft.getInstance();
		for (Entity g : s.ghosts.values()) {
			try {
				s.level.removeEntity(g.getId(), Entity.RemovalReason.DISCARDED);
			} catch (Throwable ignored) {
			}
		}
		hud(s.hideGui0);
		mc.options.setCameraType(s.camType0);
		if (s.clouds0 != null) {
			mc.options.cloudStatus().set(s.clouds0);
		}
		if (mc.level == s.level) {
			s.level.setRainLevel(s.rain0);
			s.level.setThunderLevel(s.thunder0);
		}
	}

	// ============================================================================================ per frame
	/** GameRenderer.extract HEAD: advance time, fly the free cam, move the ghosts, pick the camera pose. */
	public static void frame() {
		Session s = S;
		if (s == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != s.level) {
			close();
			return;
		}
		long now = System.nanoTime();
		double dt = Math.min(0.25, (now - s.lastNanos) / 1e9);
		s.lastNanos = now;
		Project p = s.proj;
		if (RenderJob.active()) {
			s.t = RenderJob.time();
		} else if (s.playing) {
			s.t = p.advance(s.t, dt * s.playbackSpeed);
			if (p.shorts != null && p.shorts.enabled) {
				s.t = p.shorts.skipCuts(s.t);
			}
			if (s.t >= p.out) {
				if (p.loop) {
					s.t = p.in;
				} else {
					s.t = p.out;
					s.playing = false;
				}
			}
		}
		s.t = Math.max(0, Math.min(s.data.ticks - 1, s.t));
		fly(s, dt);
		ghosts(s);
		world(s, mc);
		camera(s);
	}

	private static void fly(Session s, double dt) {
		if (s.inFwd == 0 && s.inStrafe == 0 && s.inUp == 0) {
			return;
		}
		if (s.mode != Cam.FREE) {
			System.arraycopy(s.pose, 0, s.free, 0, 6);
			s.mode = Cam.FREE;
		}
		double sp = Config.get().flySpeed * (s.inFast ? 4 : 1) * dt;
		double yaw = Math.toRadians(s.free[3]), pitch = Math.toRadians(s.free[4]);
		double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		s.free[0] += (fx * s.inFwd + rx * s.inStrafe) * sp;
		s.free[1] += (fy * s.inFwd + s.inUp) * sp;
		s.free[2] += (fz * s.inFwd + rz * s.inStrafe) * sp;
	}

	private static void camera(Session s) {
		Project p = s.proj;
		Cam m = s.mode;
		if (RenderJob.active() && m == Cam.FREE && !p.camera.isEmpty()) {
			m = Cam.PATH;
		}
		if (m == Cam.PATH && !p.camera.isEmpty()) {
			System.arraycopy(p.camera.sample(s.t), 0, s.pose, 0, 6);
			return;
		}
		if (m == Cam.FOLLOW) {
			int tid = s.selected != Integer.MIN_VALUE ? s.selected : s.followTarget;
			if (tid == Integer.MIN_VALUE && !s.data.ents.isEmpty()) {
				tid = s.data.ents.keySet().iterator().next();
			}
			double[] w = tid != Integer.MIN_VALUE ? sampleEntity(tid, s.t) : null;
			if (w != null) {
				double dist = Math.max(1.5, Math.min(32.0, s.followDist));
				double yawRad = Math.toRadians(s.followYaw);
				double pitchRad = Math.toRadians(Math.max(-80, Math.min(80, s.followPitch)));
				double cp = Math.cos(pitchRad);
				double tx = w[0], ty = w[1] + 1.35, tz = w[2];
				s.pose[0] = tx + Math.sin(yawRad) * cp * dist;
				s.pose[1] = ty + Math.sin(pitchRad) * dist;
				s.pose[2] = tz - Math.cos(yawRad) * cp * dist;
				s.pose[3] = s.followYaw;
				s.pose[4] = Math.max(-80, Math.min(80, s.followPitch));
				s.pose[5] = s.free[5] > 5 ? s.free[5] : 70.0;
				return;
			}
		}
		if (m == Cam.POV) {
			ReplayData.Ent e = s.data.ents.get(s.povId);
			Entity g = s.ghosts.get(s.povId);
			if (e != null && e.alive(s.t)) {
				double[] w = sampleEntity(s.povId, s.t);
				if (w != null) {
					double eye = g != null ? g.getEyeHeight() : 1.62;
					s.pose[0] = w[0];
					s.pose[1] = w[1] + eye;
					s.pose[2] = w[2];
					s.pose[3] = w[5];
					s.pose[4] = w[4];
					s.pose[5] = s.data.camera(s.t)[5];
					return;
				}
			}
		}
		System.arraycopy(s.free, 0, s.pose, 0, 6);
	}

	private static void world(Session s, Minecraft mc) {
		Project p = s.proj;
		float rain, thunder;
		if (p.chroma) {
			rain = 0;
			thunder = 0;
		} else if (!p.weather.isEmpty()) {
			double[] w = p.weather.sample(s.t);
			rain = (float) Math.max(0, Math.min(1, w[0]));
			thunder = (float) Math.max(0, Math.min(1, w[1]));
		} else if (p.recordedWeather) {
			rain = s.data.rainAt(s.t);
			thunder = s.data.thunderAt(s.t);
		} else {
			rain = s.rain0;
			thunder = s.thunder0;
		}
		s.level.setRainLevel(rain);
		s.level.setThunderLevel(thunder);
		var clouds = mc.options.cloudStatus();
		if (p.chroma && clouds.get() != CloudStatus.OFF) {
			s.clouds0 = clouds.get();
			clouds.set(CloudStatus.OFF);
		} else if (!p.chroma && s.clouds0 != null) {
			clouds.set(s.clouds0);
			s.clouds0 = null;
		}
	}

	/** Clock override for the sky: a time track wins, else the recorded time, else none (Long.MIN_VALUE). */
	public static long timeOverride() {
		Session s = S;
		if (s == null) {
			return Long.MIN_VALUE;
		}
		long rec = s.data.dayAt(s.t);
		if (!s.proj.time.isEmpty()) {
			long v = (long) Math.floorMod((long) s.proj.time.sample(s.t)[0], 24000L);
			return rec - Math.floorMod(rec, 24000L) + v;
		}
		return s.proj.recordedTime ? rec : Long.MIN_VALUE;
	}

	public static double @Nullable [] cameraPose() {
		Session s = S;
		return s == null ? null : s.pose;
	}

	public static boolean hideEntity(Entity e) {
		Session s = S;
		return s != null && !s.ghostToRec.containsKey(e.getId()) && (s.proj.hideLive || e == Minecraft.getInstance().player);
	}

	public static boolean chroma() {
		Session s = S;
		return s != null && s.proj.chroma;
	}

	public static boolean hideTerrain() {
		Session s = S;
		return s != null && s.proj.chroma && s.proj.chromaHideTerrain;
	}

	public static int chromaColor() {
		Session s = S;
		return s == null ? 0xFF00B140 : s.proj.chromaColor();
	}

	// ============================================================================================ ghosts
	private static final double BLEND = 8.0;

	/** How much a track overrides the recording at t: 1 between its first and last key (or after a lone key), fading over 8 ticks outside. */
	public static double weight(Channel c, double t) {
		if (c.isEmpty()) {
			return 0;
		}
		double a = c.keys.get(0).t, b = c.keys.size() == 1 ? Double.MAX_VALUE : c.keys.get(c.keys.size() - 1).t;
		if (t >= a && t <= b) {
			return 1;
		}
		double d = t < a ? a - t : t - b;
		return d < BLEND ? 1 - d / BLEND : 0;
	}

	private static double lerpAngle(double a, double b, double f) {
		double d = b - a;
		d = d - 360 * Math.floor((d + 180) / 360);
		return a + d * f;
	}

	/** Recorded world pose of an entity (no track): x y z yaw pitch head body, or null when it has no state. */
	public static double @Nullable [] recorded(int recId, double t) {
		Session s = S;
		ReplayData.Ent e = s == null ? null : s.data.ents.get(recId);
		Snap sn = e == null ? null : e.at(t);
		if (sn == null) {
			return null;
		}
		return new double[] {sn.x + s.data.ox, sn.y + s.data.oy, sn.z + s.data.oz, sn.yRot, sn.xRot, sn.headRot, sn.bodyRot};
	}

	/** World pose of a recorded entity at t with its animation track blended in: x y z yaw pitch head body. */
	public static double @Nullable [] sampleEntity(int recId, double t) {
		Session s = S;
		if (s == null) {
			return null;
		}
		double[] rec = recorded(recId, t);
		Project.EntityTrack tr = s.proj.tracks.get(Integer.toString(recId));
		double w = tr == null ? 0 : weight(tr.pos, t);
		if (w <= 0) {
			return rec;
		}
		double[] v = tr.pos.sample(t);
		if (rec == null || w >= 1) {
			return v;
		}
		double[] o = new double[7];
		for (int i = 0; i < 7; i++) {
			o[i] = i >= 3 ? lerpAngle(rec[i], v[i], w) : rec[i] + (v[i] - rec[i]) * w;
		}
		return o;
	}

	/** Limb pose for the model: [mask, weight, 18 radians], or null when the entity has no active pose track. */
	public static float @Nullable [] poseFor(Entity ghost) {
		Session s = S;
		if (s == null) {
			return null;
		}
		Integer rec = s.ghostToRec.get(ghost.getId());
		if (rec == null) {
			return null;
		}
		Project.EntityTrack tr = s.proj.tracks.get(Integer.toString(rec));
		double w = tr == null ? 0 : weight(tr.pose, s.t);
		if (w <= 0) {
			return null;
		}
		double[] v = tr.pose.sample(s.t);
		float[] out = new float[20];
		int mask = 0;
		for (int i = 0; i < 6; i++) {
			if (tr.limbs[i]) mask |= 1 << i;
		}
		out[0] = mask;
		out[1] = (float) w;
		for (int i = 0; i < 18; i++) {
			out[i + 2] = (float) Math.toRadians(v[i]);
		}
		return out;
	}

	public static float swingFor(Entity ghost) {
		Session s = S;
		if (s == null) {
			return Float.NaN;
		}
		Integer rec = s.ghostToRec.get(ghost.getId());
		ReplayData.Ent e = rec == null ? null : s.data.ents.get(rec);
		Snap sn = e == null ? null : e.at(s.t);
		return sn == null ? Float.NaN : sn.attack;
	}

	private static @Nullable Entity make(Session s, ReplayData.Ent e) {
		Entity g;
		if (e.isPlayer()) {
			UUID ghostUuid = UUID.nameUUIDFromBytes(("replaystudio:" + e.uuidM + ":" + e.uuidL).getBytes(java.nio.charset.StandardCharsets.UTF_8));
			g = new RemotePlayer(s.level, new GameProfile(ghostUuid, e.name.isEmpty() ? "Player" : e.name));
			s.ghostOrig.put(nextGhostId, new UUID(e.uuidM, e.uuidL));
		} else {
			Identifier id = Identifier.tryParse(e.type);
			Optional<EntityType<?>> type = id == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(id);
			if (type.isEmpty()) {
				return null;
			}
			g = type.get().create(s.level, EntitySpawnReason.LOAD);
			if (g == null) {
				return null;
			}
			g.setUUID(UUID.randomUUID());
		}
		g.setId(nextGhostId--);
		g.setSilent(true);
		g.setNoGravity(true);
		g.noPhysics = true;
		s.level.addEntity(g);
		return g;
	}

	private static void ghosts(Session s) {
		List<Integer> drop = new ArrayList<>();
		for (ReplayData.Ent e : s.data.ents.values()) {
			Entity g = s.ghosts.get(e.id);
			if (!e.alive(s.t)) {
				if (g != null) {
					drop.add(e.id);
				}
				continue;
			}
			if (g == null || g.isRemoved()) {
				try {
					g = make(s, e);
				} catch (Throwable t) {
					g = null;
					ReplayStudio.LOG.debug("Replay Studio: could not create ghost for {}", e.type, t);
				}
				if (g == null) {
					continue;
				}
				s.ghosts.put(e.id, g);
				s.ghostToRec.put(g.getId(), e.id);
			}
			apply(s, e, g);
		}
		for (Integer id : drop) {
			Entity g = s.ghosts.remove(id);
			if (g != null) {
				s.ghostToRec.remove(g.getId());
				s.ghostOrig.remove(g.getId());
				s.ghostItems.remove(g.getId());
				s.level.removeEntity(g.getId(), Entity.RemovalReason.DISCARDED);
			}
		}
	}

	private static ItemStack stack(String id) {
		if (id == null || id.isEmpty()) {
			return ItemStack.EMPTY;
		}
		Identifier i = Identifier.tryParse(id);
		Optional<Item> it = i == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(i);
		return it.map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	private static void apply(Session s, ReplayData.Ent e, Entity g) {
		Snap sn = e.at(s.t);
		double[] w = sampleEntity(e.id, s.t);
		if (sn == null || w == null) {
			return;
		}
		g.setPos(w[0], w[1], w[2]);
		g.xo = g.xOld = w[0];
		g.yo = g.yOld = w[1];
		g.zo = g.zOld = w[2];
		g.setYRot((float) w[3]);
		g.yRotO = (float) w[3];
		g.setXRot((float) w[4]);
		g.xRotO = (float) w[4];
		int pi = sn.pose;
		Pose[] poses = Pose.values();
		if (pi >= 0 && pi < poses.length && g.getPose() != poses[pi]) {
			g.setPose(poses[pi]);
		}
		g.setShiftKeyDown((sn.flags & Snap.F_SNEAK) != 0);
		g.setSprinting((sn.flags & Snap.F_SPRINT) != 0);
		g.setInvisible((sn.flags & Snap.F_INVIS) != 0);
		g.setOnGround((sn.flags & Snap.F_GROUND) != 0);
		String[] had = s.ghostItems.computeIfAbsent(g.getId(), k -> new String[Snap.ITEMS]);
		if (g instanceof LivingEntity le) {
			le.yHeadRot = le.yHeadRotO = (float) w[5];
			le.yBodyRot = le.yBodyRotO = (float) w[6];
			boolean moved = false;
			Project.EntityTrack tr = s.proj.tracks.get(Integer.toString(e.id));
			if (tr != null && weight(tr.pos, s.t) >= 1) {
				// animated position: drive the walk cycle from the track's own speed
				double[] a = tr.pos.sample(s.t - 1), b = tr.pos.sample(s.t);
				double sp = Math.min(1, Math.hypot(b[0] - a[0], b[2] - a[2]) * 4);
				((WalkAnim) le.walkAnimation).replaystudio$set((float) (s.t * 0.6 * sp), (float) sp);
				moved = true;
			}
			if (!moved) {
				((WalkAnim) le.walkAnimation).replaystudio$set(sn.walkPos, sn.walkSpeed);
			}
			for (int i = 0; i < SLOTS.length; i++) {
				String want = sn.items[i];
				if (!want.equals(had[i])) {
					had[i] = want;
					le.setItemSlot(SLOTS[i], stack(want));
				}
			}
		} else if (g instanceof ItemEntity ie) {
			if (!sn.items[0].equals(had[0])) {
				had[0] = sn.items[0];
				ItemStack st = stack(sn.items[0]);
				if (!st.isEmpty()) {
					ie.setItem(st);
				}
			}
		}
	}

	// ============================================================================================ picking
	/** Recorded id of the ghost under the mouse (screen coords in GUI pixels), or Integer.MIN_VALUE. */
	public static int pick(double mx, double my, int sw, int sh) {
		Session s = S;
		if (s == null) {
			return Integer.MIN_VALUE;
		}
		double[] c = s.pose;
		double yaw = Math.toRadians(c[3]), pitch = Math.toRadians(c[4]);
		double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -fz, rz = fx;
		double rl = Math.max(1e-6, Math.hypot(rx, rz));
		rx /= rl;
		rz /= rl;
		// up = right x forward
		double ux = 0 * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - 0 * fx;
		double tan = Math.tan(Math.toRadians(c[5]) / 2);
		double ndcX = (mx / sw) * 2 - 1, ndcY = 1 - (my / sh) * 2;
		double aspect = (double) sw / Math.max(1, sh);
		double dx = fx + rx * ndcX * tan * aspect + ux * ndcY * tan;
		double dy = fy + ndcY * tan * uy;
		double dz = fz + rz * ndcX * tan * aspect + uz * ndcY * tan;
		Vec3 from = new Vec3(c[0], c[1], c[2]);
		Vec3 to = from.add(new Vec3(dx, dy, dz).normalize().scale(256));
		int best = Integer.MIN_VALUE;
		double bestD = Double.MAX_VALUE;
		for (Map.Entry<Integer, Entity> en : s.ghosts.entrySet()) {
			AABB box = en.getValue().getBoundingBox().inflate(0.15);
			Optional<Vec3> hit = box.clip(from, to);
			if (hit.isPresent()) {
				double d = hit.get().distanceToSqr(from);
				if (d < bestD) {
					bestD = d;
					best = en.getKey();
				}
			}
		}
		return best;
	}

	/** Point the camera looks at (for orbits without a selection): 8 blocks ahead. */
	public static double[] lookPoint() {
		Session s = S;
		double[] c = s == null ? new double[6] : s.pose;
		double yaw = Math.toRadians(c[3]), pitch = Math.toRadians(c[4]);
		return new double[] {c[0] - Math.sin(yaw) * Math.cos(pitch) * 8, c[1] - Math.sin(pitch) * 8, c[2] + Math.cos(yaw) * Math.cos(pitch) * 8};
	}

	public static Channel.Key keyAt(Channel c, double t) {
		int i = c.find(t, 0.5);
		return i >= 0 ? c.keys.get(i) : null;
	}
}
