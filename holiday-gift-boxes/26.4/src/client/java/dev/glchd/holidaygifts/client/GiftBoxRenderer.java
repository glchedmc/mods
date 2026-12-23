package dev.glchd.holidaygifts.client;

import dev.glchd.holidaygifts.core.GiftConfig;
import dev.glchd.holidaygifts.core.GiftMath;
import dev.glchd.holidaygifts.core.GiftMath.Part;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

/**
 * Finds loaded storage block entities around the player and wraps them in gift ribbons and bows (drawn with gizmos),
 * and bursts sparkles when a container starts opening. Everything is client-side.
 */
public final class GiftBoxRenderer {
	static final int CHEST = 0, TRAPPED = 1, ENDER = 2, BARREL = 3, SHULKER = 4;

	private record Gift(BlockPos pos, int kind, double[] bounds) {
	}

	private static final List<Gift> GIFTS = new ArrayList<>();
	private static final Map<BlockPos, Boolean> WAS_OPEN = new HashMap<>();
	private static final int MAX_GIFTS = 1500;
	private static ClientLevel lastLevel;

	private GiftBoxRenderer() {
	}

	static int kindOf(BlockEntity be) {
		if (be instanceof TrappedChestBlockEntity) {
			return TRAPPED;
		}
		if (be instanceof ChestBlockEntity) {
			return CHEST;
		}
		if (be instanceof EnderChestBlockEntity) {
			return ENDER;
		}
		if (be instanceof BarrelBlockEntity) {
			return BARREL;
		}
		if (be instanceof ShulkerBoxBlockEntity) {
			return SHULKER;
		}
		return -1;
	}

	private static boolean kindEnabled(GiftConfig c, int kind) {
		return switch (kind) {
			case CHEST -> c.chests;
			case TRAPPED -> c.trappedChests;
			case ENDER -> c.enderChests;
			case BARREL -> c.barrels;
			case SHULKER -> c.shulkerBoxes;
			default -> false;
		};
	}

