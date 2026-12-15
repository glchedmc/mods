package dev.glchd.supportpeek;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.block.state.BlockState;
import dev.glchd.supportpeek.ui.HudPanel;

/** The info panel next to the crosshair. */
public final class SupportHud {
	private static final int TITLE = 0xFFFFFFFF;
	private static final int TEXT = 0xFFE8E8F0;
	private static final int MUTED = 0xFF8D8DA3;
	private static final int GREEN = 0xFF6EF07A;
	private static final int RED = 0xFFFF5A50;
	private static final int YELLOW = 0xFFFFD84A;
	private static final int ORANGE = 0xFFFFA040;
	private static final int TAG = 0xFF8FC8FF;
	private static final int PROP = 0xFFC9A6FF;
	private static final int MAX_LINE = 260;

	/** Tags that matter most for "will it fall / what is it" go first. */
	private static final Set<String> RELEVANT = Set.of(
		"minecraft:sand", "minecraft:concrete_powders", "minecraft:anvil", "minecraft:dragon_immune", "minecraft:wither_immune",
		"minecraft:replaceable", "minecraft:replaceable_by_trees", "minecraft:fire", "minecraft:base_stone_overworld",
		"minecraft:base_stone_nether", "minecraft:dirt", "minecraft:mineable/shovel", "minecraft:mineable/pickaxe",
		"minecraft:mineable/axe", "minecraft:mineable/hoe", "minecraft:climbable", "minecraft:dripstone_replaceable_blocks",
		"minecraft:camel_sand_step_sound_blocks", "minecraft:bamboo_plantable_on", "minecraft:enderman_holdable");

	private record Line(String text, int color) {
	}

	private SupportHud() {
	}

	public static int statusColor(SupportProbe.Status s) {
		return switch (s) {
			case SUPPORTED -> GREEN;
			case WILL_FALL -> RED;
			case ON_FALLING -> YELLOW;
			case WARNING -> ORANGE;
			case NOT_GRAVITY -> MUTED;
		};
	}

