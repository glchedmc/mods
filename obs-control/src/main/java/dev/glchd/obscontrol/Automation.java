package dev.glchd.obscontrol;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.DeathScreen;

/** Scene rules, auto start/stop recording, and hiding Minecraft's HUD while recording. Game thread; sends go through the I/O thread. */
public final class Automation {
	private static boolean wasInLevel;
	private static boolean launchChecked;
	private static boolean joinPending;
	private static long joinPendingUntil;
	private static boolean hudHiddenByUs;
	private static volatile String lastApplied;
	private static String candidate;
	private static int candidateTicks;

	private Automation() {
	}

	/** Called on the I/O thread each time OBS (re)connects: scene rules get applied again. */
	static void onConnected() {
		lastApplied = null;
	}

	public static Situation situation(Minecraft mc) {
		return applicable(mc).get(0);
	}

	/** Situations that currently hold, most important first. The first one with a scene set wins. */
	private static List<Situation> applicable(Minecraft mc) {
		List<Situation> l = new ArrayList<>();
		if (mc.level == null || mc.player == null) {
			l.add(Situation.MENU);
			return l;
		}
		Object screen = mc.gui.screen();
		if (mc.player.isDeadOrDying() || screen instanceof DeathScreen) {
			l.add(Situation.DEAD);
		}
		if (screen instanceof PauseScreen) {
			l.add(Situation.PAUSED);
		}
		if (screen instanceof AbstractContainerScreen<?>) {
			l.add(Situation.INVENTORY);
		}
		String dim = mc.level.dimension().identifier().getPath();
		if (dim.equals("the_nether")) {
			l.add(Situation.NETHER);
		} else if (dim.equals("the_end")) {
			l.add(Situation.END);
		}
		l.add(Situation.WORLD);
		return l;
	}

	public static void tick(Minecraft mc) {
		ObsConfig c = ObsConfig.get();
		ObsClient o = ObsClient.I;
		boolean inLevel = mc.level != null && mc.player != null;
		long now = System.currentTimeMillis();

		// first connection of this game session: optionally start recording
		if (!launchChecked && o.isConnected() && o.statusKnown) {
			launchChecked = true;
			if (c.autoRecordOnLaunch && !o.recording) {
				o.startRecord();
			}
		}

		// world join / leave
		if (inLevel && !wasInLevel && c.autoRecordOnJoin) {
			joinPending = true;
			joinPendingUntil = now + 20000;
		}
		if (joinPending) {
			if (o.isConnected() && o.statusKnown) {
				joinPending = false;
				if (!o.recording) {
					o.startRecord();
				}
			} else if (now > joinPendingUntil) {
				joinPending = false;
			}
		}
		if (!inLevel && wasInLevel) {
			joinPending = false;
			if (c.autoRecordOnJoin && o.isConnected() && o.recording) {
				o.stopRecord();
			}
		}
		wasInLevel = inLevel;

		// hide Minecraft's HUD while recording
		boolean want = c.hideMinecraftHudWhileRecording && o.recording && !o.recPaused && inLevel;
		if (want && !hudHiddenByUs && !mc.gui.hud.isHidden()) {
			mc.gui.hud.toggle();
			hudHiddenByUs = true;
		} else if (!want && hudHiddenByUs) {
			if (mc.gui.hud.isHidden()) {
				mc.gui.hud.toggle();
			}
			hudHiddenByUs = false;
		}

		// scene rules
		if (!c.autoScenes || !o.isConnected() || (c.scenesOnlyWhileRecording && !o.recording)) {
			candidate = null;
			return;
		}
		String target = null;
		for (Situation s : applicable(mc)) {
			String scene = c.sceneFor(s);
			if (!scene.isEmpty()) {
				target = scene;
				break;
			}
		}
		if (target == null) {
			candidate = null;
			return;
		}
		if (!target.equals(candidate)) {
			candidate = target;
			candidateTicks = 0;
			return;
		}
		// stable for a few ticks (no flicker when a screen opens and closes), and not already applied
		if (++candidateTicks >= 5 && !target.equals(lastApplied)) {
			if (target.equals(o.currentScene)) {
				lastApplied = target;
			} else if (o.scenes.contains(target)) {
				lastApplied = target;
				o.setScene(target);
			}
		}
	}
}
