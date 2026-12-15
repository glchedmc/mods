package dev.glchd.chunkloader.client;

import dev.glchd.chunkloader.Ops;
import dev.glchd.chunkloader.net.Payloads;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * How the menu talks to the world that keeps the chunks:
 * LOCAL = singleplayer or a LAN world you host (direct call, no packets at all);
 * REMOTE = a server that announced it runs Chunk Loader (two small packets);
 * NONE = any other server: nothing is ever sent.
 */
public final class Link {
	public enum Mode {LOCAL, REMOTE, NONE}

	/** Test hook only. */
	public static volatile @Nullable Mode testOverride;
	/** Packets this client has sent to a server (stays 0 on servers without the mod). */
	public static volatile int packetsSent;
	public static volatile Payloads.@Nullable State state;
	/** Bumped on every state update so screens know to rebuild. */
	public static volatile int version;

	private Link() {
	}

	public static Mode mode() {
		Mode o = testOverride;
		if (o != null) {
			return o;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return Mode.NONE;
		}
		if (mc.getSingleplayerServer() != null) {
			return Mode.LOCAL;
		}
		if (mc.getConnection() != null && ClientPlayNetworking.canSend(Payloads.Action.TYPE)) {
			return Mode.REMOTE;
		}
		return Mode.NONE;
	}

	public static void receive(Payloads.State s) {
		state = s;
		version++;
	}

	public static void reset() {
		state = null;
		version++;
	}

	public static void refresh() {
		act(Ops.REFRESH, 0, 0, 0);
	}

	public static void act(int op, int radius, int x, int z) {
		Minecraft mc = Minecraft.getInstance();
		Mode m = mode();
		if (m == Mode.LOCAL && mc.player != null) {
			MinecraftServer server = mc.getSingleplayerServer();
			if (server == null) {
				return;
			}
			UUID id = mc.player.getUUID();
			server.execute(() -> {
				ServerPlayer sp = server.getPlayerList().getPlayer(id);
				if (sp != null) {
					Payloads.State st = Ops.apply(sp, op, radius, x, z, true);
					mc.execute(() -> receive(st));
				}
			});
		} else if (m == Mode.REMOTE) {
			packetsSent++;
			ClientPlayNetworking.send(new Payloads.Action(op, radius, x, z));
		}
	}
}
