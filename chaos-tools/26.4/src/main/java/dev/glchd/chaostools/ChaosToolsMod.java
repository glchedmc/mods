package dev.glchd.chaostools;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Chaos Tools: eleven data-driven enchantments (JSON in data/chaostools/enchantment) with server-side code hooks. Not client-only. */
public class ChaosToolsMod implements ModInitializer {
	public static final String MOD_ID = "chaostools";
	public static final Logger LOGGER = LoggerFactory.getLogger("Chaos Tools");

	@Override
	public void onInitialize() {
		ChaosConfig.load();
		ModComponents.init();
		MiningHooks.register();
		CombatHooks.register();
		ConsequenceHook.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> Scheduler.tick());
		LOGGER.info("Chaos Tools ready: {} enchantments.", Ench.values().length);
	}
}
