package dev.glchd.donutpay;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Turns a Donut SMP chat or system line into a payer and an amount.
 * Default wording (from live Donut SMP receipts): {@code Steve paid you $ 1.5K}
 */
public final class PaymentParser {
	/**
	 * Group 1 is the player name, group 2 is the compact amount.
	 * Allows an optional space after the dollar sign, commas, decimals and K/M/B/T suffixes.
	 */
	public static final String DEFAULT_PATTERN =
		"^([A-Za-z0-9_]{1,32}) paid you \\$\\s*([0-9][0-9,]*(?:\\.[0-9]+)?\\s*[KMBTkmbt]?)$";

	private PaymentParser() {
	}

	public static Pattern compile(String pattern) {
		try {
			Pattern p = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
			if (p.matcher("").groupCount() < 2) {
				DonutPayMod.LOGGER.warn("Payment pattern needs two capture groups (player, amount); falling back to default");
				return Pattern.compile(DEFAULT_PATTERN, Pattern.CASE_INSENSITIVE);
			}
			return p;
		} catch (Exception e) {
			DonutPayMod.LOGGER.warn("Invalid payment pattern, using default: {}", e.toString());
			return Pattern.compile(DEFAULT_PATTERN, Pattern.CASE_INSENSITIVE);
		}
	}

	public record Hit(String player, long amount) {
	}

	public static @Nullable Hit parse(String raw, Pattern pattern) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String text = raw.replace('\u00A0', ' ').replace('\u202F', ' ').strip();
		// Colour codes sometimes survive as section signs if a pack rewrites chat
		text = text.replaceAll("\u00A7.", "");
		Hit hit = match(text, pattern);
		if (hit != null) {
			return hit;
		}
		String collapsed = text.replaceAll(" +", " ");
		if (!collapsed.equals(text)) {
			return match(collapsed, pattern);
		}
		return null;
	}

	private static @Nullable Hit match(String text, Pattern pattern) {
		Matcher m = pattern.matcher(text);
		if (!m.matches()) {
			return null;
		}
		if (m.groupCount() < 2) {
			return null;
		}
		String player = m.group(1);
		String amountRaw = m.group(2);
		if (player == null || amountRaw == null) {
			return null;
		}
		player = player.trim();
		if (player.isEmpty() || player.length() > 32) {
			return null;
		}
		long amount = Money.parse(amountRaw);
		if (amount <= 0) {
			return null;
		}
		return new Hit(player, amount);
	}
}
