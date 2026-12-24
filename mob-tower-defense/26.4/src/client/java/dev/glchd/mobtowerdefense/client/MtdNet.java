package dev.glchd.mobtowerdefense.client;

import dev.glchd.mobtowerdefense.core.MtdProtocol;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/**
 * Transport: ordinary private messages ("/msg Steve ~mtd1~st:Me:g7k2a:5:18:1200:0") that work on any server with no
 * plugin. The other player's mod hides the line from chat and acts on it. Outgoing traffic is throttled so servers never
 * see spam, and incoming lines are only trusted when the server's own whisper prefix names the sender.
 */
public final class MtdNet {
	private static final long MIN_GAP_MS = 1100;
	private static final int MAX_PER_MIN = 30;
	private static final ArrayDeque<String> OUT = new ArrayDeque<>();
	private static final ArrayDeque<Long> SENT = new ArrayDeque<>();
	private static long lastSend;
	private static final ArrayDeque<Long> SEEN = new ArrayDeque<>();

	private MtdNet() {
	}

	public static String me() {
		return Minecraft.getInstance().getUser().getName();
	}

	/** True on a multiplayer server (online play needs other real players). */
	public static boolean online() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && mc.getConnection() != null && !mc.hasSingleplayerServer();
	}

	public static boolean isOnline(String name) {
		Minecraft mc = Minecraft.getInstance();
		return mc.getConnection() != null && mc.getConnection().getPlayerInfoIgnoreCase(name) != null;
	}

	public static List<String> onlineNames() {
		List<String> l = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null) {
			String me = me();
			for (PlayerInfo i : mc.getConnection().getOnlinePlayers()) {
				String n = i.getProfile().name();
				if (!n.equalsIgnoreCase(me) && MtdProtocol.NAME.matcher(n).matches()) {
					l.add(n);
				}
			}
		}
		l.sort(String.CASE_INSENSITIVE_ORDER);
		return l;
	}

	public static boolean send(String to, String type, String game, String... args) {
		if (!online() || !MtdProtocol.NAME.matcher(to).matches() || OUT.size() > 40) {
			return false;
		}
		try {
			OUT.add(MtdProtocol.command(MobTowerDefenseClient.config().whisper(), to, type, me(), game, args));
			return true;
		} catch (IllegalArgumentException e) {
			MobTowerDefenseClient.LOGGER.warn("Mob Tower Defense packet not sent: {}", e.getMessage());
			return false;
		}
	}

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.getConnection() == null) {
			OUT.clear();
			return;
		}
		if (OUT.isEmpty()) {
			return;
		}
		long now = System.currentTimeMillis();
		while (!SENT.isEmpty() && now - SENT.peekFirst() > 60_000) {
			SENT.pollFirst();
		}
		if (now - lastSend < MIN_GAP_MS || SENT.size() >= MAX_PER_MIN) {
			return;
		}
		lastSend = now;
		SENT.addLast(now);
		mc.getConnection().sendCommand(OUT.poll());
	}

	/** Chat hook: false hides the line. Anything carrying the marker is hidden; only real whispers are acted on. */
	public static boolean allow(Component message, boolean playerChat) {
		String line = message.getString();
		if (MtdProtocol.find(line) < 0) {
			return true;
		}
		if (!MobTowerDefenseClient.config().enabled) {
			return true;
		}
		if (playerChat) {
			return false;
		}
		MtdProtocol.Packet p = MtdProtocol.decodeLine(line);
		if (p == null || p.from().equalsIgnoreCase(me()) || !MtdProtocol.prefixNames(line, p.from()) || flooded()) {
			return false;
		}
		try {
			Online.receive(p);
		} catch (RuntimeException e) {
			MobTowerDefenseClient.LOGGER.warn("Bad Mob Tower Defense packet from {}", p.from(), e);
		}
		return false;
	}

	/** Signed player chat hook (vanilla-style servers deliver /msg as msg_command_incoming). */
	public static boolean allowChat(Component message, com.mojang.authlib.@org.jspecify.annotations.Nullable GameProfile sender, net.minecraft.network.chat.ChatType.Bound params) {
		String line = message.getString();
		if (MtdProtocol.find(line) < 0 || !MobTowerDefenseClient.config().enabled) {
			return true;
		}
		if (sender == null || !params.chatType().is(net.minecraft.network.chat.ChatType.MSG_COMMAND_INCOMING)) {
			return false;
		}
		MtdProtocol.Packet p = MtdProtocol.decodeLine(line);
		if (p == null || p.from().equalsIgnoreCase(me()) || !p.from().equalsIgnoreCase(sender.name()) || flooded()) {
			return false;
		}
		try {
			Online.receive(p);
		} catch (RuntimeException e) {
			MobTowerDefenseClient.LOGGER.warn("Bad Mob Tower Defense packet from {}", p.from(), e);
		}
		return false;
	}

	private static boolean flooded() {
		long now = System.currentTimeMillis();
		while (!SEEN.isEmpty() && now - SEEN.peekFirst() > 10_000) {
			SEEN.pollFirst();
		}
		if (SEEN.size() >= 60) {
			return true;
		}
		SEEN.addLast(now);
		return false;
	}
}
