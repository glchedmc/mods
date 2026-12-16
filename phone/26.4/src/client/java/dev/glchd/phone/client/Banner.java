package dev.glchd.phone.client;

import dev.glchd.phone.client.ui.Ui;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;

/** iPhone-style notification banners: slide down from the top of the screen, stay a few seconds, slide back up. */
public final class Banner {
	private record Item(String title, String body, boolean call, String from) {
	}

	private static final ArrayDeque<Item> QUEUE = new ArrayDeque<>();
	private static Item cur;
	private static long shownAt;
	public static int shown;
	private static final Map<String, PlayerSkin> SKINS = new HashMap<>();

	private Banner()
	{
	}

	public static void push(String title, String body, boolean call) {
		String from = "";
		if (title.equals("Messages")) {
			// "Name: text" or "Group - Name: text"
			int colon = body.indexOf(": ");
			if (colon > 0) {
				String head = body.substring(0, colon);
				int dash = head.lastIndexOf(" - ");
				from = dash >= 0 ? head.substring(dash + 3) : head;
			}
		}
		if (QUEUE.size() < 6) {
			QUEUE.add(new Item(title, body, call, from));
		}
	}

	private static final long IN = 260, OUT = 260;

	private static PlayerSkin skin(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null) {
			PlayerInfo i = mc.getConnection().getPlayerInfoIgnoreCase(name);
			if (i != null) {
				SKINS.put(PhoneData.key(name), i.getSkin());
				return i.getSkin();
			}
		}
		PlayerSkin s = SKINS.get(PhoneData.key(name));
		return s != null ? s : DefaultPlayerSkin.getDefaultSkin();
	}

	public static void draw(GuiGraphicsExtractor g, Font font, int screenW) {
		long now = System.currentTimeMillis();
		if (cur != null && now - shownAt > IN + hold(cur) + OUT) {
			cur = null;
		}
		if (cur == null) {
			cur = QUEUE.poll();
			if (cur == null) {
				return;
			}
			shownAt = now;
			shown++;
		}
		long t = now - shownAt;
		float slide = t < IN ? t / (float) IN : t > IN + hold(cur) ? 1f - (t - IN - hold(cur)) / (float) OUT : 1f;
		slide = Math.max(0f, Math.min(1f, slide));
		float ease = 1f - (1f - slide) * (1f - slide);
		if (!cur.from.isEmpty()) {
			// message banner like the Short: sender's head, name, text
			int w = Math.min(screenW - 12, 210), h = 34;
			int x = (screenW - w) / 2;
			int y = Math.round(-h - 4 + (h + 10) * ease);
			Ui.rrb(g, x, y, w, h, 10, 0xF02C2C2E, 0xFF48484A);
			PlayerFaceExtractor.extractRenderState(g, skin(cur.from), x + 6, y + 6, 22);
			int colon = cur.body.indexOf(": ");
			String head = colon > 0 ? cur.body.substring(0, colon) : cur.from;
			String text = colon > 0 ? cur.body.substring(colon + 2) : cur.body;
			g.text(font, font.plainSubstrByWidth(head, w - 42), x + 34, y + 7, 0xFFFFFFFF, false);
			g.text(font, font.plainSubstrByWidth(text, w - 42), x + 34, y + 19, 0xFFE5E5EA, false);
			return;
		}
		int w = Math.min(screenW - 12, 190), h = 30;
		int x = (screenW - w) / 2;
		int y = Math.round(-h - 4 + (h + 10) * ease);
		Ui.rrb(g, x, y, w, h, 8, 0xF01C1C1E, 0xFF48484A);
		int ic = cur.call ? PhoneScreen.GREEN : cur.title.equals("Messages") ? PhoneScreen.GREEN : PhoneScreen.BLUE;
		Ui.rr(g, x + 5, y + 6, 18, 18, 5, ic);
		g.text(font, cur.call ? "\u260E" : cur.title.equals("Messages") ? "\u2709" : "!", x + 11, y + 11, 0xFFFFFFFF, false);
		g.text(font, font.plainSubstrByWidth(cur.title.toUpperCase(), w - 36), x + 29, y + 6, 0xFF8E8E93, false);
		g.text(font, font.plainSubstrByWidth(cur.body, w - 36), x + 29, y + 17, 0xFFFFFFFF, false);
	}

	private static long hold(Item i) {
		return i.call ? 6000 : 3600;
	}
}