	/** Once per client tick: refresh the list of containers and detect openings for sparkles. */
	static void tick(Minecraft mc) {
		GiftConfig c = GiftConfigStore.get();
		ClientLevel level = mc.level;
		if (!c.enabled || level == null || mc.player == null) {
			GIFTS.clear();
			WAS_OPEN.clear();
			lastLevel = level;
			return;
		}
		if (level != lastLevel) {
			WAS_OPEN.clear();
			lastLevel = level;
		}
		GIFTS.clear();
		BlockPos center = mc.player.blockPosition();
		int r = c.radius;
		double rSq = (double) r * r;
		int minCx = (center.getX() - r) >> 4, maxCx = (center.getX() + r) >> 4;
		int minCz = (center.getZ() - r) >> 4, maxCz = (center.getZ() + r) >> 4;
		Set<BlockPos> seen = new HashSet<>();
		Set<BlockPos> skip = new HashSet<>();
		for (int cx = minCx; cx <= maxCx; cx++) {
			for (int cz = minCz; cz <= maxCz; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be == null || be.isRemoved()) {
						continue;
					}
					int kind = kindOf(be);
					if (kind < 0 || !kindEnabled(c, kind)) {
						continue;
					}
					BlockPos pos = be.getBlockPos();
					if (pos.distToCenterSqr(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5) > rSq) {
						continue;
					}
					boolean open = isOpen(be, kind);
					BlockPos other = partner(level, be, kind, pos);
					if (other != null) {
						BlockEntity ob = level.getBlockEntity(other);
						open |= ob != null && kindOf(ob) == kind && isOpen(ob, kind);
					}
					// double chests are tracked by their smaller half so one opening gives one sparkle burst
					BlockPos key = (other != null && other.compareTo(pos) < 0 ? other : pos).immutable();
					Boolean was = WAS_OPEN.put(key, open);
					seen.add(key);
					if (c.sparkles && was != null && !was && open) {
						sparkle(level, key, kind, c);
					}
					if (skip.contains(pos) || GIFTS.size() >= MAX_GIFTS) {
						continue;
					}
					double[] b = bounds(level, be, kind, pos, skip);
					GIFTS.add(new Gift(pos.immutable(), kind, b));
				}
			}
		}
		WAS_OPEN.keySet().retainAll(seen);
	}

	/** The other half of a double chest, or null. */
	private static BlockPos partner(ClientLevel level, BlockEntity be, int kind, BlockPos pos) {
		if (kind != CHEST && kind != TRAPPED) {
			return null;
		}
		BlockState s = be.getBlockState();
		if (s.hasProperty(ChestBlock.TYPE) && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			return ChestBlock.getConnectedBlockPos(pos, s);
		}
		return null;
	}

	private static boolean isOpen(BlockEntity be, int kind) {
		try {
			if (be instanceof LidBlockEntity lid) {
				return lid.getOpenNess(1.0f) > 0.01f;
			}
			if (kind == BARREL) {
				BlockState s = be.getBlockState();
				return s.hasProperty(BlockStateProperties.OPEN) && s.getValue(BlockStateProperties.OPEN);
			}
			if (be instanceof ShulkerBoxBlockEntity sh) {
				return sh.getProgress(1.0f) > 0.01f;
			}
		} catch (Throwable ignored) {
			// never let a detection hiccup break the tick
		}
		return false;
	}

	/** Container bounds in world space; double chests are merged and the partner half is skipped. */
	private static double[] bounds(ClientLevel level, BlockEntity be, int kind, BlockPos pos, Set<BlockPos> skip) {
		double x0 = pos.getX(), y0 = pos.getY(), z0 = pos.getZ();
		double x1 = x0 + 1, y1 = y0 + 1, z1 = z0 + 1;
		if (kind == CHEST || kind == TRAPPED) {
			BlockState s = be.getBlockState();
			if (s.hasProperty(ChestBlock.TYPE) && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				BlockPos other = ChestBlock.getConnectedBlockPos(pos, s);
				BlockEntity ob = level.getBlockEntity(other);
				if (ob != null && kindOf(ob) == kind) {
					skip.add(other.immutable());
					x0 = Math.min(x0, other.getX());
					z0 = Math.min(z0, other.getZ());
					x1 = Math.max(x1, other.getX() + 1);
					z1 = Math.max(z1, other.getZ() + 1);
				}
			}
			// chest model: 1/16 inset on the sides, 14/16 tall
			return new double[]{x0 + 1 / 16.0, y0, z0 + 1 / 16.0, x1 - 1 / 16.0, y0 + 14 / 16.0, z1 - 1 / 16.0};
		}
		if (kind == ENDER) {
			return new double[]{x0 + 1 / 16.0, y0, z0 + 1 / 16.0, x1 - 1 / 16.0, y0 + 14 / 16.0, z1 - 1 / 16.0};
		}
		if (kind == SHULKER && be instanceof ShulkerBoxBlockEntity sh) {
			// follow the lid as the shulker box opens (it grows by up to half a block along its facing)
			float p = 0;
			try {
				p = sh.getProgress(1.0f);
			} catch (Throwable ignored) {
			}
			double grow = 0.5 * p;
			BlockState s = be.getBlockState();
			if (s.hasProperty(BlockStateProperties.FACING) && grow > 0) {
				var d = s.getValue(BlockStateProperties.FACING);
				x0 += Math.min(0, d.getStepX()) * grow;
				y0 += Math.min(0, d.getStepY()) * grow;
				z0 += Math.min(0, d.getStepZ()) * grow;
				x1 += Math.max(0, d.getStepX()) * grow;
				y1 += Math.max(0, d.getStepY()) * grow;
				z1 += Math.max(0, d.getStepZ()) * grow;
			}
		}
		return new double[]{x0, y0, z0, x1, y1, z1};
	}

	private static void sparkle(ClientLevel level, BlockPos pos, int kind, GiftConfig c) {
		double top = (kind == CHEST || kind == TRAPPED || kind == ENDER) ? 14 / 16.0 : 1.0;
		double cx = pos.getX() + 0.5, cy = pos.getY() + top + 0.15, cz = pos.getZ() + 0.5;
		if (kind == CHEST || kind == TRAPPED) {
			BlockState s = level.getBlockState(pos);
			if (s.hasProperty(ChestBlock.TYPE) && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
				BlockPos other = ChestBlock.getConnectedBlockPos(pos, s);
				cx = (cx + other.getX() + 0.5) / 2;
				cz = (cz + other.getZ() + 0.5) / 2;
			}
		}
		int n = c.sparkleAmount;
		for (int i = 0; i < n; i++) {
			double a = Math.random() * Math.PI * 2;
			double rr = 0.15 + Math.random() * 0.45;
			double px = cx + Math.cos(a) * rr, pz = cz + Math.sin(a) * rr;
			double py = cy + Math.random() * 0.35;
			double vx = Math.cos(a) * 0.03, vz = Math.sin(a) * 0.03, vy = 0.04 + Math.random() * 0.06;
			switch (i % 3) {
				case 0 -> level.addParticle(ParticleTypes.END_ROD, px, py, pz, vx, vy, vz);
				case 1 -> level.addParticle(ParticleTypes.WAX_ON, px, py, pz, vx, vy * 0.5, vz);
				default -> level.addParticle(ParticleTypes.GLOW, px, py, pz, vx, vy * 0.5, vz);
			}
		}
	}

	/** Called from LevelExtractionEvents.END_EXTRACTION each frame. */
	static void render() {
		GiftConfig c = GiftConfigStore.get();
		if (!c.enabled || GIFTS.isEmpty()) {
			return;
		}
		for (Gift g : GIFTS) {
			int[] col = GiftMath.colors(c.preset, g.pos.getX(), g.pos.getY(), g.pos.getZ());
			List<Part> parts = GiftMath.geometry(g.bounds[0], g.bounds[1], g.bounds[2], g.bounds[3], g.bounds[4], g.bounds[5], c.ribbonWidth, c.bow);
			if (c.glow > 0) {
				double ex = 0.015 + 0.03 * c.glow;
				for (Part p : parts) {
					int rgb = p.role() == GiftMath.BOW ? col[1] : col[0];
					double[] gb = GiftMath.glowBox(p.box(), ex);
					Gizmos.cuboid(aabb(gb), GizmoStyle.fill(GiftMath.argb(rgb, 0.22 * c.glow * c.opacity)));
				}
			}
			for (Part p : parts) {
				int rgb = p.role() == GiftMath.BOW ? col[1] : col[0];
				// Solid ribbon/bow colours: always fully opaque (0xFF alpha) so they render visibly.
				Gizmos.cuboid(aabb(p.box()), GizmoStyle.fill(0xFF000000 | (rgb & 0xFFFFFF)));
			}
		}
	}

	private static AABB aabb(double[] b) {
		return new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
	}
}
