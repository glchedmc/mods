package dev.glchd.supportpeek;

import dev.glchd.supportpeek.ui.ThemedScreen;
import dev.glchd.supportpeek.ui.Ui;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Block Support Viewer settings, in the Entity ESP style. */
public class SupportPeekScreen extends ThemedScreen {
	public SupportPeekScreen(@Nullable Screen parent) {
		super("Block Support Viewer", parent);
	}

	@Override
	protected String subtitle() {
		return "what holds the block up";
	}

	@Override
	protected void build() {
		SupportConfig c = SupportConfig.get();
		master(() -> c.hudEnabled, v -> c.hudEnabled = v, "Show the panel (" + SupportPeekMod.TOGGLE_HUD.getTranslatedKeyMessage().getString() + ")");

		Section panel = section("PANEL");
		toggle(panel, "Show panel", () -> c.hudEnabled, v -> c.hudEnabled = v, "The info panel next to your crosshair");
		toggle(panel, "Non-gravity blocks too", () -> c.showForNonGravityBlocks, v -> c.showForNonGravityBlocks = v,
			"Also show the panel for stone, logs etc. (then it only lists the block under it)");
		toggle(panel, "Key hint line", () -> c.showKeyHint, v -> c.showKeyHint = v, "The \"[U] tags & blockstate\" reminder when tags are hidden");
		slider(panel, "Background opacity", 20, 100, 5, () -> Math.round(c.panelOpacity * 100), v -> c.panelOpacity = (float) (v / 100.0), " %", null);
		slider(panel, "Offset X", -200, 200, 2, () -> c.panelOffsetX, v -> c.panelOffsetX = (int) v, " px", "Distance right of the crosshair (negative = left side)");
		slider(panel, "Offset Y", -150, 150, 2, () -> c.panelOffsetY, v -> c.panelOffsetY = (int) v, " px", "Distance below the crosshair (negative = above)");

		Section probe = section("SUPPORT CHECK");
		slider(probe, "Column depth", 4, 384, 4, () -> c.maxColumnDepth, v -> c.maxColumnDepth = (int) v, " blocks",
			"How far down a stack of sand / gravel is traced");

		Section tags = section("TAGS & BLOCKSTATE");
		toggle(tags, "Show tags & blockstate", () -> c.showTags, v -> c.showTags = v, "Same as the " + SupportPeekMod.TOGGLE_TAGS.getTranslatedKeyMessage().getString() + " key");
		slider(tags, "Max tags listed", 1, 64, 1, () -> c.maxTags, v -> c.maxTags = (int) v, "", "Extra tags collapse into \"+N more\"");

		Section out = section("OUTLINES");
		toggle(out, "Outlines through walls", () -> c.outlines, v -> c.outlines = v, "Box the supporting block and any hazard");
		toggle(out, "Column outlines", () -> c.columnOutlines, v -> c.columnOutlines = v, "Faint boxes on the rest of a falling-block stack");
		slider(out, "Line width", 0.5, 6, 0.5, () -> c.outlineWidth, v -> c.outlineWidth = (float) v, " px", null);
		color(out, "Support color", () -> c.supportColor, v -> c.supportColor = v & 0xFFFFFF, 0x60F070, "Block holding the stack up");
		color(out, "Hazard color", () -> c.hazardColor, v -> c.hazardColor = v & 0xFFFFFF, 0xFF4A40, "Gap / where the stack would fall");
		color(out, "Column color", () -> c.columnColor, v -> c.columnColor = v & 0xFFFFFF, 0xFFD84A, null);

		Section keys = section("KEYS");
		keyInfo(keys, "Open this menu", SupportPeekMod.OPEN_MENU);
		keyInfo(keys, "Toggle panel", SupportPeekMod.TOGGLE_HUD);
		keyInfo(keys, "Tags & blockstate", SupportPeekMod.TOGGLE_TAGS);
		keyInfo(keys, "Toggle outlines", SupportPeekMod.TOGGLE_OUTLINE);
	}

	@Override
	protected void save() {
		SupportConfig.save();
	}

	@Override
	protected boolean isOpenKey(KeyEvent event) {
		return SupportPeekMod.OPEN_MENU.matches(event);
	}

	@Override
	protected String footerLeft() {
		return SupportPeekMod.OPEN_MENU.getTranslatedKeyMessage().getString() + " close   ·   Esc";
	}

	@Override
	protected String footerRight() {
		SupportProbe.Reading r = SupportPeekMod.reading;
		return r == null ? "aim at a block to test" : "looking at " + SupportProbe.name(r.state());
	}
}
