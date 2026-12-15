package mc.glched.crateglow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

/**
 * Draws through-wall box outlines for storage block entities the client already has loaded.
 */
public final class CrateGlowRenderer {
	private static final double OUTLINE_INSET = 0.01;

	private CrateGlowRenderer() {
	}

	/** Vanilla dye texture colors (DyeColor no longer exposes them in 26.4). */
	private static final int[] DYE_RGB = {0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52, 0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21};

	public static void emit(double camX, double camY, double camZ) {
		if (!CrateGlowConfig.enabled) {
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}

		int radius = CrateGlowConfig.clampRadius(CrateGlowConfig.radius);
		double radiusSq = (double) radius * (double) radius;
		float strokeWidth = CrateGlowConfig.strokeWidth;

		int minChunkX = floorDiv((int) Math.floor(camX - radius), 16);
		int maxChunkX = floorDiv((int) Math.floor(camX + radius), 16);
		int minChunkZ = floorDiv((int) Math.floor(camZ - radius), 16);
		int maxChunkZ = floorDiv((int) Math.floor(camZ + radius), 16);

		for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
			for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
				LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
					emitIfStorage(blockEntity, camX, camY, camZ, radiusSq, strokeWidth);
				}
			}
		}
	}

	private static void emitIfStorage(
		BlockEntity blockEntity,
		double camX,
		double camY,
		double camZ,
		double radiusSq,
		float strokeWidth
	) {
		int color = colorFor(blockEntity);
		if (color == 0) {
			return;
		}

		BlockPos pos = blockEntity.getBlockPos();
		if (pos.distToCenterSqr(camX, camY, camZ) > radiusSq) {
			return;
		}

		AABB box = boxFor(blockEntity, pos);
		if (box == null) {
			return;
		}

		Gizmos.cuboid(box.inflate(OUTLINE_INSET), GizmoStyle.stroke(color, strokeWidth)).setAlwaysOnTop();
	}

	/**
	 * @return ARGB color, or 0 if this is not a supported storage block entity
	 */
	private static int colorFor(BlockEntity blockEntity) {
		if (blockEntity instanceof TrappedChestBlockEntity) {
			return CrateGlowConfig.trappedChests ? 0xFF000000 | CrateGlowConfig.trappedChestColor : 0;
		}
		if (blockEntity instanceof ChestBlockEntity) {
			return CrateGlowConfig.chests ? 0xFF000000 | CrateGlowConfig.chestColor : 0;
		}
		if (blockEntity instanceof EnderChestBlockEntity) {
			return CrateGlowConfig.enderChests ? 0xFF000000 | CrateGlowConfig.enderChestColor : 0;
		}
		if (blockEntity instanceof BarrelBlockEntity) {
			return CrateGlowConfig.barrels ? 0xFF000000 | CrateGlowConfig.barrelColor : 0;
		}
		if (blockEntity instanceof ShulkerBoxBlockEntity shulker) {
			if (!CrateGlowConfig.shulkers) {
				return 0;
			}
			DyeColor dye = shulker.getColor();
			if (dye == null || !CrateGlowConfig.shulkerDyeColors) {
				return 0xFF000000 | CrateGlowConfig.shulkerColor;
			}
			return DYE_RGB[dye.ordinal()] | 0xFF000000;
		}
		return 0;
	}

	/**
	 * Builds the outline box. Double-chest halves are merged into one AABB, and the
	 * partner half is skipped so the outline is drawn only once.
	 */
	private static AABB boxFor(BlockEntity blockEntity, BlockPos pos) {
		if (blockEntity instanceof ChestBlockEntity) {
			BlockState state = blockEntity.getBlockState();
			if (state.hasProperty(ChestBlock.TYPE)) {
				ChestType type = state.getValue(ChestBlock.TYPE);
				if (type != ChestType.SINGLE) {
					BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
					// Only emit from the lexicographically smaller half.
					if (pos.compareTo(other) > 0) {
						return null;
					}
					return AABB.encapsulatingFullBlocks(pos, other);
				}
			}
		}
		return new AABB(pos);
	}

	private static int floorDiv(int value, int divisor) {
		int q = value / divisor;
		if ((value ^ divisor) < 0 && q * divisor != value) {
			q--;
		}
		return q;
	}
}
