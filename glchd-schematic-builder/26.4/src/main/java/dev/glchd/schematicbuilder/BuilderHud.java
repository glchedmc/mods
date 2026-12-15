package dev.glchd.schematicbuilder;

import dev.glchd.schematicbuilder.ui.HudPanel;
import dev.glchd.schematicbuilder.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Small HUD card: tool mode, corners and box size while holding the tool; progress and "place here" for the placement. */
public final class BuilderHud {
	/** Text of the last drawn HUD (tests). */
	public static List<String> lastLines = new ArrayList<>();

	private BuilderHud() {
	}

	public static List<HudPanel.Line> lines(Minecraft mc) {
		BuilderConfig c = BuilderConfig.get();
		List<HudPanel.Line> lines = new ArrayList<>();
		if (SmartSnap.on && SchematicBuilderMod.placement != null) {
			String sf = SmartSnap.surface;
			lines.add(HudPanel.Line.title("Smart snap · " + (sf.isEmpty() ? "aim at a surface" : sf)));
			lines.add(HudPanel.Line.of("Scroll or [ ] turn  ·  Click locks  ·  " + SchematicBuilderMod.SNAP_KEY.getTranslatedKeyMessage().getString() + " off", Ui.C_SUB));
		}
		if (Wand.holding()) {
			lines.add(HudPanel.Line.title("Schematic tool · " + Wand.mode.label));
			lines.add(HudPanel.Line.of("Corner 1: " + Selection.pos(Selection.c1), 0xFF7DDC9A));
			lines.add(HudPanel.Line.of("Corner 2: " + Selection.pos(Selection.c2), 0xFF4FC3F7));
			lines.add(HudPanel.Line.of("Box: " + Selection.sizeText(), Ui.C_TEXT));
			if (Wand.mode == Wand.Mode.MOVE && SchematicBuilderMod.placement != null) {
				lines.add(HudPanel.Line.of("Placement corner: " + Selection.pos(SchematicBuilderMod.placement.origin()), Ui.C_TEXT));
			}
			if (Wand.mode == Wand.Mode.SWAP) {
				net.minecraft.world.level.block.Block sb = SchematicBuilderMod.swapToBlock();
				lines.add(HudPanel.Line.of("Swap to: " + (sb == null ? "none yet (right-click a block)" : BlockSwaps.name(sb)), 0xFF4FC3F7));
			}
			lines.add(HudPanel.Line.of(Wand.mode.help, Ui.C_SUB));
			lines.add(HudPanel.Line.of("Change mode: Shift + scroll or " + SchematicBuilderMod.TOOL_MODE.getTranslatedKeyMessage().getString(), Ui.C_SUB));
			if (Selection.pending() > 0) {
				lines.add(HudPanel.Line.of("Sending /fill: " + Selection.pending() + " left", Ui.C_WARN));
			}
		}
		Placement p = SchematicBuilderMod.placement;
		if (c.hud && p != null) {
			int total = p.s.solid.length;
			int ok = p.count(Placement.CORRECT);
			int pct = total == 0 ? 100 : (int) Math.floor(ok * 100.0 / total);
			lines.add(HudPanel.Line.title(p.s.name + " · " + pct + "% built" + (p.visible ? "" : " (hidden)")));
			lines.add(HudPanel.Line.of("Missing " + fmt(p.count(Placement.MISSING)) + "   Wrong " + fmt(p.count(Placement.WRONG) + p.count(Placement.WRONG_STATE)), Ui.C_SUB));
			if (!p.swaps.isEmpty() || p.ignoreType) {
				lines.add(HudPanel.Line.of((p.swaps.isEmpty() ? "" : p.swaps.size() + " block swap" + (p.swaps.size() == 1 ? "" : "s") + " on") + (p.ignoreType ? (p.swaps.isEmpty() ? "" : "  ·  ") + "ignoring block type" : ""), 0xFF4FC3F7));
			}
			if (p.layerMode != Placement.LayerMode.ALL) {
				lines.add(HudPanel.Line.of((p.layerMode == Placement.LayerMode.SINGLE ? "Layer " : "Up to layer ") + (p.layer + 1) + " of " + p.s.sy + "  (Y " + (p.origin().getY() + p.layer) + ")", Ui.C_WARN));
			}
			String here = hereText(mc, p);
			if (here != null) {
				lines.add(HudPanel.Line.of(here, 0xFFFFE08A));
			}
		}
		return lines;
	}

	private static String fmt(int n) {
		return String.format("%,d", n);
	}

	/** What the schematic wants where you are looking (the block itself if wrong, else the spot you would place into). */
	private static String hereText(Minecraft mc, Placement p) {
		if (!(mc.hitResult instanceof BlockHitResult bh) || mc.hitResult.getType() != HitResult.Type.BLOCK || mc.level == null) {
			return null;
		}
		BlockPos hit = bh.getBlockPos();
		BlockState want = p.expectedAt(hit);
		if (want != null && !want.isAir() && !p.ignoreType) {
			BlockState have = mc.level.getBlockState(hit);
			byte st = Placement.classify(have, want, BuilderConfig.get().lenientStates);
			if (st == Placement.WRONG) {
				return "Wrong block: should be " + want.getBlock().getName().getString();
			}
			if (st == Placement.WRONG_STATE) {
				return "Turn it: " + want.getBlock().getName().getString() + " " + props(want);
			}
		}
		BlockPos into = hit.relative(bh.getDirection());
		BlockState w2 = p.expectedAt(into);
		if (w2 != null && !w2.isAir() && Placement.classify(mc.level.getBlockState(into), w2, true) == Placement.MISSING) {
			return "Place here: " + w2.getBlock().getName().getString() + " " + props(w2);
		}
		return null;
	}

	private static String props(BlockState st) {
		StringBuilder b = new StringBuilder();
		st.getValues().forEach(v -> {
			String n = v.property().getName();
			if (n.equals("facing") || n.equals("half") || n.equals("type") || n.equals("axis") || n.equals("rotation")) {
				b.append(b.isEmpty() ? "(" : ", ").append(n).append(' ').append(v.valueName());
			}
		});
		return b.isEmpty() ? "" : b.append(')').toString();
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		Minecraft mc = Minecraft.getInstance();
		BuilderConfig c = BuilderConfig.get();
		if (!c.enabled || mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
			lastLines = List.of();
			return;
		}
		List<HudPanel.Line> lines = lines(mc);
		List<String> txt = new ArrayList<>();
		for (HudPanel.Line l : lines) {
			txt.add(l.text());
		}
		lastLines = txt;
		if (lines.isEmpty()) {
			return;
		}
		int w = HudPanel.width(mc.font, lines);
		int h = HudPanel.height(mc.font, lines);
		int x = Math.clamp(c.hudX, 2, Math.max(2, g.guiWidth() - w - 2));
		int y = Math.clamp(c.hudY, 2, Math.max(2, g.guiHeight() - h - 2));
		HudPanel.draw(g, mc.font, x, y, lines, Ui.C_ACCENT, 1.0f);
	}
}
