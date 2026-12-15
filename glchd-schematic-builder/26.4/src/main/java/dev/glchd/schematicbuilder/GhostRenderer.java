package dev.glchd.schematicbuilder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Ghost of the placement drawn with the game's real block models and the block atlas, slightly see-through.
 * The quads are baked into one cached mesh per 16x16x16 section (only sections whose content changed are rebuilt,
 * a few per tick) and submitted as translucent moving-block geometry, so it works with Sodium too. The status colour
 * (missing / wrong / wrong state / correct / extra) is a light tint multiplied onto the texture.
 */
public final class GhostRenderer {
	/** One cached mesh: 4 vertices per quad, 5 floats per vertex (x y z u v, relative to the section origin). */
	private static final class Section {
		long key;
		int sig;
		int ox, oy, oz;
		float[] v = new float[0];
		int[] col = new int[0];
		byte[] dir = new byte[0];
		int quads;
	}

	private static final Long2ObjectOpenHashMap<Section> sections = new Long2ObjectOpenHashMap<>();
	private static List<Section> drawList = new ArrayList<>();
	private static int faces;
	public static int shownBlocks;
	public static boolean capped;
	private static int builtVersion = -1;
	private static BlockPos builtAt = BlockPos.ZERO;
	private static int builtSettings;
	private static int cooldown;
	private static boolean pending;
	private static Object builtModels;

	private static final int BUILDS_PER_TICK = 6;
	private static final int LIGHT = 15728880;
	private static final int[][] DIRS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
	private static final Direction[] DIRECTIONS = Direction.values();
	private static final float[] SHADE = {0.5f, 1.0f, 0.8f, 0.8f, 0.65f, 0.65f};
	private static final Vector3f[] NORMALS = new Vector3f[6];

	static {
		for (int i = 0; i < 6; i++) {
			NORMALS[i] = new Vector3f(DIRS[i][0], DIRS[i][1], DIRS[i][2]);
		}
	}

	private GhostRenderer() {
	}

	/** Quads currently drawn. */
	public static int faceCount() {
		return faces;
	}

	public static void clear() {
		faces = 0;
		shownBlocks = 0;
		builtVersion = -1;
		pending = false;
		sections.clear();
		drawList = new ArrayList<>();
	}

	private static int settingsHash(BuilderConfig c, Placement p) {
		return java.util.Objects.hash(c.opacity, c.showMissing, c.missingBlockColors, c.missingColor, c.showWrong, c.wrongColor, c.showWrongState,
			c.wrongStateColor, c.showCorrect, c.correctColor, c.showExtra, c.extraColor, c.renderDistance, c.maxFaces, p.layerMode, p.layer, p.hideBelow, p.visible);
	}

	/** Hash of what changes how a section looks (not the distance limits, which only pick sections). */
	private static int lookHash(BuilderConfig c, Placement p) {
		return java.util.Objects.hash(c.opacity, c.missingBlockColors, c.missingColor, c.wrongColor, c.wrongStateColor, c.correctColor, c.extraColor, p.version);
	}

	/** Category 0 = not shown, 1 missing, 2 wrong, 3 wrong state, 4 correct, 5 extra. */
	private static byte category(BuilderConfig c, Placement p, int idx, int e) {
		if (e >= 0) {
			byte st = p.status[e];
			return switch (st) {
				case Placement.MISSING -> c.showMissing ? (byte) 1 : 0;
				case Placement.WRONG -> c.showWrong ? (byte) 2 : 0;
				case Placement.WRONG_STATE -> c.showWrongState ? (byte) 3 : 0;
				case Placement.CORRECT -> c.showCorrect ? (byte) 4 : 0;
				default -> 0;
			};
		}
		return c.showExtra && p.extra.get(idx) ? (byte) 5 : 0;
	}

	/** How strongly the status colour is mixed into the block texture (0 = pure texture, 1 = flat colour). */
	private static float tintStrength(BuilderConfig c, byte cat) {
		return switch (cat) {
			case 1 -> c.missingBlockColors ? 0.0f : 0.18f;
			case 2 -> 0.60f;
			case 3 -> 0.50f;
			case 4 -> 0.28f;
			default -> 0.55f;
		};
	}

