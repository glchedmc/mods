package dev.glchd.supportpeek.test;

import dev.glchd.supportpeek.SupportProbe;
import dev.glchd.supportpeek.SupportProbe.Reading;
import dev.glchd.supportpeek.SupportProbe.Status;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-side checks of Block Support Viewer's block-support probe: sand/gravel columns,
 * floating sand, scaffolding, and ordinary blocks.
 */
public class SupportPeekGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("SupportPeekTest");

	private static Reading probe(GameTestHelper helper, BlockPos relative) {
		BlockPos abs = helper.absolutePos(relative);
		return SupportProbe.probe(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), 32);
	}

	private static void expect(GameTestHelper helper, BlockPos relative, Status status, String detail) {
		Reading r = probe(helper, relative);
		LOG.info("[test] {} at {} -> {} / {}", detail, relative, r.status(), r.statusText());
		if (r.status() != status) {
			helper.fail(detail + ": expected " + status + " but got " + r.status() + " (" + r.statusText() + ")");
			return;
		}
	}

	@GameTest(setupTicks = 2, maxTicks = 40)
	public void sandAndGravelColumns(GameTestHelper helper) {
		// Floor of stone at y=1
		BlockPos stone = new BlockPos(1, 1, 1);
		helper.setBlock(stone, Blocks.STONE);
		BlockPos sandOnStone = stone.above();
		helper.setBlock(sandOnStone, Blocks.SAND);
		expect(helper, sandOnStone, Status.SUPPORTED, "sand sitting on stone");

		// Two gravel on stone: top should be ON_FALLING, bottom SUPPORTED
		BlockPos stone2 = new BlockPos(3, 1, 1);
		helper.setBlock(stone2, Blocks.STONE);
		helper.setBlock(stone2.above(), Blocks.GRAVEL);
		helper.setBlock(stone2.above(2), Blocks.GRAVEL);
		expect(helper, stone2.above(2), Status.ON_FALLING, "top gravel resting on more gravel");
		expect(helper, stone2.above(), Status.SUPPORTED, "bottom gravel on stone");

		// Floating sand over air (gap down to the structure floor / air)
		BlockPos airSand = new BlockPos(5, 4, 1);
		helper.setBlock(airSand, Blocks.SAND);
		helper.setBlock(airSand.below(), Blocks.AIR);
		helper.setBlock(airSand.below(2), Blocks.AIR);
		expect(helper, airSand, Status.WILL_FALL, "floating sand over air");

		// Plain stone is not gravity-affected
		expect(helper, stone, Status.NOT_GRAVITY, "stone is not a falling block");

		// Scaffolding at distance 7 should be marked as will-fall
		BlockPos scaf = new BlockPos(1, 2, 3);
		BlockState unstable = Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, ScaffoldingBlock.STABILITY_MAX_DISTANCE);
		helper.setBlock(scaf, unstable);
		Reading sc = probe(helper, scaf);
		LOG.info("[test] scaffolding dist 7 -> {} / {}", sc.status(), sc.statusText());
		if (sc.status() != Status.WILL_FALL) {
			helper.fail("scaffolding at distance 7 should WILL_FALL, got " + sc.status() + " (" + sc.statusText() + ")");
			return;
		}

		LOG.info("[test] all Block Support Viewer probe checks passed");
		helper.succeed();
	}
}
