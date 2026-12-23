package dev.glchd.holidaymusic.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.glchd.holidaymusic.core.HolidaySongs;
import dev.glchd.holidaymusic.core.MusicConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class HolidayMusicClient implements ClientModInitializer {
	public static final String MOD_ID = "holiday_music_player";
	public static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Holiday Music Player");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	@Override
	public void onInitializeClient() {
		MusicConfigStore.load();
		MusicPlayer.seq();
		// Unbound by default so it never clashes with another mod.
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.holiday_music_player.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new HolidayMusicScreen(null));
				}
			}
			try {
				MusicPlayer.tick(mc);
			} catch (Throwable t) {
				LOGGER.debug("Music tick failed: {}", t.toString());
			}
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), HolidayMusicHud::render);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			for (String name : new String[]{"holidaymusic", "hmusic"}) {
				dispatcher.register(ClientCommands.literal(name)
					.executes(c -> open())
					.then(ClientCommands.literal("play").executes(c -> {
						MusicPlayer.play();
						say(MusicPlayer.status());
						return 1;
					}))
					.then(ClientCommands.literal("pause").executes(c -> {
						MusicPlayer.pause();
						say(MusicPlayer.status());
						return 1;
					}))
					.then(ClientCommands.literal("stop").executes(c -> {
						MusicPlayer.stop();
						say("Stopped");
						return 1;
					}))
					.then(ClientCommands.literal("next").executes(c -> {
						MusicPlayer.next();
						MusicPlayer.play();
						say(MusicPlayer.status());
						return 1;
					}))
					.then(ClientCommands.literal("prev").executes(c -> {
						MusicPlayer.prev();
						MusicPlayer.play();
						say(MusicPlayer.status());
						return 1;
					}))
					.then(ClientCommands.literal("vol").then(ClientCommands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
						int v = IntegerArgumentType.getInteger(c, "percent");
						MusicConfigStore.get().volume = v;
						MusicConfigStore.save();
						say("Volume " + v + "%");
						return 1;
					})))
					.then(ClientCommands.literal("song").then(ClientCommands.argument("number", IntegerArgumentType.integer(1, HolidaySongs.count())).executes(c -> {
						int n = IntegerArgumentType.getInteger(c, "number");
						MusicPlayer.song(n - 1);
						say(MusicPlayer.status());
						return 1;
					}))));
			}
		});
		LOGGER.info("Holiday Music Player ready: /holidaymusic or /hmusic, Mod Hub, Mod Menu.");
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new HolidayMusicScreen(null)));
		return 1;
	}

	static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Holiday Music] " + msg));
		}
	}
}
