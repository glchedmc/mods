package mc.glched.sightline;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import mc.glched.sightline.ui.HudPanel;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.platform.InputConstants;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SightLineClient implements ClientModInitializer {
	public static final String MOD_ID = "sight-line";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int HUD_TOP = 8;
	private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath(MOD_ID, "readout");

	static KeyMapping toggleKey;
	static KeyMapping menuKey;
	private static Reading reading = Reading.NONE;

	@Override
	public void onInitializeClient() {
		SightLineConfig.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "hud"));
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.sight-line.toggle",
				InputConstants.Type.KEYBOARD,
				InputConstants.KEY_Y,
				category
		));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.sight-line.menu",
				InputConstants.Type.KEYBOARD,
				InputConstants.KEY_G,
				category
		));

		ClientTickEvents.END_CLIENT_TICK.register(SightLineClient::onEndTick);
		HudElementRegistry.addLast(HUD_ID, SightLineClient::extractHud);
		LOGGER.info("[sight-line] ready");
	}

	private static void onEndTick(Minecraft client) {
		SightLineConfig cfg = SightLineConfig.get();
		if (client.gui.screen() != null) {
			while (toggleKey.consumeClick() || menuKey.consumeClick()) {
				// handled by the open screen
			}
		} else {
			while (toggleKey.consumeClick()) {
				cfg.hudEnabled = !cfg.hudEnabled;
				SightLineConfig.save();
			}
			while (menuKey.consumeClick()) {
				if (client.player != null) {
					client.gui.setScreen(new SightLineScreen(null));
				}
			}
		}

		if (client.level == null || client.player == null) {
			reading = Reading.NONE;
			return;
		}
		if (!cfg.hudEnabled) {
			return;
		}
		reading = trace(client, cfg);
	}

	private static Reading trace(Minecraft client, SightLineConfig cfg) {
		Level level = client.level;
		Entity camera = client.getCameraEntity();
		if (level == null || camera == null) {
			return Reading.NONE;
		}

		int renderChunks = Math.min(client.options.getEffectiveRenderDistance(), cfg.maxRangeChunks);
		double maxRange = renderChunks * 16.0;
		Vec3 start = camera.getEyePosition();
		Vec3 end = start.add(camera.getLookAngle().scale(maxRange));
		ClipContext context = new ClipContext(start, end, ClipContext.Block.OUTLINE, cfg.hitFluids ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE, camera);
		BlockHitResult hit = level.clip(context);

		if (hit.getType() == HitResult.Type.MISS) {
			return Reading.OUT_OF_RANGE;
		}

		BlockPos pos = hit.getBlockPos();
		if (!level.isLoaded(pos)) {
			return Reading.OUT_OF_RANGE;
		}

		BlockState state = level.getBlockState(pos);
		if (state.isAir() && !cfg.hitFluids) {
			return Reading.OUT_OF_RANGE;
		}

		double distance = start.distanceTo(hit.getLocation());
		Component name = state.isAir() ? level.getFluidState(pos).createLegacyBlock().getBlock().getName() : state.getBlock().getName();
		return new Reading(true, false, distance, name, pos);
	}

	private static void extractHud(GuiGraphicsExtractor graphics) { net.minecraft.client.DeltaTracker deltaTracker = graphics.deltaTracker();
		SightLineConfig cfg = SightLineConfig.get();
		if (!cfg.hudEnabled) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.level == null || client.player == null || reading == Reading.NONE) {
			return;
		}

		Font font = client.font;
		List<Component> lines = new ArrayList<>();
		if (reading.outOfRange()) {
			if (!cfg.showOutOfRange) {
				return;
			}
			lines.add(Component.translatable("hud.sight-line.out_of_range"));
		} else {
			if (cfg.showDistance) {
				String distance = String.format(Locale.ROOT, "%." + cfg.decimals + "f", reading.distance());
				lines.add(Component.translatable("hud.sight-line.distance", distance));
			}
			BlockPos pos = reading.pos();
			if (cfg.showBlock && cfg.showCoords) {
				lines.add(Component.translatable("hud.sight-line.target", reading.blockName(), pos.getX(), pos.getY(), pos.getZ()));
			} else if (cfg.showBlock) {
				lines.add(reading.blockName());
			} else if (cfg.showCoords) {
				lines.add(Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()));
			}
		}
		if (lines.isEmpty()) {
			return;
		}

		if (cfg.themedPanel) {
			List<HudPanel.Line> panel = new ArrayList<>();
			for (int i = 0; i < lines.size(); i++) {
				String t = lines.get(i).getString();
				panel.add(i == 0 && lines.size() > 1 ? HudPanel.Line.title(t) : HudPanel.Line.of(t, i == 0 ? 0xFFE8E8F0 : 0xFF8D8DA3));
			}
			int w = HudPanel.width(font, panel);
			int h = HudPanel.height(font, panel);
			int x = (graphics.guiWidth() - w) / 2;
			int y = topFor(cfg, graphics, h);
			HudPanel.draw(graphics, font, x, y, panel, 0xFF000000 | cfg.accentColor, cfg.panelOpacity);
		} else {
			int y = topFor(cfg, graphics, lines.size() * (font.lineHeight + 2));
			for (Component line : lines) {
				drawCentered(graphics, font, line, y);
				y += font.lineHeight + 2;
			}
		}
	}

	private static int topFor(SightLineConfig cfg, GuiGraphicsExtractor g, int h) {
		return switch (cfg.position) {
			case TOP -> HUD_TOP;
			case BELOW_CROSSHAIR -> g.guiHeight() / 2 + 12;
			case BOTTOM -> g.guiHeight() - 62 - h;
		};
	}

	private static void drawCentered(GuiGraphicsExtractor graphics, Font font, Component text, int y) {
		int width = font.width(text);
		int x = (graphics.guiWidth() - width) / 2;
		graphics.textWithBackdrop(font, text, x, y, width, TEXT_COLOR);
	}

	private record Reading(boolean valid, boolean outOfRange, double distance, Component blockName, BlockPos pos) {
		static final Reading NONE = new Reading(false, false, 0.0, Component.empty(), BlockPos.ZERO);
		static final Reading OUT_OF_RANGE = new Reading(true, true, 0.0, Component.empty(), BlockPos.ZERO);
	}
}
