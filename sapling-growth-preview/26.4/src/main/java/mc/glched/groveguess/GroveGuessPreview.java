package mc.glched.groveguess;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

final class GroveGuessPreview {
	final BlockPos placePos;
	final BlockPos origin; // NW corner for mega trees, otherwise placePos
	final Block plant;
	final TreeShape shape;
	final boolean canGrow;
	final boolean hanging;
	final boolean megaReady;
	final int light;
	final List<String> reasons;
	final String headline;

	GroveGuessPreview(
			BlockPos placePos,
			BlockPos origin,
			Block plant,
			TreeShape shape,
			boolean canGrow,
			boolean hanging,
			boolean megaReady,
			int light,
			List<String> reasons,
			String headline
	) {
		this.placePos = placePos;
		this.origin = origin;
		this.plant = plant;
		this.shape = shape;
		this.canGrow = canGrow;
		this.hanging = hanging;
		this.megaReady = megaReady;
		this.light = light;
		this.reasons = List.copyOf(reasons);
		this.headline = headline;
	}
}
