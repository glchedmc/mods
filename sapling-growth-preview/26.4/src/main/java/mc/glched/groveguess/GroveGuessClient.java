package mc.glched.groveguess;

import java.util.List;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import com.mojang.blaze3d.platform.InputConstants;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GroveGuessClient implements ClientModInitializer {
	public static final String MOD_ID = "grove-guess";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath(MOD_ID, "verdict");
	private static final int TEXT_YES = 0xFF50E65A;
	private static final int TEXT_NO = 0xFFEB463C;
	private static final int TEXT_BODY = 0xFFE8E8E0;
	private static final int BACKDROP = 0xA0101010;

	private static KeyMapping toggleKey;
	static boolean enabled = true;
	private static GroveGuessPreview preview;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "hud"));
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.grove-guess.toggle",
				InputConstants.UNKNOWN.getType(),
				InputConstants.UNKNOWN.getValue(),
				category
		));

		enabled = HubControl.loadEnabled();
		ClientTickEvents.END_CLIENT_TICK.register(GroveGuessClient::onEndTick);
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
			if (enabled && preview != null) {
				GroveGuessRenderer.emit(Minecraft.getInstance(), preview);
			}
		});
		HudElementRegistry.addLast(HUD_ID, GroveGuessClient::extractHud);
		LOGGER.info("[grove-guess] ready");
	}

	private static void onEndTick(Minecraft client) {
		while (toggleKey.consumeClick()) {
			enabled = !enabled;
			HubControl.saveEnabled();
			if (client.player != null) {
				client.player.sendSystemMessage(Component.translatable(
						enabled ? "grove-guess.toggled.on" : "grove-guess.toggled.off"
				).withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY));
			}
		}

		if (!enabled || client.level == null || client.player == null) {
			preview = null;
			return;
		}
		preview = GroveGuessAnalyzer.analyze(client);
	}

	private static void extractHud(GuiGraphicsExtractor graphics) { net.minecraft.client.DeltaTracker deltaTracker = graphics.deltaTracker();
		if (!enabled || preview == null) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null) {
			return;
		}

		Font font = client.font;
		int color = preview.canGrow ? TEXT_YES : TEXT_NO;
		List<String> lines = new java.util.ArrayList<>();
		lines.add(preview.headline);
		for (String reason : preview.reasons) {
			if (lines.size() >= 7) {
				break;
			}
			lines.add(reason);
		}

		int width = 0;
		for (String line : lines) {
			width = Math.max(width, font.width(line));
		}
		int x = 8;
		int y = 8;
		int pad = 4;
		graphics.fill(x - pad, y - pad, x + width + pad, y + lines.size() * font.lineHeight + pad, BACKDROP);
		for (int i = 0; i < lines.size(); i++) {
			int lineColor = i == 0 ? color : TEXT_BODY;
			graphics.text(font, lines.get(i), x, y + i * font.lineHeight, lineColor, true);
		}
	}
}