	private static int statusRgb(BuilderConfig c, byte cat) {
		return switch (cat) {
			case 1 -> c.missingColor;
			case 2 -> c.wrongColor;
			case 3 -> c.wrongStateColor;
			case 4 -> c.correctColor;
			default -> c.extraColor;
		};
	}

	private static int alphaFor(BuilderConfig c, byte cat) {
		float a = c.opacity / 100f;
		if (cat == 4) {
			a *= 0.6f;
		}
		if (cat == 2 || cat == 3 || cat == 5) {
			a = Math.min(1f, a + 0.15f);
		}
		return Math.max(20, Math.min(254, Math.round(a * 255)));
	}

	private static int mulRgb(int a, int b) {
		int r = (a >> 16 & 255) * (b >> 16 & 255) / 255;
		int g = (a >> 8 & 255) * (b >> 8 & 255) / 255;
		int bl = (a & 255) * (b & 255) / 255;
		return r << 16 | g << 8 | bl;
	}

	private static int lerpToWhite(int rgb, float k) {
		int r = Math.round(255 + ((rgb >> 16 & 255) - 255) * k);
		int g = Math.round(255 + ((rgb >> 8 & 255) - 255) * k);
		int b = Math.round(255 + ((rgb & 255) - 255) * k);
		return r << 16 | g << 8 | b;
	}

	private static int shadeRgb(int rgb, float f) {
		return (int) ((rgb >> 16 & 255) * f) << 16 | (int) ((rgb >> 8 & 255) * f) << 8 | (int) ((rgb & 255) * f);
	}

	private static long sectionKey(int wx, int wy, int wz) {
		return net.minecraft.core.SectionPos.asLong(wx >> 4, wy >> 4, wz >> 4);
	}

	/** Re-checks the cached meshes when the placement, the settings or your position changed enough. Client tick. */
	public static void tick(Minecraft mc) {
		Placement p = SchematicBuilderMod.placement;
		BuilderConfig c = BuilderConfig.get();
		if (p == null || mc.player == null || mc.level == null || !c.enabled || !p.visible) {
			faces = 0;
			shownBlocks = 0;
			if (!drawList.isEmpty()) {
				drawList = new ArrayList<>();
			}
			pending = false;
			return;
		}
		Object models = mc.getModelManager().getBlockStateModelSet();
		if (builtModels != models) {
			// resources were reloaded: the baked uv coordinates are stale
			sections.clear();
			builtModels = models;
			builtVersion = -1;
		}
		if (cooldown > 0) {
			cooldown--;
		}
		BlockPos here = mc.player.blockPosition();
		int sh = settingsHash(c, p);
		boolean moved = here.distManhattan(builtAt) > 6;
		if (!pending && builtVersion == p.version && builtSettings == sh && !moved) {
			return;
		}
		if (!pending && cooldown > 0 && builtSettings == sh && !moved) {
			return;
		}
		rebuild(p, c, here);
		builtVersion = p.version;
		builtSettings = sh;
		builtAt = here;
		cooldown = 5;
	}

	public static void rebuild(Placement p, BuilderConfig c, BlockPos here) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		int vol = p.s.volume();
		byte[] cat = new byte[vol];
		double r2 = (double) c.renderDistance * c.renderDistance;
		int count = 0;
		for (int e = 0; e < p.s.solid.length; e++) {
			int idx = p.s.solid[e];
			if (!p.layerVisible(p.s.yOf(idx))) {
				continue;
			}
			byte k = category(c, p, idx, e);
			if (k == 0) {
				continue;
			}
			if (p.worldPos(idx).distSqr(here) > r2) {
				continue;
			}
			cat[idx] = k;
			count++;
		}
		if (c.showExtra) {
			for (int idx = p.extra.nextSetBit(0); idx >= 0; idx = p.extra.nextSetBit(idx + 1)) {
				if (p.layerVisible(p.s.yOf(idx)) && p.worldPos(idx).distSqr(here) <= r2) {
					cat[idx] = 5;
					count++;
				}
			}
		}
		shownBlocks = count;

