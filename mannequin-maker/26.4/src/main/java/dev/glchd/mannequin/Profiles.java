package dev.glchd.mannequin;

import com.mojang.authlib.GameProfile;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.ProfileResolver;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.component.ResolvableProfile;

/** Name / UUID parsing and Mojang profile lookup via the game's own resolver. */
public final class Profiles {
	private static final Pattern DASHED = Pattern.compile(
		"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
	private static final Pattern UNDASHED = Pattern.compile("^[0-9a-fA-F]{32}$");

	private Profiles() {
	}

	public static boolean looksLikeUuid(String raw) {
		if (raw == null) {
			return false;
		}
		String s = raw.trim();
		return DASHED.matcher(s).matches() || UNDASHED.matcher(s).matches();
	}

	public static Optional<UUID> parseUuid(String raw) {
		if (raw == null) {
			return Optional.empty();
		}
		String s = raw.trim();
		try {
			if (UNDASHED.matcher(s).matches()) {
				s = s.replaceFirst(
					"(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{12})",
					"$1-$2-$3-$4-$5");
			}
			return Optional.of(UUID.fromString(s));
		} catch (RuntimeException e) {
			return Optional.empty();
		}
	}

	public static boolean looksLikeName(String raw) {
		return raw != null && StringUtil.isValidPlayerName(raw.trim()) && !raw.trim().isEmpty();
	}

	public static String normalize(String raw) {
		return raw == null ? "" : raw.trim();
	}

	/** Resolve on the profile I/O pool, then run the callback on the server thread. */
	public static void resolve(MinecraftServer server, String raw, ResolveCallback callback) {
		String target = normalize(raw);
		server.execute(() -> {
			// hop off the server thread for the network lookup
		});
		net.minecraft.util.Util.nonCriticalIoPool().execute(() -> {
			ProfileResolver resolver = server.services().profileResolver();
			GameProfile resolved = null;
			ResolvableProfile fallback;
			if (looksLikeUuid(target)) {
				UUID id = parseUuid(target).orElse(null);
				fallback = id != null ? ResolvableProfile.createUnresolved(id) : ResolvableProfile.createUnresolved(target);
				if (id != null) {
					resolved = resolver.fetchById(id).orElse(null);
				}
			} else {
				fallback = ResolvableProfile.createUnresolved(target);
				if (looksLikeName(target)) {
					resolved = resolver.fetchByName(target).orElse(null);
				}
			}
			GameProfile finalResolved = resolved;
			ResolvableProfile profile = finalResolved != null
				? ResolvableProfile.createResolved(finalResolved)
				: fallback;
			String display = finalResolved != null && !finalResolved.name().isEmpty()
				? finalResolved.name()
				: (looksLikeUuid(target) ? target : target);
			server.execute(() -> callback.accept(profile, display, finalResolved != null));
		});
	}

	@FunctionalInterface
	public interface ResolveCallback {
		void accept(ResolvableProfile profile, String displayName, boolean fullyResolved);
	}

	public static String suggestPreviewLabel(String raw) {
		String s = normalize(raw);
		if (s.isEmpty()) {
			return "No player yet";
		}
		if (looksLikeUuid(s)) {
			return s.toLowerCase(Locale.ROOT);
		}
		return s;
	}
}
