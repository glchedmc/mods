package dev.glchd.pearlkey;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

/** config/pearl-key.json */
public final class PearlConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static PearlConfig instance = new PearlConfig();

	public boolean enabled = true;
	/** if no pearl is in the hotbar, swap one in from the main inventory (normal inventory click) and swap it back */
	public boolean pullFromInventory = true;
	/** false = one throw per press; true = keep throwing while the key is held (as fast as the pearl cooldown allows) */
	public boolean holdToRepeat = false;
	/** show a small action bar message when no pearl is found or the pearl is on cooldown */
	public boolean showMessages = true;

	// ---- HUD
	public boolean showHud = false;
	public boolean hudShowIcon = true;
	public boolean hudShowCooldown = true;
	public boolean hudHideWhenEmpty = false;
	public boolean hudBackground = true;
	/** top-left position as a fraction of the free screen space */
	public double hudX = 0.5, hudY = 0.86;
	public double hudScale = 1.0;
	public int hudColor = 0xFFE8E8F0;
	public int hudCooldownColor = 0xFFFFD24A;

	public static PearlConfig get() {
		return instance;
	}

	private void normalize() {
		hudX = clamp(hudX, 0, 1, 0.5);
		hudY = clamp(hudY, 0, 1, 0.86);
		hudScale = clamp(hudScale, 0.5, 3.0, 1.0);
		hudColor |= 0xFF000000;
		hudCooldownColor |= 0xFF000000;
	}

	private static double clamp(double v, double lo, double hi, double def) {
		if (Double.isNaN(v)) {
			return def;
		}
		return Math.max(lo, Math.min(hi, v));
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("pearl-key.json");
	}

	public static synchronized void load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				PearlConfig c = GSON.fromJson(Files.readString(f), PearlConfig.class);
				if (c != null) {
					c.normalize();
					instance = c;
				}
			} else {
				instance.normalize();
				save();
			}
		} catch (Exception ignored) {
			// invalid file: keep defaults
		}
	}

	public static synchronized void save() {
		try {
			instance.normalize();
			Path f = file();
			Path tmp = f.resolveSibling("pearl-key.json.tmp");
			Files.writeString(tmp, GSON.toJson(instance));
			try {
				Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (Exception e) {
				Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Exception ignored) {
		}
	}
}