	public static void render(GuiGraphicsExtractor g) { net.minecraft.client.DeltaTracker delta = g.deltaTracker();
		SupportConfig cfg = SupportConfig.get();
		SupportProbe.Reading r = SupportPeekMod.reading;
		Minecraft mc = Minecraft.getInstance();
		if (!cfg.hudEnabled || r == null || mc.level == null || mc.player == null || mc.gui.screen() != null) {
			return;
		}
		if (r.kind() == SupportProbe.Kind.NONE && !cfg.showForNonGravityBlocks) {
			return;
		}
		Font font = mc.font;
		List<Line> lines = new ArrayList<>();
		boolean gravity = r.kind() != SupportProbe.Kind.NONE;
		lines.add(new Line(SupportProbe.name(r.state()) + "  " + r.pos().getX() + ", " + r.pos().getY() + ", " + r.pos().getZ(), TITLE));
		lines.add(new Line(gravity ? "Gravity: " + gravityLabel(r.kind()) : "Gravity: no", gravity ? ORANGE : MUTED));
		lines.add(new Line("Below: " + SupportProbe.name(r.below()) + belowNote(r.below()), TEXT));
		lines.add(new Line(r.statusText(), statusColor(r.status())));
		if (r.columnText() != null) {
			lines.add(new Line("Column: " + r.columnText(), TEXT));
		}
		if (r.gapText() != null) {
			lines.add(new Line(r.gapText(), RED));
		}
		if (r.extraText() != null) {
			lines.add(new Line(r.extraText(), r.kind() == SupportProbe.Kind.NONE ? YELLOW : MUTED));
		}
		if (gravity && r.aboveCount() > 0 && r.kind() == SupportProbe.Kind.FALLING) {
			lines.add(new Line(r.aboveCount() + " more falling block" + (r.aboveCount() > 1 ? "s" : "") + " stacked on top", MUTED));
		}
		if (cfg.showTags) {
			addTags(lines, r.state(), cfg.maxTags);
		} else if (cfg.showKeyHint) {
			lines.add(new Line("[" + SupportPeekMod.TOGGLE_TAGS.getTranslatedKeyMessage().getString() + "] tags & blockstate", MUTED));
		}

		// wrap long lines
		List<Line> wrapped = new ArrayList<>();
		for (Line l : lines) {
			if (font.width(l.text()) <= MAX_LINE) {
				wrapped.add(l);
				continue;
			}
			String rest = l.text();
			boolean first = true;
			while (!rest.isEmpty()) {
				String prefix = first ? "" : "  ";
				int cut = rest.length();
				while (cut > 1 && font.width(prefix + rest.substring(0, cut)) > MAX_LINE) {
					int sp = rest.lastIndexOf(' ', cut - 1);
					cut = sp > 0 ? sp : cut - 1;
				}
				wrapped.add(new Line(prefix + rest.substring(0, cut).stripTrailing(), l.color()));
				rest = rest.substring(cut).stripLeading();
				first = false;
			}
		}

		List<HudPanel.Line> panel = new ArrayList<>();
		for (int i = 0; i < wrapped.size(); i++) {
			Line l = wrapped.get(i);
			panel.add(i == 0 ? HudPanel.Line.title(l.text()) : HudPanel.Line.of(l.text(), l.color()));
		}
		int boxW = HudPanel.width(font, panel);
		int boxH = HudPanel.height(font, panel);
		int x = g.guiWidth() / 2 + cfg.panelOffsetX;
		int y = g.guiHeight() / 2 + cfg.panelOffsetY;
		if (cfg.panelOffsetX < 0) {
			x -= boxW;
		}
		x = Math.max(2, Math.min(x, g.guiWidth() - 2 - boxW));
		y = Math.max(2, Math.min(y, g.guiHeight() - 2 - boxH));
		g.nextStratum();
		HudPanel.draw(g, font, x, y, panel, statusColor(r.status()), cfg.panelOpacity);
	}

	private static String gravityLabel(SupportProbe.Kind k) {
		return switch (k) {
			case FALLING -> "yes (falls when unsupported)";
			case SCAFFOLDING -> "scaffolding (distance rule)";
			case HANGING_SPIKE -> "hanging spike (falls)";
			case STANDING_SPIKE -> "standing spike (breaks)";
			case NONE -> "no";
		};
	}

	private static String belowNote(BlockState below) {
		if (below.isAir()) {
			return " (empty)";
		}
		if (SupportProbe.isGravity(below)) {
			return " (falling block)";
		}
		if (below.liquid()) {
			return " (liquid)";
		}
		if (net.minecraft.world.level.block.FallingBlock.isFree(below)) {
			return " (replaceable)";
		}
		return "";
	}

	private static void addTags(List<Line> lines, BlockState state, int max) {
		List<String> tags = new ArrayList<>(state.typeHolder().tags().map(t -> t.location().toString()).toList());
		tags.sort(Comparator.<String>comparingInt(t -> RELEVANT.contains(t) ? 0 : 1).thenComparing(t -> t));
		if (tags.isEmpty()) {
			lines.add(new Line("Tags: none", MUTED));
		} else {
			lines.add(new Line("Tags (" + tags.size() + "):", TAG));
			int shown = Math.min(max, tags.size());
			for (int i = 0; i < shown; i++) {
				lines.add(new Line("  #" + tags.get(i), TAG));
			}
			if (tags.size() > shown) {
				lines.add(new Line("  +" + (tags.size() - shown) + " more", MUTED));
			}
		}
		List<String> props = state.getValues().map(Object::toString).toList();
		if (props.isEmpty()) {
			lines.add(new Line("Blockstate: (no properties)", MUTED));
		} else {
			lines.add(new Line("Blockstate:", PROP));
			for (String p : props) {
				lines.add(new Line("  " + p, PROP));
			}
		}
	}
}
