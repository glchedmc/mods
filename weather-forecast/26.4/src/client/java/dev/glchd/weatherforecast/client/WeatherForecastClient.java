package dev.glchd.weatherforecast.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.weatherforecast.core.Forecast;
import dev.glchd.weatherforecast.core.Forecast.Precip;
import dev.glchd.weatherforecast.core.Forecast.Result;
import dev.glchd.weatherforecast.core.Forecast.Span;
import dev.glchd.weatherforecast.core.Forecast.State;
import dev.glchd.weatherforecast.core.LeadAlert;
import dev.glchd.weatherforecast.core.ServerTracker;
import dev.glchd.weatherforecast.core.WfConfig;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.WeatherData;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WeatherForecastClient implements ClientModInitializer {
	public static final String MOD_ID = "weather_forecast";
	public static final Logger LOGGER = LoggerFactory.getLogger("Weather Forecast");
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
	public static @Nullable KeyMapping OPEN;

	/** Snapshot the HUD draws, rebuilt every client tick. */
	public static final class View {
		public boolean visible;
		public boolean otherDimension;
		public boolean singleplayer;
		public State state = State.CLEAR;
		public Precip precip = Precip.RAIN;
		public String headline = "";
		public String thunderLine = "";
		public String detail = "";
		public boolean rising, falling;
		public int accent;
	}

	public static final View VIEW = new View();
	private static final Map<String, ServerTracker> TRACKERS = new HashMap<>();
	private static final LeadAlert LEAD_START = new LeadAlert();
	private static final LeadAlert LEAD_STOP = new LeadAlert();
	private static @Nullable String currentKey;
	public static int highlightTicks;
	public static int highlightColor = 0xFFFFFF;

	@Override
	public void onInitializeClient() {
		WeatherConfig.load();
		OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.weather_forecast.open", InputConstants.UNKNOWN.getValue(), CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (OPEN.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new WeatherSettingsScreen(null));
				}
			}
			try {
				tick(mc);
			} catch (Exception e) {
				LOGGER.debug("Weather tick failed: {}", e.toString());
			}
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), WeatherHud::render);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> {
			dispatcher.register(ClientCommands.literal("weatherforecast").executes(c -> open()));
			dispatcher.register(ClientCommands.literal("wf").executes(c -> open()));
		});
	}

	private static int open() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> mc.gui.setScreen(new WeatherSettingsScreen(null)));
		return 1;
	}

	private static String serverKey(Minecraft mc) {
		if (mc.hasSingleplayerServer()) {
			IntegratedServer s = mc.getSingleplayerServer();
			return "sp:" + (s == null ? "" : s.getWorldData().getLevelName());
		}
		ServerData sd = mc.getCurrentServer();
		return "mp:" + (sd == null ? "?" : sd.ip);
	}

	static Precip precipAt(Minecraft mc) {
		BlockPos pos = mc.player.blockPosition();
		Biome.Precipitation p = mc.level.getPrecipitationAt(pos);
		return switch (p) {
			case SNOW -> Precip.SNOW;
			case RAIN -> Precip.RAIN;
			default -> Precip.DRY;
		};
	}

	private static void tick(Minecraft mc) {
		WfConfig c = WeatherConfig.get();
		if (highlightTicks > 0) {
			highlightTicks--;
		}
		if (mc.level == null || mc.player == null) {
			VIEW.visible = false;
			if (currentKey != null) {
				currentKey = null;
				LEAD_START.reset();
				LEAD_STOP.reset();
			}
			return;
		}
		if (!c.enabled) {
			VIEW.visible = false;
			return;
		}
		String key = serverKey(mc);
		if (!key.equals(currentKey)) {
			currentKey = key;
			LEAD_START.reset();
			LEAD_STOP.reset();
		}
		View v = VIEW;
		v.otherDimension = !mc.level.canHaveWeather();
		v.precip = v.otherDimension ? Precip.DRY : precipAt(mc);
		IntegratedServer sp = mc.getSingleplayerServer();
		v.singleplayer = sp != null;
		String alert = null;
		int alertColor = c.accentColor;
		if (sp != null) {
			ServerLevel ow = sp.overworld();
			WeatherData wd = sp.getWeatherData();
			boolean runs = ow.getGameRules().get(GameRules.ADVANCE_WEATHER);
			Result r = Forecast.singleplayer(wd.getClearWeatherTime(), wd.getRainTime(), wd.getThunderTime(), wd.isRaining(), wd.isThundering(), runs);
			v.state = r.state;
			boolean raining = r.state != State.CLEAR;
			if (r.cyclePaused) {
				v.headline = raining ? "Weather cycle paused (raining)" : "Weather cycle paused (clear)";
				v.thunderLine = "";
			} else {
				v.headline = Forecast.headline(v.precip, raining, r.precip);
				v.thunderLine = thunderLine(r.state, r.thunder);
			}
			v.detail = "Singleplayer - exact";
			v.rising = v.falling = false;
			int lead = c.warningTicks();
			if (r.precip.exact) {
				boolean fire = raining ? LEAD_STOP.check(1, r.precip.ticks, lead) : LEAD_START.check(0, r.precip.ticks, lead);
				if (fire) {
					String w = Forecast.precipWord(v.precip);
					alert = v.precip == Precip.DRY
						? (raining ? "The storm ends" : "A storm starts") + " in about " + Forecast.fmtTicks(r.precip.ticks) + " (dry biome here)"
						: w + (raining ? " stops" : " starts") + " in about " + Forecast.fmtTicks(r.precip.ticks);
					alertColor = raining ? c.accentColor : colorFor(c, v.precip, r.state);
				}
			}
		} else {
			ServerTracker tr = TRACKERS.computeIfAbsent(key, k -> new ServerTracker());
			ServerTracker.Alert a = tr.tick(mc.level.getRainLevel(1.0f), mc.level.getThunderLevel(1.0f));
			v.state = tr.state;
			v.rising = tr.rainRising;
			v.falling = tr.rainFalling;
			boolean raining = tr.state != State.CLEAR;
			String now = switch (tr.state) {
				case CLEAR -> "Clear";
				case RAIN -> Forecast.precipWord(v.precip) == "Storm" ? "Storm (dry here)" : Forecast.precipWord(v.precip) + "ing";
				case THUNDER -> "Thunderstorm";
			};
			if (v.rising) {
				now = Forecast.precipWord(v.precip).equals("Storm") ? "Storm starting" : Forecast.precipWord(v.precip) + " starting";
			} else if (v.falling) {
				now = "Clearing up";
			}
			v.headline = now + " for " + Forecast.fmtElapsed(tr.stateTicks);
			Span rem = Forecast.mpRemaining(tr.state, tr.stateTicks);
			String verb = raining ? "ends" : Forecast.precipWord(v.precip).toLowerCase(java.util.Locale.ROOT) + " starts";
			if (v.precip == Precip.DRY && !raining) {
				verb = "storm starts";
			}
			v.detail = rem.maxTicks <= 0 ? "Est. any moment now (server)" : "Est. " + verb + " in " + Forecast.fmtTicks(rem.minTicks) + " - " + Forecast.fmtTicks(rem.maxTicks);
			v.thunderLine = "";
			String kind = Forecast.precipWord(v.precip);
			switch (a) {
				case RAIN_STARTING -> {
					alert = v.precip == Precip.DRY ? "A storm is starting (dry biome here)" : kind + " is starting";
					alertColor = colorFor(c, v.precip, State.RAIN);
				}
				case THUNDER_STARTING -> {
					alert = "A thunderstorm is starting";
					alertColor = c.thunderColor;
				}
				case CLEARING -> alert = raining || true ? "The weather is clearing up" : "";
				case THUNDER_ENDING -> alert = "The thunderstorm is ending";
				default -> {
				}
			}
		}
		if (v.otherDimension) {
			v.headline = "No weather in this dimension";
			v.thunderLine = "";
			v.detail = mc.level.dimension().identifier().getPath().replace('_', ' ');
			alert = null;
		}
		if (!v.otherDimension && v.state == State.THUNDER) {
			v.accent = c.thunderColor;
		} else if (!v.otherDimension && (v.state == State.RAIN || v.rising)) {
			v.accent = colorFor(c, v.precip, v.state);
		} else {
			v.accent = c.accentColor;
		}
		if (alert != null && c.alerts) {
			highlightTicks = c.alertHighlight ? 100 : 0;
			highlightColor = alertColor;
			if (c.alertChat) {
				mc.player.sendSystemMessage(Component.literal("[Weather Forecast] " + alert));
			}
			if (c.alertSound) {
				Ver.ui(Ver.sfx("block.note_block.pling"), 1.4f, 0.8f);
			}
		}
		v.visible = true;
	}

	private static int colorFor(WfConfig c, Precip p, State s) {
		if (s == State.THUNDER) {
			return c.thunderColor;
		}
		return p == Precip.SNOW ? c.snowColor : c.rainColor;
	}

	private static String thunderLine(State state, Span thunder) {
		if (!thunder.known) {
			return "";
		}
		return state == State.THUNDER ? "Thunderstorm ends in " + Forecast.fmtSpan(thunder) : "Thunderstorm in " + Forecast.fmtSpan(thunder);
	}
}
