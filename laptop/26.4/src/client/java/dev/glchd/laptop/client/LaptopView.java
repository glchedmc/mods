package dev.glchd.laptop.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.MossyCarpetBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Where the laptop is and how it is being used. All client-side: the laptop is a picture drawn on top of a block,
 * the seat is a camera and pose effect. Nothing is placed, no packets are sent, your real position never changes.
 *
 * Counter = any block you look at (within 4.5 blocks) whose top is a solid surface 0.25 to 1.75 blocks above your feet,
 * with free space above it: full blocks, bottom/double slabs, upside-down stairs, the top of a stair, barrels, crafting
 * tables, and so on. The laptop sits in the middle of that top face, squared to the block and facing you.
 *
 * Cushion = carpet (moss carpet too), any stairs, a bottom slab, or a bed under your feet, or riding something.
 */
public final class LaptopView {
	public static final double REACH = 4.5, USE_RANGE = 3.6;

	/** Lid 0 closed .. 1 open (eased by the renderer every frame). */
	public static float lid;
	public static boolean using;
	public static boolean seated;
	public static boolean riding;
	/** Camera glide 0 (your normal view) .. 1 (looking at the laptop). */
	public static float glide;
	private static long lastFrame;
	private static boolean packing;
	public static long openedAt;

	private LaptopView() {
	}

