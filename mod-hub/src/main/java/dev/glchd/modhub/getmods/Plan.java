package dev.glchd.modhub.getmods;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What one click on Install will do: the mod plus its required dependencies, shown before anything is written. */
public final class Plan {
	public static final class Item {
		public String source = "";
		public String title = "";
		public String version = "";
		public String url = "";
		public String fileName = "";
		public @Nullable String sha512;
		public @Nullable String sha1;
		public long size;
		public boolean dependency;
		public boolean drive;
		/** Non-null = not installed, with the reason (e.g. already installed). */
		public @Nullable String skip;
		// filled by the download step
		public @Nullable Path tmp;
		public ModsFolder.@Nullable Meta meta;
		public ModsFolder.@Nullable Jar conflict;

		public String label() {
			return title + (version.isEmpty() ? "" : " " + version);
		}
	}

	public final String source;
	public final String title;
	public final List<Item> items = new ArrayList<>();
	public final List<String> notes = new ArrayList<>();
	public boolean downloaded;

	public Plan(String source, String title) {
		this.source = source;
		this.title = title;
	}

	public List<Item> toInstall() {
		return items.stream().filter(i -> i.skip == null).toList();
	}

	public List<Item> conflicts() {
		return items.stream().filter(i -> i.skip == null && i.conflict != null).toList();
	}
}
