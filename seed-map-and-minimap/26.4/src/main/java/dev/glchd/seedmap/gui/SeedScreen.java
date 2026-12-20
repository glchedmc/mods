package dev.glchd.seedmap.gui;

import dev.glchd.seedmap.config.SeedMapConfig;
import dev.glchd.seedmap.map.MapWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.jspecify.annotations.Nullable;

/** Enter the world seed: it makes the map render unexplored terrain from vanilla's own worldgen. */
public class SeedScreen extends Screen {
	private final @Nullable Screen parent;
	private EditBox seedBox;
	private String preset;
	private boolean standalone;
	private String message = "";

	public SeedScreen(@Nullable Screen parent) {
		super(Component.literal("World seed"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Minecraft mc = Minecraft.getInstance();
		MapWorld world = MapWorld.current();
		preset = world.settings.preset != null ? world.settings.preset : SeedMapConfig.get().defaultWorldPreset;
		standalone = world.settings.forceStandalone;
		int cx = width / 2;
		int y0 = Math.max(24, height / 2 - 95);
		seedBox = new EditBox(font, cx - 110, y0 + 34, 220, 20, Component.literal("Seed"));
		seedBox.setMaxLength(64);
		seedBox.setHint(Component.literal("Seed (number or text, like world creation)"));
		if (world.settings.seedText != null) {
			seedBox.setValue(world.settings.seedText);
		} else if (world.effectiveSeed() != null) {
			seedBox.setValue(Long.toString(world.effectiveSeed()));
		}
		addRenderableWidget(seedBox);
		setInitialFocus(seedBox);
		addRenderableWidget(CycleButton.<String>builder(s -> Component.literal(switch (s) {
			case "large_biomes" -> "Large Biomes";
			case "amplified" -> "Amplified";
			default -> "Default";
		}), preset).withValues("normal", "large_biomes", "amplified").create(cx - 110, y0 + 60, 220, 20, Component.literal("World type"), (b, v) -> preset = v));
		if (world.singleplayer) {
			addRenderableWidget(Checkbox.builder(Component.literal("Ignore this world's generator (use vanilla defaults)"), font).pos(cx - 110, y0 + 86)
				.selected(standalone).onValueChange((cb, v) -> standalone = v).build());
		}
		addRenderableWidget(Button.builder(Component.literal("Apply"), b -> apply(false)).bounds(cx - 110, y0 + 112, 108, 20).build());
		Button reset = addRenderableWidget(Button.builder(Component.literal(world.singleplayer ? "Use world's own seed" : "Clear seed"), b -> apply(true))
			.bounds(cx + 2, y0 + 112, 108, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(cx - 110, y0 + 136, 220, 20).build());
	}

	private void apply(boolean clear) {
		MapWorld world = MapWorld.current();
		String text = clear ? "" : seedBox.getValue();
		if (!clear && !text.isBlank() && WorldOptions.parseSeed(text.trim()).isEmpty()) {
			message = "Could not read that seed";
			return;
		}
		world.setSeed(text, preset, standalone);
		message = clear ? "Seed cleared" : "Seed applied - the map is rendering...";
		if (clear && world.effectiveSeed() != null) {
			seedBox.setValue(Long.toString(world.effectiveSeed()));
		} else if (clear) {
			seedBox.setValue("");
		}
		world.seed.prepare(Minecraft.getInstance().level.dimension().identifier().toString());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
		super.extractRenderState(g);
		MapWorld world = MapWorld.current();
		int cx = width / 2;
		int y0 = Math.max(24, height / 2 - 95);
		String dim = Minecraft.getInstance().level.dimension().identifier().toString();
		g.centeredText(font, title, cx, y0 - 4, 0xFFFFFFFF);
		g.centeredText(font, world.singleplayer ? "Singleplayer: filled in from your world; override only if you want to." : "Multiplayer: type the server's seed (op: /seed).", cx, y0 + 10, 0xFFAAAAAA);
		g.centeredText(font, "Runs vanilla's own world generator locally - nothing is sent to any server.", cx, y0 + 21, 0xFF888888);
		int y = y0 + 162;
		if (world.seed.hasSeed()) {
			String src = (!world.singleplayer || world.seed.standalone()) ? "built-in vanilla generator (" + world.seed.preset() + ")" : "this world's own generator";
			g.centeredText(font, "Active seed " + world.seed.seed() + " via " + src, cx, y, 0xFF9BE59B);
			String note = world.seed.dimensionNote(dim);
			g.centeredText(font, "Tiles cached: " + world.seed.cachedTiles(dim) + "   generating: " + world.seed.busy() + (note.isEmpty() ? "" : "   " + note), cx, y + 11, 0xFFCCCCCC);
		} else {
			g.centeredText(font, "No seed set", cx, y, 0xFFE5C07B);
		}
		if (world.seed.error() != null) {
			g.centeredText(font, world.seed.error(), cx, y + 22, 0xFFFF6666);
		}
		if (!message.isEmpty()) {
			g.centeredText(font, message, cx, y + 33, 0xFFFFFFFF);
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
