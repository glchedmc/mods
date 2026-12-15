package dev.glchd.supportpeek;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Works out what holds the targeted block up. Pure reads of the client world. */
public final class SupportProbe {
	private SupportProbe() {
	}

	public enum Kind {
		/** sand, gravel, concrete powder, anvils, dragon egg, suspicious sand/gravel... */
		FALLING,
		/** scaffolding: falls when its distance reaches 7 */
		SCAFFOLDING,
		/** pointed dripstone / spikes hanging from a ceiling: fall when the anchor goes */
		HANGING_SPIKE,
		/** pointed dripstone / spikes standing on the floor: pop off when the floor goes */
		STANDING_SPIKE,
		/** ignores gravity */
		NONE
	}

	public enum Status {
		SUPPORTED, WILL_FALL, ON_FALLING, WARNING, NOT_GRAVITY
	}

	public record Reading(
		BlockPos pos,
		BlockState state,
		Kind kind,
		BlockPos belowPos,
		BlockState below,
		Status status,
		String statusText,
		@Nullable String columnText,
		@Nullable String gapText,
		@Nullable String extraText,
		int aboveCount,
		/** block that ultimately holds things up (green outline) */
		@Nullable BlockPos supportPos,
		/** the empty spot things will drop into (red outline) */
		@Nullable BlockPos hazardPos,
		/** every falling block in the column, target included */
		List<BlockPos> column
	) {
	}

	public static Kind kindOf(BlockState s) {
		Block b = s.getBlock();
		if (b instanceof SpeleothemBlock) {
			return s.hasProperty(SpeleothemBlock.TIP_DIRECTION) && s.getValue(SpeleothemBlock.TIP_DIRECTION) == Direction.DOWN
				? Kind.HANGING_SPIKE : Kind.STANDING_SPIKE;
		}
		if (b instanceof Fallable) {
			return Kind.FALLING;
		}
		if (b instanceof ScaffoldingBlock) {
			return Kind.SCAFFOLDING;
		}
		return Kind.NONE;
	}

	/** A block that falls straight down when the block under it is free. */
	public static boolean isGravity(BlockState s) {
		return kindOf(s) == Kind.FALLING;
	}

	public static String name(BlockState s) {
		return s.getBlock().getName().getString();
	}

	public static Reading probe(Level level, BlockPos pos, BlockState state, int maxDepth) {
		Kind kind = kindOf(state);
		BlockPos belowPos = pos.below();
		BlockState below = level.getBlockState(belowPos);
		int above = countAbove(level, pos, maxDepth);
		return switch (kind) {
			case FALLING -> falling(level, pos, state, belowPos, below, above, maxDepth);
			case SCAFFOLDING -> scaffolding(level, pos, state, belowPos, below, above, maxDepth);
			case HANGING_SPIKE -> hanging(level, pos, state, belowPos, below, above, maxDepth);
			case STANDING_SPIKE -> standing(level, pos, state, belowPos, below, above);
			case NONE -> plain(level, pos, state, belowPos, below, above);
		};
	}

	private static int countAbove(Level level, BlockPos pos, int maxDepth) {
		int n = 0;
		BlockPos.MutableBlockPos p = pos.mutable();
		for (int i = 0; i < maxDepth; i++) {
			p.move(Direction.UP);
			if (p.getY() > level.getMaxY() || !isGravity(level.getBlockState(p))) {
				break;
			}
			n++;
		}
		return n;
	}

	private static String at(BlockPos p) {
		return "Y=" + p.getY();
	}

