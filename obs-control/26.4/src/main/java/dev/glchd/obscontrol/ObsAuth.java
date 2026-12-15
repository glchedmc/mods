package dev.glchd.obscontrol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** obs-websocket v5 authentication: base64(sha256(base64(sha256(password + salt)) + challenge)). */
public final class ObsAuth {
	private ObsAuth() {
	}

	public static String authString(String password, String salt, String challenge) {
		String secret = b64(sha256((password + salt).getBytes(StandardCharsets.UTF_8)));
		return b64(sha256((secret + challenge).getBytes(StandardCharsets.UTF_8)));
	}

	private static byte[] sha256(byte[] in) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(in);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static String b64(byte[] in) {
		return Base64.getEncoder().encodeToString(in);
	}

	/** Tiny self-check: java ObsAuth.java prints the auth string for a known input. */
	public static void main(String[] args) {
		System.out.println(authString("supersecretpassword", "lM1GncleQOaCu9lT1yeUZhFYnqhsLLP1G5lAGo3ixaI=", "+IxH4CnCiqpX1rM9scsNynZzbOe4KhDeYcTNS3PDaeY="));
	}
}
