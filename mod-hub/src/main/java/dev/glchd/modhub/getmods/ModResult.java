package dev.glchd.modhub.getmods;

import org.jspecify.annotations.Nullable;

/** One search result from Modrinth, CurseForge or a Google Drive folder. */
public final class ModResult {
	public final String source;
	public final String id;
	public final String slug;
	public final String title;
	public final String author;
	public final long downloads;
	public final String description;
	public final @Nullable String iconUrl;
	public final String pageUrl;
	/** CurseForge: false when the author turned off downloads in other apps. */
	public boolean thirdPartyAllowed = true;
	/** Google Drive: the jar's file name. */
	public @Nullable String fileName;

	public ModResult(String source, String id, String slug, String title, String author, long downloads, String description, @Nullable String iconUrl, String pageUrl) {
		this.source = source;
		this.id = id;
		this.slug = slug == null ? "" : slug;
		this.title = title == null ? "?" : title;
		this.author = author == null ? "" : author;
		this.downloads = downloads;
		this.description = description == null ? "" : description.replace('\n', ' ');
		this.iconUrl = iconUrl;
		this.pageUrl = pageUrl == null ? "" : pageUrl;
	}
}
