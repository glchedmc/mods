package dev.glchd.fullchunkrender;

import dev.glchd.fullchunkrender.ui.ThemedScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class FcrScreen extends ThemedScreen {
	public FcrScreen(@Nullable Screen parent) {
		super("Full Chunk Render", parent);
	}

	@Override
	protected String subtitle() {
		return "every section down to Y -64, no pop-in (not x-ray)";
	}

	@Override
	protected void build() {
		FcrConfig c = FcrConfig.get();
		boolean sodium = FullChunkRender.sodiumLoaded();
		master(() -> c.enabled, v -> c.enabled = v, "Master switch: off = the game builds chunks its normal way");

		var ug = section("UNDERGROUND & CAVES");
		toggle(ug, "Always build underground sections", () -> c.buildHidden, v -> c.buildHidden = v,
			"Build caves and deepslate in the background before you see them. Hidden ones are still not drawn, so walls stay solid");
		segmented(ug, "Build hidden", new String[]{"Below Y 0", "Everything"}, () -> c.hiddenScope, v -> c.hiddenScope = v,
			"Below Y 0 = just the deepslate layer. Everything = also caves above Y 0");
		slider(ug, "Builds per frame", 4, 256, 4, () -> c.buildsPerFrame, v -> c.buildsPerFrame = (int) v, "",
			"How fast hidden sections are built. Higher = ready sooner, more CPU while it catches up");
		toggle(ug, "Rebuild missing sections", () -> c.repairMissing, v -> c.repairMissing = v,
			"Every half second, re-queue any section that should have a mesh but does not (no holes)");
		toggle(ug, "Build nearby sections instantly", () -> c.instantNearby, v -> c.instantNearby = v,
			sodium ? "Sodium: blocks you dig or place are rebuilt the same frame" : "Vanilla Chunk Builder = Fully Blocking: sections near you rebuild the same frame when you dig");
		toggle(ug, "Full world height", () -> c.fullHeight, v -> c.fullHeight = v,
			sodium ? "Sodium skips sections more than your render distance above or below you; this removes that limit"
				: "Vanilla has no vertical limit, so this only matters with Sodium");
		info(ug, "Renderer", () -> (sodium ? "Sodium" : "Vanilla") + "  ·  " + NearbySetting.describe());

		var sp = section("SINGLEPLAYER PRE-LOAD");
		toggle(sp, "Pre-load all chunks in render distance", () -> c.preload, v -> c.preload = v,
			"Your own world only: the built-in server loads and generates every chunk in range right away. Does nothing on servers");
		slider(sp, "Extra ring", 0, 8, 1, () -> c.preloadMargin, v -> c.preloadMargin = (int) v, " chunks", "Also load this many chunks past your render distance, so walking is seamless");
		toggle(sp, "Fast chunk sending", () -> c.fastSend, v -> c.fastSend = v, "Your own world only: the built-in server sends chunks at the max rate");
		info(sp, "Pre-load", () -> !Preload.active(Minecraft.getInstance()) ? (Minecraft.getInstance().getSingleplayerServer() == null ? "off (not in singleplayer)" : "off")
			: Preload.ready + " / " + Preload.total + " chunks ready (radius " + Preload.radius + ")");

		var st = section("STATUS");
		toggle(st, "Show status overlay", () -> c.status, v -> c.status = v, "Small card: sections built vs waiting in render distance");
		info(st, "Built", () -> Stats.built + " / " + Stats.total + " sections (" + Stats.pct(Stats.built, Stats.total) + ")");
		info(st, "Below Y 0", () -> Stats.deepBuilt + " / " + Stats.deepTotal + " (" + Stats.pct(Stats.deepBuilt, Stats.deepTotal) + ")");
		info(st, "Background builds", () -> Stats.extraBuilds + " started  ·  " + Stats.repaired + " repaired");
		slider(st, "Position X", 0, 1000, 2, () -> c.statusX, v -> c.statusX = (int) v, " px", null);
		slider(st, "Position Y", 0, 600, 2, () -> c.statusY, v -> c.statusY = (int) v, " px", null);
		slider(st, "Scale", 50, 300, 10, () -> c.statusScale, v -> c.statusScale = (int) v, " %", null);
		buttons(st, new String[]{"Rebuild all chunks"}, new Runnable[]{() -> Minecraft.getInstance().levelExtractor.allChanged()},
			new String[]{"Throw away every mesh and build everything again (same as F3+A)"});
		note(st, "Normal visibility rules stay on: hidden sections are built but not drawn, so this is not x-ray.");

		var keys = section("KEYS");
		keyInfo(keys, "Open this menu", FullChunkRender.MENU);
		keyInfo(keys, "Show / hide status", FullChunkRender.STATUS);
		note(keys, "Also in Mod Hub (F8, Fn+F8 on a Mac) and Mod Menu. Set keys in Options > Controls.");
	}

	@Override
	protected void save() {
		FcrConfig.save();
	}

	@Override
	protected String footerLeft() {
		return "F8 Mod Hub   ·   Esc";
	}

	@Override
	protected String footerRight() {
		return Stats.pct(Stats.built, Stats.total) + " built";
	}
}