		// group the shown blocks by 16x16x16 section
		Long2ObjectOpenHashMap<IntArrayList> groups = new Long2ObjectOpenHashMap<>();
		for (int idx = 0; idx < vol; idx++) {
			if (cat[idx] == 0) {
				continue;
			}
			BlockPos w = p.worldPos(idx);
			groups.computeIfAbsent(sectionKey(w.getX(), w.getY(), w.getZ()), k -> new IntArrayList()).add(idx);
		}
		int look = lookHash(c, p);
		BlockStateModelSet models = mc.getModelManager().getBlockStateModelSet();
		// nearest sections first
		List<long[]> order = new ArrayList<>(groups.size());
		for (long key : groups.keySet()) {
			double cx = (net.minecraft.core.SectionPos.x(key) << 4) + 8 - here.getX();
			double cy = (net.minecraft.core.SectionPos.y(key) << 4) + 8 - here.getY();
			double cz = (net.minecraft.core.SectionPos.z(key) << 4) + 8 - here.getZ();
			order.add(new long[] {key, (long) (cx * cx + cy * cy + cz * cz)});
		}
		order.sort((a, b) -> Long.compare(a[1], b[1]));
		sections.keySet().removeIf(k -> !groups.containsKey(k));

		int builds = 0;
		boolean incomplete = false;
		int total = 0;
		capped = false;
		List<Section> out = new ArrayList<>(order.size());
		for (long[] o : order) {
			long key = o[0];
			IntArrayList idxs = groups.get(key);
			int sig = signature(p, cat, idxs, look);
			Section s = sections.get(key);
			if (s == null || s.sig != sig) {
				if (builds >= BUILDS_PER_TICK) {
					incomplete = true;
					if (s == null) {
						continue;
					}
				} else {
					s = build(key, idxs, cat, p, c, models, sig);
					sections.put(key, s);
					builds++;
				}
			}
			if (total + s.quads > c.maxFaces) {
				capped = true;
				break;
			}
			total += s.quads;
			out.add(s);
		}
		pending = incomplete;
		faces = total;
		drawList = out;
	}

	private static int signature(Placement p, byte[] cat, IntArrayList idxs, int look) {
		int h = look;
		for (int i = 0; i < idxs.size(); i++) {
			int idx = idxs.getInt(i);
			h = h * 31 + idx;
			h = h * 31 + cat[idx];
			BlockPos w = p.worldPos(idx);
			for (int d = 0; d < 6; d++) {
				int ni = p.localIndex(w.getX() + DIRS[d][0], w.getY() + DIRS[d][1], w.getZ() + DIRS[d][2]);
				h = h * 31 + (ni >= 0 ? cat[ni] : -1);
			}
		}
		return h;
	}

	private static BlockState stateOf(Placement p, byte k, int idx, BlockPos w) {
		if (k == 5) {
			var level = Minecraft.getInstance().level;
			return level == null ? Blocks.AIR.defaultBlockState() : level.getBlockState(w);
		}
		return p.expected(idx);
	}

	private static Section build(long key, IntArrayList idxs, byte[] cat, Placement p, BuilderConfig c, BlockStateModelSet models, int sig) {
		Section s = new Section();
		s.key = key;
		s.sig = sig;
		s.ox = net.minecraft.core.SectionPos.x(key) << 4;
		s.oy = net.minecraft.core.SectionPos.y(key) << 4;
		s.oz = net.minecraft.core.SectionPos.z(key) << 4;
		FloatArrayList fv = new FloatArrayList();
		IntArrayList fc = new IntArrayList();
		ByteArrayList fd = new ByteArrayList();
		List<BlockStateModelPart> parts = new ArrayList<>();
		BlockPos.MutableBlockPos np = new BlockPos.MutableBlockPos();
		for (int i = 0; i < idxs.size(); i++) {
			int idx = idxs.getInt(i);
			byte k = cat[idx];
			BlockPos w = p.worldPos(idx);
			BlockState state = stateOf(p, k, idx, w);
			if (state.isAir()) {
				continue;
			}
			// which sides touch another shown ghost block that hides them
			boolean[] show = new boolean[6];
			for (int d = 0; d < 6; d++) {
				int ni = p.localIndex(w.getX() + DIRS[d][0], w.getY() + DIRS[d][1], w.getZ() + DIRS[d][2]);
				BlockState nb = Blocks.AIR.defaultBlockState();
				if (ni >= 0 && cat[ni] != 0) {
					np.set(w.getX() + DIRS[d][0], w.getY() + DIRS[d][1], w.getZ() + DIRS[d][2]);
					nb = stateOf(p, cat[ni], ni, np);
				}
				show[d] = Block.shouldRenderFace(state, nb, DIRECTIONS[d]);
			}
			BlockStateModel model = models.get(state);
			parts.clear();
			model.collectParts(RandomSource.create(state.getSeed(w)), parts);
			List<BlockTintSource> tints = Minecraft.getInstance().getBlockColors().getTintSources(state);
			Vec3 off = state.getOffset(w);
			float bx = w.getX() - s.ox + (float) off.x, by = w.getY() - s.oy + (float) off.y, bz = w.getZ() - s.oz + (float) off.z;
			int alpha = alphaFor(c, k);
			int status = lerpToWhite(statusRgb(c, k), tintStrength(c, k));
			float grow = k == 1 ? 0f : 0.004f;
			int before = fd.size();
			for (BlockStateModelPart part : parts) {
				for (int d = -1; d < 6; d++) {
					if (d >= 0 && !show[d]) {
						continue;
					}
					List<BakedQuad> quads = part.getQuads(d < 0 ? null : DIRECTIONS[d]);
					for (BakedQuad q : quads) {
						int rgb = status;
						int ti = q.materialInfo().tintIndex();
						if (ti >= 0 && ti < tints.size()) {
							rgb = mulRgb(rgb, tints.get(ti).color(state) & 0xFFFFFF);
						}
						int sd = q.direction().get3DDataValue();
						rgb = shadeRgb(rgb, SHADE[sd]);
						fc.add((alpha << 24) | rgb);
						fd.add((byte) sd);
						for (int vtx = 0; vtx < 4; vtx++) {
							Vector3fc pos = q.position(vtx);
							long uv = q.packedUV(vtx);
							fv.add(bx + 0.5f + (pos.x() - 0.5f) * (1f + grow * 2));
							fv.add(by + 0.5f + (pos.y() - 0.5f) * (1f + grow * 2));
							fv.add(bz + 0.5f + (pos.z() - 0.5f) * (1f + grow * 2));
							fv.add(UVPair.unpackU(uv));
							fv.add(UVPair.unpackV(uv));
						}
					}
				}
			}
			if (fd.size() == before) {
				// no model quads (chests, beds, signs, fluids...): a plain cube with the block's particle texture
				TextureAtlasSprite sp = model.particleMaterial().sprite();
				int rgb = status;
				for (int d = 0; d < 6; d++) {
					if (!show[d]) {
						continue;
					}
					fc.add((alpha << 24) | shadeRgb(rgb, SHADE[d]));
					fd.add((byte) d);
					cubeFace(fv, d, bx, by, bz, grow, sp);
				}
			}
		}
		s.quads = fd.size();
		s.v = fv.toFloatArray();
		s.col = fc.toIntArray();
		s.dir = fd.toByteArray();
		return s;
	}

	private static void cubeFace(FloatArrayList f, int d, float x, float y, float z, float g, TextureAtlasSprite sp) {
		float x0 = x - g, y0 = y - g, z0 = z - g, x1 = x + 1 + g, y1 = y + 1 + g, z1 = z + 1 + g;
		float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();
		float[][] q = switch (d) {
			case 0 -> new float[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
			case 1 -> new float[][] {{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}};
			case 2 -> new float[][] {{x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {x1, y0, z0}};
			case 3 -> new float[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
			case 4 -> new float[][] {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
			default -> new float[][] {{x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {x1, y0, z1}};
		};
		float[][] uv = {{u0, v1}, {u1, v1}, {u1, v0}, {u0, v0}};
		for (int i = 0; i < 4; i++) {
			f.add(q[i][0]);
			f.add(q[i][1]);
			f.add(q[i][2]);
			f.add(uv[i][0]);
			f.add(uv[i][1]);
		}
	}

	/** LevelRenderEvents.COLLECT_SUBMITS: hands the cached section meshes to the translucent block renderer. */
	public static void submit(LevelRenderState levelState, PoseStack ps, SubmitNodeCollector sc) {
		List<Section> list = drawList;
		if (list.isEmpty()) {
			return;
		}
		BuilderConfig c = BuilderConfig.get();
		Placement p = SchematicBuilderMod.placement;
		if (!c.enabled || p == null || !p.visible) {
			return;
		}
		CameraRenderState cam = levelState.cameraRenderState;
		Vec3 cp = cam.pos;
		double yaw = Math.toRadians(cam.yRot), pitch = Math.toRadians(cam.xRot);
		double lx = -Math.sin(yaw) * Math.cos(pitch), ly = -Math.sin(pitch), lz = Math.cos(yaw) * Math.cos(pitch);
		for (Section s : list) {
			double dx = s.ox + 8 - cp.x, dy = s.oy + 8 - cp.y, dz = s.oz + 8 - cp.z;
			if (dx * lx + dy * ly + dz * lz < -16.0) {
				continue; // behind you
			}
			ps.pushPose();
			ps.translate(s.ox - cp.x, s.oy - cp.y, s.oz - cp.z);
			sc.submitCustomGeometry(ps, RenderTypes.translucentMovingBlock(), (pose, buf) -> emitSection(s, pose, buf));
			ps.popPose();
		}
	}

	private static void emitSection(Section s, PoseStack.Pose pose, VertexConsumer buf) {
		Matrix4f m = pose.pose();
		Vector3f t = new Vector3f();
		Vector3f n = new Vector3f();
		float[] v = s.v;
		for (int q = 0; q < s.quads; q++) {
			pose.transformNormal(NORMALS[s.dir[q]], n);
			int col = s.col[q];
			int b = q * 20;
			for (int i = 0; i < 4; i++, b += 5) {
				m.transformPosition(v[b], v[b + 1], v[b + 2], t);
				buf.addVertex(t.x, t.y, t.z, col, v[b + 3], v[b + 4], OverlayTexture.NO_OVERLAY, LIGHT, n.x, n.y, n.z);
			}
		}
	}

	/** LevelRenderEvents.BEFORE_GIZMOS: placement box, selection box. */
	public static void emit() {
		Minecraft mc = Minecraft.getInstance();
		BuilderConfig c = BuilderConfig.get();
		if (!c.enabled || mc.level == null || mc.player == null) {
			return;
		}
		Placement p = SchematicBuilderMod.placement;
		if (p != null && p.visible) {
			if (c.showBox) {
				BlockPos a = p.origin(), b = p.maxCorner();
				Gizmos.cuboid(new AABB(a.getX(), a.getY(), a.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1), GizmoStyle.stroke(0xFF4F8CFF, 2.0f));
				if (p.layerMode != Placement.LayerMode.ALL || p.hideBelow > 0) {
					int ly = p.layerMode == Placement.LayerMode.ALL ? p.hideBelow : p.layer;
					double y = a.getY() + ly;
					Gizmos.cuboid(new AABB(a.getX(), y, a.getZ(), b.getX() + 1, y + 1, b.getZ() + 1), GizmoStyle.stroke(0xFFFFD24A, 1.5f));
				}
			}
		}
		boolean showSel = Selection.c1 != null || Selection.c2 != null;
		if (showSel) {
			if (Selection.complete()) {
				BlockPos a = Selection.min(), b = Selection.max();
				Gizmos.cuboid(new AABB(a.getX(), a.getY(), a.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1).inflate(0.01),
					GizmoStyle.strokeAndFill(0xFFFFFFFF, 2.5f, 0x18FFFFFF));
			}
			if (Selection.c1 != null) {
				Gizmos.cuboid(new AABB(Selection.c1).inflate(0.02), GizmoStyle.strokeAndFill(0xFF7DDC9A, 3.0f, 0x407DDC9A));
				Gizmos.billboardTextOverBlock("1", Selection.c1, 0, 0xFF7DDC9A, 0.6f);
			}
			if (Selection.c2 != null) {
				Gizmos.cuboid(new AABB(Selection.c2).inflate(0.02), GizmoStyle.strokeAndFill(0xFF4FC3F7, 3.0f, 0x404FC3F7));
				Gizmos.billboardTextOverBlock("2", Selection.c2, 0, 0xFF4FC3F7, 0.6f);
			}
		}
	}
}
