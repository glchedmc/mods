package dev.glchd.laptop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared constants. Laptop is client-only: nothing is installed or needed on the server. */
public final class LaptopMod {
	public static final String MOD_ID = "laptop";
	public static final Logger LOGGER = LoggerFactory.getLogger("Laptop");

	private LaptopMod() {
	}
}
