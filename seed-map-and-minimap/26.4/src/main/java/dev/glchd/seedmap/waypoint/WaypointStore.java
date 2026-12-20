package dev.glchd.seedmap.waypoint;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Waypoints of one world/server, saved in {@code waypoints.json}. */
public final class WaypointStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private final Path file;
	public final List<Waypoint> list = new ArrayList<>();

	public WaypointStore(Path file) {
		this.file = file;
		if (Files.exists(file)) {
			try {
				List<Waypoint> l = GSON.fromJson(Files.readString(file), new TypeToken<List<Waypoint>>() { }.getType());
				if (l != null) {
					list.addAll(l);
				}
			} catch (Exception e) {
				System.err.println("[SeedMap] could not read waypoints: " + e);
			}
		}
	}

	public void save() {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(list));
		} catch (IOException e) {
			System.err.println("[SeedMap] could not save waypoints: " + e);
		}
	}

	public Waypoint add(Waypoint w) {
		list.add(w);
		save();
		return w;
	}

	public void remove(Waypoint w) {
		list.remove(w);
		save();
	}

	public List<Waypoint> inDimension(String dim) {
		List<Waypoint> out = new ArrayList<>();
		for (Waypoint w : list) {
			if (dim.equals(w.dimension)) {
				out.add(w);
			}
		}
		return out;
	}

	/** Adds a death waypoint, keeping only the newest {@code keep}. */
	public void addDeath(Waypoint w, int keep) {
		w.death = true;
		list.add(w);
		List<Waypoint> deaths = new ArrayList<>();
		for (Waypoint o : list) {
			if (o.death) {
				deaths.add(o);
			}
		}
		while (deaths.size() > Math.max(1, keep)) {
			list.remove(deaths.remove(0));
		}
		save();
	}
}