	private static String composition(Map<String, Integer> counts) {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, Integer> e : counts.entrySet()) {
			if (!sb.isEmpty()) {
				sb.append(" + ");
			}
			sb.append(e.getValue()).append("x ").append(e.getKey());
		}
		return sb.toString();
	}

	private static Reading falling(Level level, BlockPos pos, BlockState state, BlockPos belowPos, BlockState below, int above, int maxDepth) {
		List<BlockPos> column = new ArrayList<>();
		Map<String, Integer> counts = new LinkedHashMap<>();
		BlockPos.MutableBlockPos p = pos.mutable();
		int minY = level.getMinY();
		BlockState cur = state;
		// walk down through the stack of falling blocks
		while (isGravity(cur) && column.size() < maxDepth) {
			column.add(p.immutable());
			counts.merge(name(cur), 1, Integer::sum);
			p.move(Direction.DOWN);
			if (p.getY() < minY) {
				break;
			}
			cur = level.getBlockState(p);
		}
		int total = column.size() + above;
		String colName = composition(counts);
		BlockPos bottom = column.getLast();
		BlockPos under = bottom.below();

		if (under.getY() < minY) {
			return new Reading(pos, state, Kind.FALLING, belowPos, below, Status.WARNING, "Bottom of the world: nothing under it",
				colName + " down to the void", null, null, above, null, null, column);
		}
		if (isGravity(cur)) {
			// hit maxDepth while still in falling blocks
			return new Reading(pos, state, Kind.FALLING, belowPos, below, Status.ON_FALLING, "Resting on another falling block",
				colName + " (column deeper than " + maxDepth + ")", null, null, above, null, null, column);
		}

		if (!FallingBlock.isFree(cur)) {
			// the column ends on something solid
			String colText = (column.size() > 1 || above > 0 ? colName : "1x " + name(state)) + " on " + name(cur) + " at " + at(under);
			if (above > 0) {
				colText += "  (" + total + " tall incl. " + above + " above)";
			}
			if (column.size() == 1) {
				return new Reading(pos, state, Kind.FALLING, belowPos, below, Status.SUPPORTED, "Supported by " + name(below),
					colText, null, null, above, under, null, column);
			}
			return new Reading(pos, state, Kind.FALLING, belowPos, below, Status.ON_FALLING, "Resting on another falling block",
				colText, null, null, above, under, null, column);
		}

		// there is a gap under the bottom falling block: find how deep it goes and where things would land
		BlockPos.MutableBlockPos g = under.mutable();
		int gap = 0;
		BlockState land = cur;
		while (g.getY() >= minY && gap < maxDepth) {
			land = level.getBlockState(g);
			if (!FallingBlock.isFree(land)) {
				break;
			}
			gap++;
			g.move(Direction.DOWN);
		}
		String gapWhat = name(cur);
		String gapText = "Gap: " + gapWhat + " at " + at(under) + (gap > 1 ? " (" + gap + " deep)" : "");
		String landText;
		BlockPos landPos = null;
		if (g.getY() < minY) {
			landText = "would fall into the void";
		} else if (gap >= maxDepth) {
			landText = "drop is deeper than " + maxDepth;
		} else {
			landPos = g.immutable();
			landText = "would land on " + name(land) + " at " + at(landPos);
		}
		String colText = (column.size() > 1 || above > 0 ? colName : "1x " + name(state)) + " over " + gapWhat + ", " + landText;
		if (column.size() == 1) {
			return new Reading(pos, state, Kind.FALLING, belowPos, below, Status.WILL_FALL,
				"Will fall if updated (" + name(below) + " below)", colText, gapText, null, above, landPos, under, column);
		}
		return new Reading(pos, state, Kind.FALLING, belowPos, below, Status.WILL_FALL,
			"Will fall if updated (gap lower in the column)", colText, gapText, null, above, landPos, under, column);
	}

	private static Reading scaffolding(Level level, BlockPos pos, BlockState state, BlockPos belowPos, BlockState below, int above, int maxDepth) {
		int dist = state.hasProperty(ScaffoldingBlock.DISTANCE) ? state.getValue(ScaffoldingBlock.DISTANCE) : 0;
		// follow the scaffolding pole down to whatever it stands on
		BlockPos.MutableBlockPos p = belowPos.mutable();
		int n = 1;
		BlockState cur = below;
		List<BlockPos> column = new ArrayList<>();
		column.add(pos);
		while (cur.getBlock() instanceof ScaffoldingBlock && n < maxDepth && p.getY() > level.getMinY()) {
			column.add(p.immutable());
			n++;
			p.move(Direction.DOWN);
			cur = level.getBlockState(p);
		}
		String colText = n + "x Scaffolding " + (FallingBlock.isFree(cur) ? "over " : "on ") + name(cur) + " at " + at(p);
		String extra = "Distance " + dist + "/" + ScaffoldingBlock.STABILITY_MAX_DISTANCE + " (falls at 7)";
		BlockPos support = FallingBlock.isFree(cur) ? null : p.immutable();
		if (dist >= ScaffoldingBlock.STABILITY_MAX_DISTANCE) {
			return new Reading(pos, state, Kind.SCAFFOLDING, belowPos, below, Status.WILL_FALL, "Will fall: too far from support (7/7)",
				colText, null, extra, above, support, belowPos, column);
		}
		if (dist == 0) {
			return new Reading(pos, state, Kind.SCAFFOLDING, belowPos, below, Status.SUPPORTED, "Supported from below",
				colText, null, extra, above, support, null, column);
		}
		return new Reading(pos, state, Kind.SCAFFOLDING, belowPos, below, Status.ON_FALLING,
			"Held up sideways by scaffolding (" + (7 - dist) + " more allowed)", colText, null, extra, above, support, null, column);
	}

	private static Reading hanging(Level level, BlockPos pos, BlockState state, BlockPos belowPos, BlockState below, int above, int maxDepth) {
		Block block = state.getBlock();
		BlockPos.MutableBlockPos p = pos.mutable();
		List<BlockPos> column = new ArrayList<>();
		BlockState cur = state;
		while (cur.is(block) && cur.getValue(SpeleothemBlock.TIP_DIRECTION) == Direction.DOWN && column.size() < maxDepth && p.getY() < level.getMaxY()) {
			column.add(p.immutable());
			p.move(Direction.UP);
			cur = level.getBlockState(p);
		}
		BlockPos anchor = p.immutable();
		boolean held = cur.isFaceSturdy(level, anchor, Direction.DOWN);
		String colText = column.size() + "x " + name(state) + " hanging from " + name(cur) + " at " + at(anchor);
		String extra = "Hanging spike: needs a solid block above, not below";
		if (held) {
			return new Reading(pos, state, Kind.HANGING_SPIKE, belowPos, below, Status.SUPPORTED, "Held by " + name(cur) + " above",
				colText, null, extra, 0, anchor, null, column);
		}
		return new Reading(pos, state, Kind.HANGING_SPIKE, belowPos, below, Status.WILL_FALL, "Will fall: nothing solid above it",
			colText, null, extra, 0, null, anchor, column);
	}

	private static Reading standing(Level level, BlockPos pos, BlockState state, BlockPos belowPos, BlockState below, int above) {
		Block block = state.getBlock();
		BlockPos.MutableBlockPos p = belowPos.mutable();
		List<BlockPos> column = new ArrayList<>();
		column.add(pos);
		BlockState cur = below;
		while (cur.is(block) && cur.getValue(SpeleothemBlock.TIP_DIRECTION) == Direction.UP && column.size() < 64 && p.getY() > level.getMinY()) {
			column.add(p.immutable());
			p.move(Direction.DOWN);
			cur = level.getBlockState(p);
		}
		BlockPos base = p.immutable();
		boolean held = cur.isFaceSturdy(level, base, Direction.UP);
		String colText = column.size() + "x " + name(state) + " standing on " + name(cur) + " at " + at(base);
		String extra = "Standing spike: breaks (doesn't fall) if the floor goes";
		if (held) {
			return new Reading(pos, state, Kind.STANDING_SPIKE, belowPos, below, Status.SUPPORTED, "Supported by " + name(cur),
				colText, null, extra, above, base, null, column);
		}
		return new Reading(pos, state, Kind.STANDING_SPIKE, belowPos, below, Status.WILL_FALL, "Will break if updated: no solid floor",
			colText, null, extra, above, null, base, column);
	}

	private static Reading plain(Level level, BlockPos pos, BlockState state, BlockPos belowPos, BlockState below, int above) {
		String extra = null;
		if (above > 0) {
			BlockState top = level.getBlockState(pos.above());
			extra = "Holding up " + above + "x falling block" + (above > 1 ? "s" : "") + " (" + name(top) + "...)";
		}
		return new Reading(pos, state, Kind.NONE, belowPos, below, Status.NOT_GRAVITY, "Not affected by gravity",
			null, null, extra, above, above > 0 ? pos : null, null, List.of());
	}
}
