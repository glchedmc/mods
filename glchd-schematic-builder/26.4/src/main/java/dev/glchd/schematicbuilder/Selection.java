package dev.glchd.schematicbuilder;

import dev.glchd.schematicbuilder.schem.SchematicIO;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** The selection box (two corners) and what you can do with it: save as .litematic, and delete / fill with vanilla /fill. */
public final class Selection {
	/** Vanilla /fill refuses more than this many blocks (gamerule commandModificationBlockLimit default). */
	public static final int FILL_LIMIT = 32768;
	public static final int SAVE_LIMIT = 4_000_000;

	public static @Nullable BlockPos c1, c2;
	private static final Deque<String> QUEUE = new ArrayDeque<>();
	private static int gap;
	public static int commandsSent;
	public static String lastCommand = "";

	private Selection() {
	}

	public static boolean complete() {
		return c1 != null && c2 != null;
	}

	public static BlockPos min() {
		return new BlockPos(Math.min(c1.getX(), c2.getX()), Math.min(c1.getY(), c2.getY()), Math.min(c1.getZ(), c2.getZ()));
	}

	public static BlockPos max() {
		return new BlockPos(Math.max(c1.getX(), c2.getX()), Math.max(c1.getY(), c2.getY()), Math.max(c1.getZ(), c2.getZ()));
	}

	public static int sx() {
		return Math.abs(c1.getX() - c2.getX()) + 1;
	}

	public static int sy() {
		return Math.abs(c1.getY() - c2.getY()) + 1;
	}

	public static int sz() {
		return Math.abs(c1.getZ() - c2.getZ()) + 1;
	}

	public static long volume() {
		return complete() ? (long) sx() * sy() * sz() : 0;
	}

	public static String sizeText() {
		if (!complete()) {
			return c1 == null && c2 == null ? "no corners set" : (c1 == null ? "set corner 1" : "set corner 2");
		}
		return sx() + " × " + sy() + " × " + sz() + " = " + String.format("%,d", volume()) + " blocks";
	}

	public static String pos(@Nullable BlockPos p) {
		return p == null ? "not set" : p.getX() + ", " + p.getY() + ", " + p.getZ();
	}

	public static void clear() {
		c1 = null;
		c2 = null;
	}

	/** True in singleplayer with cheats or on a server where you are op (level 2): the only time /fill works. */
	public static boolean canEdit() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.getConnection() != null && mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}

	/** Splits a box into pieces of at most FILL_LIMIT blocks (32 × 32 columns, as tall as fits). */
	public static List<int[]> split(BlockPos a, BlockPos b, int limit) {
		List<int[]> out = new ArrayList<>();
		int x0 = Math.min(a.getX(), b.getX()), y0 = Math.min(a.getY(), b.getY()), z0 = Math.min(a.getZ(), b.getZ());
		int x1 = Math.max(a.getX(), b.getX()), y1 = Math.max(a.getY(), b.getY()), z1 = Math.max(a.getZ(), b.getZ());
		int cx = Math.min(x1 - x0 + 1, 32), cz = Math.min(z1 - z0 + 1, 32);
		int cy = Math.max(1, Math.min(y1 - y0 + 1, limit / (cx * cz)));
		for (int y = y0; y <= y1; y += cy) {
			for (int x = x0; x <= x1; x += cx) {
				for (int z = z0; z <= z1; z += cz) {
					out.add(new int[]{x, y, z, Math.min(x + cx - 1, x1), Math.min(y + cy - 1, y1), Math.min(z + cz - 1, z1)});
				}
			}
		}
		return out;
	}

	public static @Nullable Block parseBlock(String id) {
		String s = id.trim().toLowerCase(java.util.Locale.ROOT).replace(' ', '_');
		if (s.isEmpty()) {
			s = "stone";
		}
		Identifier rl = Identifier.tryParse(s.contains(":") ? s : "minecraft:" + s);
		if (rl == null) {
			return null;
		}
		return BuiltInRegistries.BLOCK.getOptional(rl).orElse(null);
	}

	/** Queues /fill commands for the selection. Returns the number of commands, or -1 when not allowed. */
	public static int queueFill(Block block) {
		if (!complete() || !canEdit() || block == null) {
			return -1;
		}
		String id = BuiltInRegistries.BLOCK.getKey(block).toString();
		List<int[]> parts = split(c1, c2, FILL_LIMIT);
		for (int[] p : parts) {
			QUEUE.add("fill " + p[0] + " " + p[1] + " " + p[2] + " " + p[3] + " " + p[4] + " " + p[5] + " " + id);
		}
		return parts.size();
	}

	public static int queueDelete() {
		return queueFill(Blocks.AIR);
	}

	public static int pending() {
		return QUEUE.size();
	}

	public static void cancelQueue() {
		QUEUE.clear();
	}

	/** Sends one queued command every few ticks (vanilla chat-command packets only). */
	public static void tick(Minecraft mc) {
		if (QUEUE.isEmpty()) {
			return;
		}
		if (mc.getConnection() == null || mc.player == null || !canEdit()) {
			QUEUE.clear();
			return;
		}
		if (gap > 0) {
			gap--;
			return;
		}
		String cmd = QUEUE.poll();
		lastCommand = cmd;
		mc.getConnection().sendCommand(cmd);
		commandsSent++;
		gap = BuilderConfig.get().commandGap;
		if (QUEUE.isEmpty()) {
			SchematicBuilderMod.message("Done: sent " + commandsSent + " /fill command" + (commandsSent == 1 ? "" : "s"), 0x7DDC9A);
		}
	}

	public static boolean allLoaded(Level level) {
		if (!complete()) {
			return false;
		}
		BlockPos a = min(), b = max();
		for (int x = a.getX() >> 4; x <= b.getX() >> 4; x++) {
			for (int z = a.getZ() >> 4; z <= b.getZ() >> 4; z++) {
				if (!level.hasChunk(x, z)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Reads the selected blocks from the world you see and writes them to schematics/<name>.litematic. */
	public static Path save(Level level, String name, String author) throws Exception {
		if (!complete()) {
			throw new IllegalStateException("Set both corners first");
		}
		if (volume() > SAVE_LIMIT) {
			throw new IllegalStateException("Selection is too big to save (" + String.format("%,d", volume()) + " blocks, max 4,000,000)");
		}
		BlockPos a = min();
		int sx = sx(), sy = sy(), sz = sz();
		BlockState[] blocks = new BlockState[sx * sy * sz];
		BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
		for (int y = 0; y < sy; y++) {
			for (int z = 0; z < sz; z++) {
				for (int x = 0; x < sx; x++) {
					mp.set(a.getX() + x, a.getY() + y, a.getZ() + z);
					blocks[(y * sz + z) * sx + x] = level.getBlockState(mp);
				}
			}
		}
		java.nio.file.Files.createDirectories(SchematicBuilderMod.schematicsDir());
		String clean = name.trim().replaceAll("[^A-Za-z0-9 _.-]", "_");
		if (clean.isBlank()) {
			clean = "selection";
		}
		Path file = SchematicBuilderMod.schematicsDir().resolve(clean + ".litematic");
		SchematicIO.writeLitematic(file, clean, author, sx, sy, sz, blocks);
		return file;
	}
}
