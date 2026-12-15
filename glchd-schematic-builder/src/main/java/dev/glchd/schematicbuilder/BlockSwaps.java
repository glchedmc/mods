package dev.glchd.schematicbuilder;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

/** Helpers for block swaps: carrying block-state properties across, and finding the "family" (bricks, stairs, slabs, walls...). */
public final class BlockSwaps {
	/** Shape suffixes that belong to a family, longest first. */
	private static final String[] SUFFIXES = {"_fence_gate", "_pressure_plate", "_stairs", "_slab", "_wall", "_fence", "_button", "_trapdoor", "_door"};
	private static List<Block> pickList;

	private BlockSwaps() {
	}

	public record Part(String base, String suffix) {
	}

	public static String path(Block b) {
		return BuiltInRegistries.BLOCK.getKey(b).getPath();
	}

	public static String id(Block b) {
		return BuiltInRegistries.BLOCK.getKey(b).toString();
	}

	public static @Nullable Block byId(String id) {
		if (id == null || id.isBlank()) {
			return null;
		}
		Identifier rl = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
		if (rl == null) {
			return null;
		}
		Block b = BuiltInRegistries.BLOCK.getOptional(rl).orElse(null);
		return b == null || b == Blocks.AIR ? null : b;
	}

	public static String name(Block b) {
		return b.getName().getString();
	}

	/** deepslate_brick_stairs -> (deepslate_brick, _stairs); deepslate_bricks -> (deepslate_brick, ""); oak_planks -> (oak, ""). */
	public static Part split(String path) {
		for (String s : SUFFIXES) {
			if (path.endsWith(s) && path.length() > s.length()) {
				return new Part(path.substring(0, path.length() - s.length()), s);
			}
		}
		if (path.endsWith("_planks")) {
			return new Part(path.substring(0, path.length() - "_planks".length()), "");
		}
		if (path.endsWith("bricks") || path.endsWith("tiles")) {
			return new Part(path.substring(0, path.length() - 1), "");
		}
		return new Part(path, "");
	}

	/** The block with this base and shape suffix, or null when there is none (e.g. there is no stone_brick_fence). */
	public static @Nullable Block resolve(String base, String suffix) {
		String[] cands = suffix.isEmpty() ? new String[]{base + "_planks", base + "s", base} : new String[]{base + suffix};
		for (String c : cands) {
			Block b = byId(c);
			if (b != null) {
				return b;
			}
		}
		return null;
	}

	/** The state of target that has the same properties as src wherever they exist and fit (facing, half, slab type, wall sides...). */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static BlockState mapState(BlockState src, Block target) {
		BlockState out = target.defaultBlockState();
		for (Property p : src.getProperties()) {
			Property tp = target.getStateDefinition().getProperty(p.getName());
			if (tp != null && tp.getValueClass() == p.getValueClass()) {
				Comparable v = src.getValue(p);
				if (tp.getPossibleValues().contains(v)) {
					out = (BlockState) out.setValue(tp, v);
				}
			}
		}
		return out;
	}

	/** Every block that can be an item, sorted by name (for the picker). */
	public static synchronized List<Block> pickList() {
		if (pickList == null) {
			pickList = BuiltInRegistries.BLOCK.stream()
				.filter(b -> b != Blocks.AIR && b.asItem() != Items.AIR)
				.sorted(Comparator.comparing(b -> name(b).toLowerCase(Locale.ROOT)))
				.toList();
		}
		return pickList;
	}
}
