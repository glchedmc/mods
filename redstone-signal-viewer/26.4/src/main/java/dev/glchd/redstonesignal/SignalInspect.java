package dev.glchd.redstonesignal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.AABB;

/** Reads client-visible redstone state for a block. */
public final class SignalInspect {
	public record Line(String text, int powerForColor) {
	}

	public record Info(String title, List<Line> lines, int accentPower, boolean interesting) {
	}

	private SignalInspect() {
	}

	public static Info inspect(Level level, BlockPos pos, SignalConfig cfg) {
		if (!level.isLoaded(pos)) {
			return null;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return null;
		}
		String title = state.getBlock().getName().getString();
		List<Line> lines = new ArrayList<>();
		int accent = -1;
		boolean component = false;

		if (state.getBlock() instanceof RedstoneWireBlock || state.hasProperty(RedstoneWireBlock.POWER) && state.getBlock() instanceof RedstoneWireBlock) {
			int power = state.getValue(RedstoneWireBlock.POWER);
			lines.add(new Line("Power  " + power + " / 15", power));
			accent = power;
			component = true;
		}

		if (state.getBlock() instanceof ComparatorBlock) {
			component = true;
			ComparatorMode mode = state.getValue(ComparatorBlock.MODE);
			boolean powered = state.getValue(ComparatorBlock.POWERED);
			int computed = computeComparatorOutput(level, pos, state);
			int stored = -1;
			if (level.getBlockEntity(pos) instanceof ComparatorBlockEntity be) {
				stored = be.getOutputSignal();
			}
			int output = computed >= 0 ? computed : Math.max(0, stored);
			lines.add(new Line("Mode  " + (mode == ComparatorMode.SUBTRACT ? "subtract" : "compare"), -1));
			lines.add(new Line("Output  " + output + " / 15", output));
			lines.add(new Line(powered ? "Powered  on" : "Powered  off", powered ? 15 : 0));
			Direction facing = facingOf(state);
			if (facing != null) {
				lines.add(new Line("Output faces  " + facing.getOpposite().getSerializedName(), -1));
			}
			accent = output;
		} else if (state.getBlock() instanceof RepeaterBlock) {
			component = true;
			int delay = state.getValue(RepeaterBlock.DELAY);
			boolean locked = state.getValue(RepeaterBlock.LOCKED);
			boolean powered = state.getValue(RepeaterBlock.POWERED);
			lines.add(new Line(String.format(Locale.ROOT, "Delay  %d ticks  (%d/4)", delay * 2, delay), -1));
			lines.add(new Line(locked ? "Locked  yes" : "Locked  no", locked ? 15 : -1));
			lines.add(new Line(powered ? "Powered  on" : "Powered  off", powered ? 15 : 0));
			accent = powered ? 15 : 0;
		} else if (state.getBlock() instanceof ObserverBlock) {
			component = true;
			boolean powered = state.getValue(ObserverBlock.POWERED);
			Direction facing = facingOf(state);
			lines.add(new Line(powered ? "Pulsing  on  (15)" : "Idle  off", powered ? 15 : 0));
			if (facing != null) {
				lines.add(new Line("Face  " + facing.getSerializedName(), -1));
			}
			accent = powered ? 15 : 0;
		} else if (state.getBlock() instanceof RedstoneTorchBlock) {
			component = true;
			boolean lit = state.getValue(RedstoneTorchBlock.LIT);
			lines.add(new Line(lit ? "Lit  on  (outputs 15)" : "Unlit  off", lit ? 15 : 0));
			accent = lit ? 15 : 0;
		} else if (isLeverOrButton(state)) {
			component = true;
			boolean on = state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED);
			lines.add(new Line(on ? "On  (outputs 15)" : "Off", on ? 15 : 0));
			accent = on ? 15 : 0;
		}

		if (state.hasProperty(BlockStateProperties.POWER) && !(state.getBlock() instanceof RedstoneWireBlock) && !(state.getBlock() instanceof ComparatorBlock)) {
			int power = state.getValue(BlockStateProperties.POWER);
			if (!hasLineStarting(lines, "Power  ")) {
				lines.add(new Line("Power  " + power + " / 15", power));
			}
			if (accent < 0) {
				accent = power;
			}
			component = true;
		}
		if (state.hasProperty(BlockStateProperties.LIT) && !(state.getBlock() instanceof RedstoneTorchBlock)) {
			boolean lit = state.getValue(BlockStateProperties.LIT);
			if (!hasLineStarting(lines, "Lit  ") && !hasLineStarting(lines, "Unlit")) {
				lines.add(new Line(lit ? "Lit  on" : "Lit  off", lit ? 15 : 0));
			}
			component = true;
		}
		if (state.hasProperty(BlockStateProperties.POWERED)
			&& !(state.getBlock() instanceof ComparatorBlock)
			&& !(state.getBlock() instanceof RepeaterBlock)
			&& !(state.getBlock() instanceof ObserverBlock)
			&& !isLeverOrButton(state)) {
			boolean on = state.getValue(BlockStateProperties.POWERED);
			if (!hasLineStarting(lines, "Powered  ") && !hasLineStarting(lines, "Pulsing  ") && !hasLineStarting(lines, "On  ") && !hasLineStarting(lines, "Off")) {
				lines.add(new Line(on ? "Powered  on" : "Powered  off", on ? 15 : 0));
			}
			component = true;
		}