	// ============================================================================================ spot per world
	public static String worldKey() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
			return "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		}
		ServerData s = mc.getCurrentServer();
		return s != null ? "mp:" + s.ip.toLowerCase(java.util.Locale.ROOT) : "unknown";
	}

	public static LaptopData.@Nullable Spot spot() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return null;
		}
		LaptopData.Spot s = LaptopData.get().spots.get(worldKey());
		if (s == null || !s.dim.equals(mc.level.dimension().identifier().toString())) {
			return null;
		}
		return s;
	}

	public static Vec3 spotCenter(LaptopData.Spot s) {
		return new Vec3(s.x + 0.5, s.y + s.top, s.z + 0.5);
	}

	/** Top surface height of a counter block (0..1), or -1 if it is not a counter. */
	public static float counterTop(Level level, BlockPos pos) {
		BlockState st = level.getBlockState(pos);
		if (st.isAir()) {
			return -1;
		}
		VoxelShape shape = st.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return -1;
		}
		double top = shape.max(net.minecraft.core.Direction.Axis.Y);
		if (top < 0.4 || top > 1.0) {
			return -1;
		}
		// the middle of the top face must be solid (rules out fences, walls, panes and other thin tops)
		double x0 = shape.min(net.minecraft.core.Direction.Axis.X), x1 = shape.max(net.minecraft.core.Direction.Axis.X);
		double z0 = shape.min(net.minecraft.core.Direction.Axis.Z), z1 = shape.max(net.minecraft.core.Direction.Axis.Z);
		if (x1 - x0 < 0.75 || z1 - z0 < 0.75) {
			return -1;
		}
		BlockPos up = pos.above();
		BlockState above = level.getBlockState(up);
		if (top >= 0.999 && !above.getCollisionShape(level, up).isEmpty()) {
			return -1;
		}
		return (float) top;
	}

	private static boolean cushion(BlockState st) {
		var b = st.getBlock();
		if (b instanceof CarpetBlock || b instanceof MossyCarpetBlock || b instanceof StairBlock || b instanceof BedBlock) {
			return true;
		}
		return b instanceof SlabBlock && st.hasProperty(BlockStateProperties.SLAB_TYPE) && st.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM;
	}

	/** True if you stand on something sittable (or ride something). */
	public static boolean onCushion() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return false;
		}
		if (mc.player.isPassenger()) {
			return true;
		}
		BlockPos feet = mc.player.blockPosition();
		return cushion(mc.level.getBlockState(feet)) || (mc.player.onGround() && cushion(mc.level.getBlockState(mc.player.getOnPos())));
	}

	private static void say(String s) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendOverlayMessage(Component.literal(s));
		}
	}

	/** The keybind. sneaking = pack up. */
	public static void key(boolean sneaking) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || !LaptopData.get().enabled) {
			return;
		}
		LaptopData.Spot s = spot();
		Vec3 eye = mc.player.getEyePosition();
		if (sneaking) {
			if (s != null) {
				packing = true;
				say("Laptop packed up");
				Ver.pageTurn(0.7f);
			} else {
				say("No laptop set down here");
			}
			return;
		}
		BlockHitResult target = mc.hitResult instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK ? bh : null;
		boolean near = s != null && spotCenter(s).distanceTo(eye) <= USE_RANGE;
		if (near) {
			open();
			return;
		}
		if (target != null && target.getLocation().distanceTo(eye) <= REACH) {
			BlockPos pos = target.getBlockPos();
			float top = counterTop(mc.level, pos);
			double rel = pos.getY() + top - mc.player.getY();
			if (top > 0 && rel >= 0.25 && rel <= 1.75) {
				LaptopData.Spot ns = new LaptopData.Spot();
				ns.dim = mc.level.dimension().identifier().toString();
				ns.x = pos.getX();
				ns.y = pos.getY();
				ns.z = pos.getZ();
				ns.top = top;
				ns.yaw = Math.round(mc.player.getYRot() / 90f) * 90f;
				LaptopData.get().spots.put(worldKey(), ns);
				LaptopData.touch();
				lid = 0f;
				packing = false;
				Ver.ui(net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.BOOK_PUT), 1.2f);
				open();
				return;
			}
			say(top <= 0 ? "That is not a counter: look at the top of a solid block or slab" : rel < 0.25 ? "Too low for a counter: sit on a cushion and use a block at seat height + 1" : "Too high to reach comfortably");
			return;
		}
		say(s != null ? "Walk back to your laptop, or look at a counter to move it" : "Look at a counter (a block or slab at waist height) to set your laptop down");
	}

	public static void open() {
		Minecraft mc = Minecraft.getInstance();
		if (spot() == null || mc.player == null) {
			return;
		}
		riding = mc.player.isPassenger();
		seated = LaptopData.get().sit && onCushion();
		using = true;
		openedAt = System.currentTimeMillis();
		mc.gui.setScreen(new LaptopScreen());
	}

	/** Called when the laptop UI closes. */
	public static void closed() {
		using = false;
	}

	public static boolean packing() {
		return packing;
	}

	/** Every client tick: stand up if you got moved away, finish packing. */
	public static void tick(Minecraft mc) {
		LaptopData.Spot s = spot();
		if (packing && lid <= 0.01f) {
			packing = false;
			LaptopData.get().spots.remove(worldKey());
			LaptopData.touch();
		}
		if (!using && glide <= 0.001f) {
			seated = false;
		}
		if (using && (s == null || mc.player == null || spotCenter(s).distanceTo(mc.player.getEyePosition()) > USE_RANGE + 1.5)) {
			if (mc.gui.screen() instanceof LaptopScreen) {
				mc.gui.setScreen(null);
			}
			using = false;
		}
	}

	/** Target lid opening for this frame. */
	public static float lidTarget() {
		Minecraft mc = Minecraft.getInstance();
		LaptopData.Spot s = spot();
		if (s == null || packing || mc.player == null) {
			return 0f;
		}
		if (using) {
			return 1f;
		}
		// open while you are near it, closes (sleeps) when you walk away
		return spotCenter(s).distanceTo(mc.player.getEyePosition()) < 6.0 ? 1f : 0f;
	}

	/** Called once per rendered frame (renderer) to advance the lid and camera animations. */
	public static void frame() {
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		float lt = lidTarget();
		lid = approach(lid, lt, dt / 0.7f);
		boolean wantGlide = using && LaptopData.get().glide && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		glide = approach(glide, wantGlide ? 1f : 0f, dt / (wantGlide ? 0.6f : 0.4f));
	}

	private static float approach(float v, float t, float step) {
		return v < t ? Math.min(t, v + step) : Math.max(t, v - step);
	}

	public static float ease(float t) {
		t = Math.clamp(t, 0f, 1f);
		return t * t * (3f - 2f * t);
	}

	public static boolean cameraWanted() {
		return glide > 0.001f && !Cam.active && spot() != null;
	}

	/** Seat drop of the eye (blocks). */
	public static float seatDrop() {
		Minecraft mc = Minecraft.getInstance();
		LaptopData.Spot s = spot();
		if (!seated || riding || s == null || mc.player == null) {
			return 0f;
		}
		// sit as low as a chair would, but keep your eyes above the counter top
		double min = s.y + s.top + 0.42;
		return (float) Math.max(0.0, Math.min(0.72, mc.player.getEyeY() - min));
	}

	/** Camera for this frame: from your normal eye view toward the laptop screen. Returns x, y, z, yaw, pitch. */
	public static float @Nullable [] camera(double x, double y, double z, float yaw, float pitch) {
		LaptopData.Spot s = spot();
		if (s == null) {
			return null;
		}
		float k = ease(glide);
		double ty = y - seatDrop();
		Vec3 scr = LaptopRenderer.screenCenter(s, 1f);
		double dx = scr.x - x, dz = scr.z - z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		// lean in a little toward the screen
		double lean = Math.max(0, Math.min(0.35, horiz - 0.75));
		double cx = x + (horiz > 1e-4 ? dx / horiz * lean : 0), cz = z + (horiz > 1e-4 ? dz / horiz * lean : 0);
		double ddx = scr.x - cx, ddz = scr.z - cz, ddy = scr.y - ty;
		float tYaw = (float) (Mth.atan2(ddz, ddx) * (180.0 / Math.PI)) - 90f;
		float tPitch = (float) (-(Mth.atan2(ddy, Math.sqrt(ddx * ddx + ddz * ddz)) * (180.0 / Math.PI)));
		float ny = yaw + Mth.wrapDegrees(tYaw - yaw) * k;
		float np = pitch + (tPitch - pitch) * k;
		return new float[] {(float) (x + (cx - x) * k), (float) (y + (ty - y) * k), (float) (z + (cz - z) * k), ny, np};
	}

	/** Your own model: typing at the laptop, seated pose. Only for you, only on your screen. */
	public static void pose(PlayerModel m, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || state.id != mc.player.getId() || Cam.active) {
			return;
		}
		float k = ease(Math.max(glide, using ? 1f : 0f));
		if (k <= 0f) {
			return;
		}
		float t = (System.currentTimeMillis() % 100000L) / 1000f;
		m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -1.05f + Mth.sin(t * 17f) * 0.05f);
		m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -1.05f + Mth.sin(t * 15f + 1.3f) * 0.05f);
		m.rightArm.yRot = Mth.lerp(k, m.rightArm.yRot, -0.32f);
		m.leftArm.yRot = Mth.lerp(k, m.leftArm.yRot, 0.32f);
		m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, 0f);
		m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, 0f);
		m.head.xRot = Mth.lerp(k, m.head.xRot, 0.35f);
		float drop = seatDrop();
		if (drop > 0f && !state.isPassenger) {
			float legs = Math.min(1f, drop / 0.6f);
			m.rightLeg.xRot = Mth.lerp(k * legs, m.rightLeg.xRot, -1.41f);
			m.rightLeg.yRot = 0.16f * k * legs;
			m.leftLeg.xRot = Mth.lerp(k * legs, m.leftLeg.xRot, -1.41f);
			m.leftLeg.yRot = -0.16f * k * legs;
			m.root().y += drop * 16f * k;
		}
	}
}
