package dev.glchd.phone;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared constants. Phone is client-only: nothing is installed or needed on the server. */
public final class PhoneMod {
	public static final String MOD_ID = "phone";
	public static final Logger LOGGER = LoggerFactory.getLogger("Phone");

	private PhoneMod() {
	}
}
