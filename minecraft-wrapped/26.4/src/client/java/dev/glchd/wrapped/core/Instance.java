package dev.glchd.wrapped.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One Minecraft game folder found on the computer (an instance, profile or plain .minecraft). */
public final class Instance {
	public final Path dir;
	public final String launcher;
	public String name;
	/** Extra folders with game logs (Lunar keeps them outside the game folder). */
	public final List<Path> extraLogDirs = new ArrayList<>();
	/** True when only logs are known for this folder (no saves/mods of its own). */
	public boolean logsOnly;

	// filled in by the aggregator
	public int worlds;
	public int logs;
	public int screenshots;
	public int mods;

	public Instance(Path dir, String launcher, String name) {
		this.dir = dir;
		this.launcher = launcher;
		this.name = name;
	}

	@Override
	public String toString() {
		return launcher + " | " + name + " | " + dir;
	}
}
