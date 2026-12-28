package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.replaystudio.social.Accounts;
import dev.glchd.replaystudio.social.Publishers;
import dev.glchd.replaystudio.social.SocialConnect;
import dev.glchd.replaystudio.ui.Ui;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Connected Accounts: one tab per platform with credential fields, Connect, Test Connection and Disconnect. */
public class AccountsScreen extends Panel {
	private static final String[] TABS = {"discord", "youtube", "x", "instagram", "tiktok", "twitch", "bluesky", "reddit", "webhook", "mediahost"};
	private static final String[] TAB_LABELS = {"Discord", "YouTube", "X", "Instagram", "TikTok", "Twitch", "Bluesky", "Reddit", "Webhook", "Media Host"};
	private int tab;
	private String focus = "";
	private volatile String status = "";
	private volatile boolean working;
	private final List<Accounts.DiscordChannel> channels = new ArrayList<>(Accounts.discordChannels());
	private int discordEdit;
	private int formScroll, formContent, formTab = -1;

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		formScroll = Math.max(0, formScroll - (int) Math.round(sy * 18));
		return true;
	}

	public AccountsScreen(@Nullable Screen parent) {
		this(parent, "discord");
	}

	public AccountsScreen(@Nullable Screen parent, String platform) {
		super("Connected Accounts", parent);
		for (int i = 0; i < TABS.length; i++) if (TABS[i].equals(platform)) tab = i;
		if (channels.isEmpty()) channels.add(new Accounts.DiscordChannel());
	}

	record Field(String key, String label, String hint, boolean masked) {
	}

	private List<Field> fields(String p) {
		return switch (p) {
			case "youtube" -> List.of(new Field("clientId", "Google OAuth Client ID", "Desktop app client ID", false), new Field("clientSecret", "Client Secret", "optional for desktop apps", true));
			case "x" -> List.of(new Field("clientId", "X OAuth 2.0 Client ID", "for Connect in browser", false), new Field("clientSecret", "X Client Secret", "if confidential client", true),
				new Field("apiKey", "API Key (OAuth 1.0a)", "optional", true), new Field("apiSecret", "API Secret", "optional", true),
				new Field("accessToken", "Access Token", "OAuth 1.0a or 2.0 token", true), new Field("accessTokenSecret", "Access Token Secret", "OAuth 1.0a only", true));
			case "instagram" -> List.of(new Field("clientId", "Meta / Instagram App ID", "", false), new Field("clientSecret", "App Secret", "", true),
				new Field("accessToken", "Access Token", "filled by Connect, or paste", true), new Field("igUserId", "Instagram User ID", "professional account id", false));
			case "tiktok" -> List.of(new Field("clientId", "TikTok Client Key", "", false), new Field("clientSecret", "TikTok Client Secret", "", true));
			case "twitch" -> List.of(new Field("clientId", "Twitch Client ID", "", false), new Field("clientSecret", "Twitch Client Secret", "optional with PKCE", true));
			case "bluesky" -> List.of(new Field("handle", "Handle", "you.bsky.social", false), new Field("appPassword", "App Password", "Settings > App Passwords", true),
				new Field("service", "PDS service", "https://bsky.social", false));
			case "reddit" -> List.of(new Field("clientId", "Reddit App Client ID", "installed app", false), new Field("subreddit", "Default subreddit", "Minecraft", false));
			case "webhook" -> List.of(new Field("url", "Webhook URL", "https://...", false), new Field("token", "Bearer token", "optional", true),
				new Field("headers", "Extra headers", "Name: value (one per line)", false), new Field("format", "Format", "multipart or json", false));
			case "mediahost" -> List.of(new Field("mode", "Mode", "imgur, put (presigned S3/R2) or custom", false), new Field("url", "Upload / presigned URL", "", false),
				new Field("publicBase", "Public URL base (presigned)", "https://cdn.example.com", false), new Field("clientId", "Imgur Client ID", "", false),
				new Field("token", "Bearer token (custom)", "", true));
			default -> List.of();
		};
	}

	private String help(String p) {
		return switch (p) {
			case "discord" -> "Paste a channel Webhook URL (Channel settings > Integrations > Webhooks), or a Bot Token + Channel ID. Add several channels/servers.";
			case "bluesky" -> "Works right away: enter your handle and an app password. No developer app needed.";
			case "webhook" -> "Any service that accepts an HTTP POST: Zapier, Make, n8n, Upload-Post, Buffer bridges or your own server. Sends the file + metadata JSON.";
			case "mediahost" -> "Instagram (and TikTok photo posts) download media from a public HTTPS URL. Pick a host that gives your file one.";
			case "reddit" -> "Create an 'installed app' at reddit.com/prefs/apps with redirect http://127.0.0.1 (loopback). Posts go to your default subreddit.";
			case "twitch" -> "Clips and stream markers only work while you're live. The post is also announced in your channel chat.";
			default -> "Create a developer app on the platform, add the loopback redirect http://127.0.0.1:<port>/callback, paste the client ID, then click Connect. Your browser opens to sign in.";
		};
	}

	private void runAsync(String what, java.util.concurrent.Callable<String> task) {
		if (working) return;
		working = true;
		status = what;
		Thread t = new Thread(() -> {
			try {
				status = task.call();
			} catch (Throwable e) {
				status = "Error: " + (e.getMessage() == null ? e.toString() : e.getMessage());
			} finally {
				working = false;
			}
		}, "Replay Studio social connect");
		t.setDaemon(true);
		t.start();
	}

	private void saveDiscord() {
		Accounts.setDiscordChannels(channels);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		g.fill(0, 0, width, height, 0xE0060609);
		int pw = Math.min(width - 12, 560), ph = Math.min(height - 8, 330);
		int px = (width - pw) / 2, py = (height - ph) / 2;
		Ui.rrb(g, px, py, pw, ph, 8, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		g.text(font, Component.literal("Connected Accounts").withStyle(ChatFormatting.BOLD), px + 12, py + 8, Ui.C_TEXT, false);
		if (pw >= 300) label(g, "shared with Saturn", px + 120, py + 8, Ui.C_SUB);
		button(g, px + pw - 20, py + 5, 14, 14, "x", false, true, this::onClose, "Close (Esc)");

		int tx = px + 8, ty = py + 24, tw = pw < 380 ? 74 : 84;
		int tabStep = Math.max(13, Math.min(19, (ph - 30) / TABS.length));
		int tabH = Math.min(17, tabStep - 2);
		for (int i = 0; i < TABS.length; i++) {
			final int ti = i;
			boolean conn = !TABS[i].equals("mediahost") && Accounts.connected(TABS[i]);
			button(g, tx, ty + i * tabStep, tw, tabH, TAB_LABELS[i], tab == i, true, () -> {
				tab = ti;
				focus = "";
				status = "";
			}, conn ? "Connected" : "Not connected");
			if (!TABS[i].equals("mediahost")) {
				int dy0 = ty + i * tabStep + tabH / 2 - 2;
				if (conn) Ui.rr(g, tx + tw - 8, dy0, 4, 4, 2, Ui.C_GOOD);
				else {
					Ui.rr(g, tx + tw - 8, dy0, 4, 4, 2, tab == i ? 0xFFBFD3FF : 0xFF55556A);
				}
			}
		}
		int lx = tx + tw + 10, w = px + pw - 10 - lx, y = ty;
		String p = TABS[tab];
		int formTop = ty - 2, formBottom = py + ph - 44;
		if (formTab != tab) {
			formTab = tab;
			formScroll = 0;
		}
		formScroll = Math.max(0, Math.min(formScroll, Math.max(0, formContent - (formBottom - formTop))));
		g.enableScissor(lx - 2, formTop, px + pw - 1, formBottom);
		clip(lx - 2, formTop, px + pw - 1, formBottom);
		y -= formScroll;
		int formStart = y;
		// connection status card header
		if (!p.equals("mediahost")) {
			boolean conn = Accounts.connected(p);
			String badge = conn ? "Connected" : "Not connected";
			int bw0 = font.width(badge) + 14;
			Ui.rrb(g, lx + w - bw0, y - 2, bw0, 12, 5, conn ? 0xFF16301F : 0xFF2A2416, conn ? Ui.C_GOOD : Ui.C_WARN);
			label(g, badge, lx + w - bw0 + 7, y, conn ? Ui.C_GOOD : Ui.C_WARN);
		}
		for (String line : wrap(help(p), w)) {
			label(g, line, lx, y, Ui.C_SUB);
			y += 10;
		}
		y += 4;
		if (p.equals("discord")) {
			y = drawDiscord(g, lx, y, w);
		} else {
			if (p.equals("instagram")) {
				boolean ig = Accounts.s("instagram", "loginType").equals("instagram");
				button(g, lx, y, 120, 15, ig ? "Login: Instagram" : "Login: Facebook Page", false, true, () -> {
					Accounts.set("instagram", "loginType", ig ? "facebook" : "instagram");
					Accounts.save();
				}, "Switch between Instagram Login and Facebook Login for Business");
				y += 19;
			}
			for (Field f : fields(p)) {
				label(g, f.label, lx, y, Ui.C_TEXT);
				y += 10;
				String v = Accounts.s(p, f.key);
				String shown = f.masked && !v.isEmpty() && !focus.equals(f.key) ? "•".repeat(Math.min(24, v.length())) : v;
				boolean foc = focus.equals(f.key);
				Ui.rrb(g, lx, y, w, 15, 5, 0xFF10131C, foc ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
				String txt = shown.isEmpty() && !foc ? f.hint : shown + (foc && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
				label(g, clipText(txt, w - 8), lx + 4, y + 4, shown.isEmpty() && !foc ? Ui.C_SUB : Ui.C_TEXT);
				Hit h = hit(lx, y, w, 15);
				if (h != null) h.left = () -> focus = f.key;
				y += 19;
			}
		}
		formContent = y - formStart + 4;
		g.disableScissor();
		clip(0, 0, width, height);
		int formView = formBottom - formTop;
		if (formContent > formView) {
			int knobH = Math.max(12, formView * formView / formContent);
			int knobY = formTop + (formView - knobH) * formScroll / Math.max(1, formContent - formView);
			Ui.rr(g, px + pw - 5, formTop, 3, formView, 1, Ui.C_TRACK);
			Ui.rr(g, px + pw - 5, knobY, 3, knobH, 1, Ui.C_ACCENT);
		}
		g.fill(lx, formBottom + 1, lx + w, formBottom + 2, Ui.C_CARD_BORDER);

		int by = py + ph - 40;
		int bw = (w - 8) / 3;
		boolean oauth = p.equals("youtube") || p.equals("x") || p.equals("instagram") || p.equals("tiktok") || p.equals("twitch") || p.equals("reddit");
		button(g, lx, by, bw, 17, oauth ? "Connect" : "Save & Check", true, !working, () -> {
			if (p.equals("discord")) saveDiscord();
			Accounts.save();
			runAsync(oauth ? "Waiting for browser sign-in..." : "Checking...", () -> SocialConnect.connect(p));
		}, oauth ? "Opens your browser to sign in (OAuth loopback on 127.0.0.1)" : "Save and verify");
		button(g, lx + bw + 4, by, bw, 17, "Test Connection", false, !working && !p.equals("mediahost"), () -> {
			if (p.equals("discord")) saveDiscord();
			Accounts.save();
			runAsync("Testing...", () -> Publishers.get(p).test());
		}, null);
		button(g, lx + (bw + 4) * 2, by, bw, 17, "Disconnect", false, !working, () -> {
			Accounts.disconnect(p);
			if (p.equals("discord")) {
				channels.clear();
				channels.add(new Accounts.DiscordChannel());
			}
			status = "Disconnected " + TAB_LABELS[tab];
		}, "Removes the saved credentials for this platform");
		int sy = py + ph - 18;
		if (!status.isEmpty()) label(g, clipText(status, w), lx, sy, status.startsWith("Error") ? Ui.C_BAD : status.startsWith("OK") ? Ui.C_GOOD : Ui.C_WARN);
		if (status.isEmpty()) label(g, clipText(Accounts.file().toString(), pw - 20), px + 10, sy, 0xFF55556A);
	}

	private int drawDiscord(GuiGraphicsExtractor g, int lx, int y, int w) {
		discordEdit = Math.max(0, Math.min(discordEdit, channels.size() - 1));
		int cx = lx;
		for (int i = 0; i < channels.size(); i++) {
			final int ii = i;
			String n = channels.get(i).name;
			int cw = Math.min(w - 46, Math.max(40, font.width(n) + 10));
			if (cx + cw > lx + w - 43 && cx > lx) {
				cx = lx;
				y += 17;
			}
			button(g, cx, y, cw, 14, n, i == discordEdit, true, () -> discordEdit = ii, null);
			cx += cw + 3;
		}
		if (cx + 40 > lx + w && cx > lx) {
			cx = lx;
			y += 17;
		}
		button(g, cx, y, 40, 14, "+ Add", false, true, () -> {
			Accounts.DiscordChannel c = new Accounts.DiscordChannel();
			c.name = "Channel " + (channels.size() + 1);
			channels.add(c);
			discordEdit = channels.size() - 1;
		}, "Add another Discord channel or server");
		y += 18;
		Accounts.DiscordChannel c = channels.get(discordEdit);
		String[][] fs = {{"name", "Name"}, {"webhookUrl", "Webhook URL"}, {"botToken", "Bot Token"}, {"channelId", "Channel ID"}};
		for (String[] f : fs) {
			label(g, f[1], lx, y, Ui.C_TEXT);
			y += 10;
			String key = "d:" + f[0];
			String v = switch (f[0]) {
				case "name" -> c.name;
				case "webhookUrl" -> c.webhookUrl;
				case "botToken" -> c.botToken;
				default -> c.channelId;
			};
			boolean foc = focus.equals(key);
			boolean masked = f[0].equals("botToken") || f[0].equals("webhookUrl");
			String shown = masked && !v.isEmpty() && !foc ? "•".repeat(Math.min(24, v.length())) : v;
			Ui.rrb(g, lx, y, w, 15, 5, 0xFF10131C, foc ? Ui.C_ACCENT : Ui.C_CARD_BORDER);
			label(g, clipText(shown + (foc && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : ""), w - 8), lx + 4, y + 4, Ui.C_TEXT);
			Hit h = hit(lx, y, w, 15);
			if (h != null) h.left = () -> focus = key;
			y += 19;
		}
		button(g, lx, y, 90, 14, "Remove channel", false, channels.size() > 0, () -> {
			channels.remove(discordEdit);
			if (channels.isEmpty()) channels.add(new Accounts.DiscordChannel());
			discordEdit = 0;
			saveDiscord();
		}, null);
		return y + 18;
	}

	private void setDiscordField(String f, String v) {
		Accounts.DiscordChannel c = channels.get(discordEdit);
		switch (f) {
			case "name" -> c.name = v;
			case "webhookUrl" -> c.webhookUrl = v;
			case "botToken" -> c.botToken = v;
			default -> c.channelId = v;
		}
	}

	private String getDiscordField(String f) {
		Accounts.DiscordChannel c = channels.get(discordEdit);
		return switch (f) {
			case "name" -> c.name;
			case "webhookUrl" -> c.webhookUrl;
			case "botToken" -> c.botToken;
			default -> c.channelId;
		};
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int k = event.key();
		if (k == InputConstants.KEY_ESCAPE) {
			if (!focus.isEmpty()) {
				focus = "";
				return true;
			}
			onClose();
			return true;
		}
		if (!focus.isEmpty() && k == InputConstants.KEY_BACKSPACE) {
			String cur = current();
			if (!cur.isEmpty()) setCurrent(cur.substring(0, cur.offsetByCodePoints(cur.length(), -1)));
			return true;
		}
		if (!focus.isEmpty() && (k == InputConstants.KEY_RETURN || k == InputConstants.KEY_TAB)) {
			focus = "";
			return true;
		}
		return super.keyPressed(event);
	}

	private String current() {
		if (focus.startsWith("d:")) return getDiscordField(focus.substring(2));
		return Accounts.s(TABS[tab], focus);
	}

	private void setCurrent(String v) {
		if (focus.startsWith("d:")) setDiscordField(focus.substring(2), v);
		else Accounts.set(TABS[tab], focus, v);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (focus.isEmpty()) return super.charTyped(event);
		int cp = event.codepoint();
		if (cp >= 32 && current().length() < 500) setCurrent(current() + new String(Character.toChars(cp)));
		return true;
	}

	@Override
	public void onClose() {
		saveDiscord();
		Accounts.save();
		super.onClose();
	}
}