		int received = level.getBestNeighborSignal(pos);
		int direct = level.getDirectSignalTo(pos);
		if (component || cfg.showReceivedOnAnyBlock && received > 0) {
			lines.add(new Line("Receives  " + received + " / 15", received));
			if (direct > 0 && direct != received) {
				lines.add(new Line("Direct  " + direct + " / 15", direct));
			}
			if (accent < 0) {
				accent = received;
			}
		}

		if (state.hasAnalogOutputSignal()) {
			Direction side = Direction.UP;
			int analog = state.getAnalogOutputSignal(level, pos, side);
			if (!hasLineStarting(lines, "Analog  ")) {
				lines.add(new Line("Analog  " + analog + " / 15", analog));
			}
			component = true;
			if (accent < 0) {
				accent = analog;
			}
		}

		boolean interesting = component || (cfg.showReceivedOnAnyBlock && received > 0);
		if (!interesting || lines.isEmpty()) {
			return null;
		}
		if (accent < 0) {
			accent = 0;
		}
		return new Info(title, lines, accent, interesting);
	}

	public static boolean isDust(BlockState state) {
		return state.getBlock() instanceof RedstoneWireBlock;
	}

	public static int dustPower(BlockState state) {
		return state.getValue(RedstoneWireBlock.POWER);
	}

	private static boolean isLeverOrButton(BlockState state) {
		String key = state.getBlock().getName().getString().toLowerCase(Locale.ROOT);
		// Prefer type checks via class name so wooden/stone/all button types are covered.
		String cls = state.getBlock().getClass().getSimpleName();
		return cls.contains("Lever") || cls.contains("Button") || (state.hasProperty(BlockStateProperties.POWERED) && (key.contains("lever") || key.contains("button")));
	}

	private static boolean hasLineStarting(List<Line> lines, String prefix) {
		for (Line line : lines) {
			if (line.text.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	static Direction facingOf(BlockState state) {
		if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
		}
		if (state.hasProperty(BlockStateProperties.FACING)) {
			return state.getValue(BlockStateProperties.FACING);
		}
		return null;
	}

	/**
	 * Recreates vanilla comparator output from client-visible signals.
	 * Container inventories are only accurate when the client has them (for example a chest you have opened).
	 */
	static int computeComparatorOutput(Level level, BlockPos pos, BlockState state) {
		int input = comparatorInput(level, pos, state);
		if (input <= 0) {
			return 0;
		}
		int side = comparatorSide(level, pos, state);
		if (side > input) {
			return 0;
		}
		ComparatorMode mode = state.getValue(ComparatorBlock.MODE);
		return mode == ComparatorMode.SUBTRACT ? input - side : input;
	}

	private static int comparatorInput(Level level, BlockPos pos, BlockState state) {
		Direction direction = facingOf(state);
		if (direction == null) {
			return 0;
		}
		BlockPos targetPos = pos.relative(direction);
		int result = diodeInput(level, pos, direction);
		BlockState targetState = level.getBlockState(targetPos);
		if (targetState.hasAnalogOutputSignal()) {
			result = targetState.getAnalogOutputSignal(level, targetPos, direction.getOpposite());
		} else if (result < 15 && targetState.isRedstoneConductor(level, targetPos)) {
			BlockPos behind = targetPos.relative(direction);
			BlockState behindState = level.getBlockState(behind);
			ItemFrame itemFrame = findItemFrame(level, direction, behind);
			int extra = Math.max(
				itemFrame == null ? Integer.MIN_VALUE : itemFrame.getAnalogOutput(),
				behindState.hasAnalogOutputSignal() ? behindState.getAnalogOutputSignal(level, behind, direction.getOpposite()) : Integer.MIN_VALUE
			);
			if (extra != Integer.MIN_VALUE) {
				result = extra;
			}
		}
		return Math.clamp(result, 0, 15);
	}

	private static int diodeInput(Level level, BlockPos pos, Direction direction) {
		BlockPos targetPos = pos.relative(direction);
		int input = level.getSignal(targetPos, direction);
		if (input >= 15) {
			return input;
		}
		BlockState target = level.getBlockState(targetPos);
		return Math.max(input, target.getBlock() instanceof RedstoneWireBlock ? target.getValue(RedstoneWireBlock.POWER) : 0);
	}

	private static int comparatorSide(Level level, BlockPos pos, BlockState state) {
		Direction direction = facingOf(state);
		if (direction == null) {
			return 0;
		}
		Direction cw = direction.getClockWise();
		Direction ccw = direction.getCounterClockWise();
		return Math.max(
			level.getControlInputSignal(pos.relative(cw), cw, false),
			level.getControlInputSignal(pos.relative(ccw), ccw, false)
		);
	}

	private static ItemFrame findItemFrame(Level level, Direction direction, BlockPos tPos) {
		List<ItemFrame> frames = level.getEntitiesOfClass(
			ItemFrame.class,
			new AABB(tPos.getX(), tPos.getY(), tPos.getZ(), tPos.getX() + 1, tPos.getY() + 1, tPos.getZ() + 1),
			entity -> entity.getDirection() == direction
		);
		return frames.size() == 1 ? frames.get(0) : null;
	}
}
