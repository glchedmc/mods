package mc.glched.clearskies;

import net.fabricmc.api.ModInitializer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ClearSkies implements ModInitializer {
	public static final String MOD_ID = "clear-skies";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ClearSkiesConfig.load();
		LOGGER.info("[clear-skies] {}", ClearSkiesConfig.world() ? "weather is disabled; skies stay clear" : "world weather allowed by config");
	}
}
