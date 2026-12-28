package dev.glchd.replaystudio.social;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** OAuth 1.0a HMAC-SHA1 request signing (used by X when API key/secret + access token/secret are configured). */
public final class OAuth1 {
	private OAuth1() {
	}

	public static String pct(String s) {
		StringBuilder b = new StringBuilder();
		for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
			int c = x & 0xFF;
			if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~') b.append((char) c);
			else b.append('%').append(String.format("%02X", c));
		}
		return b.toString();
	}

	/**
	 * Builds the Authorization header. {@code params} are query + form-urlencoded body params that take part in the signature
	 * (multipart bodies are not included, per the spec).
	 */
	public static String header(String method, String url, Map<String, String> params, String consumerKey, String consumerSecret,
			String token, String tokenSecret, String nonce, String timestamp) {
		TreeMap<String, String> oauth = new TreeMap<>();
		oauth.put("oauth_consumer_key", consumerKey);
		oauth.put("oauth_nonce", nonce);
		oauth.put("oauth_signature_method", "HMAC-SHA1");
		oauth.put("oauth_timestamp", timestamp);
		oauth.put("oauth_version", "1.0");
		if (token != null && !token.isBlank()) oauth.put("oauth_token", token);
		URI u = URI.create(url);
		TreeMap<String, String> all = new TreeMap<>();
		Map<String, String> q = OAuthLoopback.query(u.getRawQuery());
		all.putAll(q);
		if (params != null) all.putAll(params);
		all.putAll(oauth);
		List<String> pairs = new ArrayList<>();
		// sort by encoded key then value
		TreeMap<String, List<String>> enc = new TreeMap<>();
		for (Map.Entry<String, String> e : all.entrySet()) enc.computeIfAbsent(pct(e.getKey()), k -> new ArrayList<>()).add(pct(e.getValue()));
		for (Map.Entry<String, List<String>> e : enc.entrySet()) {
			List<String> vs = e.getValue();
			vs.sort(null);
			for (String v : vs) pairs.add(e.getKey() + "=" + v);
		}
		String base = method.toUpperCase() + "&" + pct(u.getScheme() + "://" + u.getHost() + (u.getPort() > 0 ? ":" + u.getPort() : "") + u.getRawPath())
			+ "&" + pct(String.join("&", pairs));
		String key = pct(consumerSecret) + "&" + pct(tokenSecret == null ? "" : tokenSecret);
		String sig;
		try {
			Mac mac = Mac.getInstance("HmacSHA1");
			mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
			sig = Base64.getEncoder().encodeToString(mac.doFinal(base.getBytes(StandardCharsets.UTF_8)));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
		oauth.put("oauth_signature", sig);
		StringBuilder h = new StringBuilder("OAuth ");
		boolean first = true;
		for (Map.Entry<String, String> e : oauth.entrySet()) {
			if (!first) h.append(", ");
			first = false;
			h.append(pct(e.getKey())).append("=\"").append(pct(e.getValue())).append('"');
		}
		return h.toString();
	}

	public static String header(String method, String url, Map<String, String> params, String ck, String cs, String token, String tokenSecret) {
		return header(method, url, params, ck, cs, token, tokenSecret, OAuthLoopback.randomString(16), Long.toString(System.currentTimeMillis() / 1000));
	}
}
