package dev.glchd.santasleigh.client;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.glchd.santasleigh.core.SleighConfig;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** /santasleigh, /santasleigh fly, /santasleigh toggle. Kept free of static Minecraft state so the self-test can register it. */
public final class SleighCommands {
	private SleighCommands() {
	}

	public static LiteralArgumentBuilder<FabricClientCommandSource> command(String name) {
		return ClientCommands.literal(name)
			.executes(c -> open())
			.then(ClientCommands.literal("fly").executes(c -> {
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> say(SleighRenderer.flyNow(mc)));
				return 1;
			}))
			.then(ClientCommands.literal("toggle").executes(c -> {
				SleighConfig cfg = SleighStore.get();
				cfg.enabled = !cfg.enabled;
				SleighStore.save();
				say("Santa Sleigh Sky: " + (cfg.enabled ? "On" : "Off"));
				return 1;
			}));
	}


	static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new SleighScreen(null)));
		return 1;
	}

	static void say(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Santa Sleigh] " + msg));
		}
	}
}
