package dev.glchd.replaystudio.social;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One publish request: media file plus caption/title/category/tags/POV metadata and per-post options. */
public final class Post {
	public Path media;
	public String kind = "clip"; // clip | photo | render
	public String title = "";
	public String caption = "";
	public String category = "highlights";
	public List<String> tags = new ArrayList<>();
	public String pov = "";
	public boolean vertical;
	public double duration;
	public String privacy = "public"; // public | unlisted | private
	public String subreddit = "";
	public String musicTrack = "";
	/** Discord channel index to post to (-1 = all saved channels). */
	public int discordChannel = -2;

	public boolean photo() {
		return media != null && Http.isImage(media);
	}

	public String effectiveTitle() {
		if (title != null && !title.isBlank()) return title.trim();
		if (caption != null && !caption.isBlank()) {
			String c = caption.trim().split("\n")[0];
			return c.length() > 90 ? c.substring(0, 90) : c;
		}
		return media == null ? "Minecraft clip" : media.getFileName().toString().replaceAll("\\.[^.]+$", "").replace('_', ' ');
	}

	/** Caption with category hashtags appended. */
	public String fullCaption() {
		return Categories.withHashtags(caption, category, tags);
	}

	public Post copy() {
		Post p = new Post();
		p.media = media;
		p.kind = kind;
		p.title = title;
		p.caption = caption;
		p.category = category;
		p.tags = new ArrayList<>(tags);
		p.pov = pov;
		p.vertical = vertical;
		p.duration = duration;
		p.privacy = privacy;
		p.subreddit = subreddit;
		p.musicTrack = musicTrack;
		p.discordChannel = discordChannel;
		return p;
	}
}
