package dev.glchd.sortstorm;

import dev.glchd.sortstorm.ui.Ui;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Small dark text button drawn in the Entity ESP palette. */
public class SortButton extends AbstractWidget {
	public static final int HEIGHT = 12;
	private final Supplier<String> label;
	private final Supplier<Boolean> running;
	private final Runnable onPress;
	/** Highlights the button (used for the active preset). */
	public Supplier<Boolean> selected = () -> false;
	/** Moves the button before each frame (floating column next to the inventory). */
	public java.util.function.@org.jspecify.annotations.Nullable Consumer<SortButton> placer;
	public String id = "";

	public SortButton(int x, int y, int width, boolean playerInventory, Runnable onPress) {
		this(
			x,
			y,
			width,
			() -> SortEngine.isBusy() && SortEngine.isTargetingPlayer() == playerInventory && !SortEngine.isOrganizing() ? "Stop" : "Sort",
			() -> SortEngine.isBusy() && SortEngine.isTargetingPlayer() == playerInventory && !SortEngine.isOrganizing(),
			playerInventory ? "Sort your inventory" : "Sort this container",
			onPress
		);
	}

	public SortButton(int x, int y, int width, Supplier<String> label, Supplier<Boolean> running, String tooltip, Runnable onPress) {
		super(x, y, width, HEIGHT, Component.literal(label.get()));
		this.label = label;
		this.running = running;
		this.onPress = onPress;
		this.setTooltip(Tooltip.create(Component.literal(tooltip)));
	}

	public static int preferredWidth(Font font) {
		return Math.max(font.width("Sort"), font.width("Stop")) + 12;
	}

	public static int widthFor(Font font, String... labels) {
		int w = 0;
		for (String s : labels) {
			w = Math.max(w, font.width(s));
		}
		return w + 12;
	}

	public static SortButton organize(int x, int y, int width, Runnable onPress) {
		return new SortButton(
			x,
			y,
			width,
			() -> SortEngine.isOrganizing() ? "Stop" : "Organize",
			SortEngine::isOrganizing,
			"Organize your inventory using the current preset",
			onPress
		);
	}

	public static SortButton preset(int x, int y, int width, Runnable onPress) {
		return new SortButton(
			x,
			y,
			width,
			() -> SortStormConfig.get().preset.label,
			() -> false,
			"Cycle the organize preset (PvP, Building, Normal, Custom)",
			onPress
		);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) { int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
		if (this.placer != null) {
			this.placer.accept(this);
		}
		boolean runningNow = this.running.get();
		boolean sel = this.selected.get();
		boolean hovered = this.isHighlighted();
		int accent = 0xFF000000 | (SortStormConfig.get().accentColor & 0xFFFFFF);
		int fill = sel ? Ui.mix(Ui.C_CARD, accent, 0.35f) : hovered ? Ui.mix(Ui.C_CARD, 0xFFFFFFFF, 0.08f) : Ui.C_CARD;
		int border = hovered || sel ? accent : Ui.C_CARD_BORDER;
		Ui.rrb(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), 3, fill, border);
		Ui.rr(graphics, this.getX() + 1, this.getY() + 1, 2, this.getHeight() - 2, 1, accent);
		Font font = Minecraft.getInstance().font;
		String text = this.label.get();
		int tx = this.getX() + (this.getWidth() - font.width(text)) / 2 + 1;
		int ty = this.getY() + (this.getHeight() - 8) / 2;
		graphics.text(font, text, tx, ty, runningNow ? Ui.C_WARN : Ui.C_TEXT, false);
		this.handleCursor(graphics);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		this.onPress.run();
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, Component.literal(this.label.get()));
	}
}
