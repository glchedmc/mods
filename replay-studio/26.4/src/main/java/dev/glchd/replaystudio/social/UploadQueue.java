package dev.glchd.replaystudio.social;

import dev.glchd.replaystudio.core.MusicMix;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Background upload queue. Each job posts one media file to one platform; a job for several platforms is split into
 * one entry per platform so each gets its own live status: Queued -> Mixing Audio -> Uploading 64% -> Posted! [Link].
 */
public final class UploadQueue {
	public enum State { QUEUED, MIXING, UPLOADING, POSTED, ERROR }

	public static final class Job {
		public final long id;
		public final String platform;
		public final Post post;
		public final MusicMix.Choice music;
		public volatile State state = State.QUEUED;
		public volatile String text = "Queued";
		public volatile double progress;
		public volatile String link = "";
		public volatile long finishedAt;

		Job(long id, String platform, Post post, MusicMix.Choice music) {
			this.id = id;
			this.platform = platform;
			this.post = post;
			this.music = music;
		}

		public String line() {
			String label = Accounts.label(platform);
			return switch (state) {
				case QUEUED -> label + ": Queued";
				case MIXING -> label + ": Mixing Audio";
				case UPLOADING -> label + ": " + text;
				case POSTED -> label + ": Posted! " + link;
				case ERROR -> label + ": Error: " + text;
			};
		}
	}

	public interface Env {
		Path gameDir();

		String ffmpeg();
	}

	private static final List<Job> JOBS = new ArrayList<>();
	private static long nextId = 1;
	private static volatile Env env;
	private static final ExecutorService EXEC = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "Replay Studio social upload");
		t.setDaemon(true);
		return t;
	});

	private UploadQueue() {
	}

	public static void setEnv(Env e) {
		env = e;
	}

	public static List<Job> submit(Post post, List<String> platforms, MusicMix.Choice music) {
		List<Job> out = new ArrayList<>();
		synchronized (JOBS) {
			// drop finished jobs older than 2 minutes
			JOBS.removeIf(j -> j.finishedAt > 0 && System.currentTimeMillis() - j.finishedAt > 120_000 && JOBS.size() > 12);
			for (String p : platforms) {
				Job j = new Job(nextId++, p, post.copy(), music);
				JOBS.add(j);
				out.add(j);
				EXEC.submit(() -> run(j));
			}
		}
		return out;
	}

	static void run(Job j) {
		Path mixed = null;
		try {
			Post p = j.post;
			if (p.media == null || !Files.exists(p.media)) throw new Exception("Media file not found");
			Env e = env;
			String ff = e == null ? null : e.ffmpeg();
			Path work = (e == null ? Path.of(System.getProperty("java.io.tmpdir")) : e.gameDir().resolve("replaystudio")).resolve("publish-tmp");
			if (j.music != null && !p.photo()) {
				j.state = State.MIXING;
				j.text = "Mixing Audio";
				Path prep = MusicMix.prepare(p.media, j.music, ff, work);
				if (!prep.equals(p.media)) {
					mixed = prep;
					p.media = prep;
				}
				if (j.music.active()) p.musicTrack = j.music.music.getFileName().toString().replaceAll("\\.[^.]+$", "");
			}
			j.state = State.UPLOADING;
			j.text = "Uploading 0%";
			String link = Publishers.get(j.platform).publish(p, (text, prog) -> {
				j.text = text;
				j.progress = Math.max(0, Math.min(1, prog));
			});
			j.link = link == null ? "" : link;
			j.progress = 1;
			j.state = State.POSTED;
		} catch (Throwable t) {
			j.state = State.ERROR;
			String m = t.getMessage();
			j.text = m == null || m.isBlank() ? t.toString() : m;
		} finally {
			j.finishedAt = System.currentTimeMillis();
			if (mixed != null) {
				try {
					Files.deleteIfExists(mixed);
				} catch (Exception ignored) {
				}
			}
		}
	}

	public static List<Job> jobs() {
		synchronized (JOBS) {
			return new ArrayList<>(JOBS);
		}
	}

	public static boolean busy() {
		for (Job j : jobs()) if (j.state != State.POSTED && j.state != State.ERROR) return true;
		return false;
	}

	/** Jobs to show on the HUD pill: active ones, plus finished ones for 12 seconds. */
	public static List<Job> visible() {
		List<Job> out = new ArrayList<>();
		long now = System.currentTimeMillis();
		for (Job j : jobs()) {
			if (j.finishedAt == 0 || now - j.finishedAt < 12_000) out.add(j);
		}
		return out.size() > 5 ? out.subList(out.size() - 5, out.size()) : out;
	}

	/** Blocks until all jobs finish (tests only). */
	public static void awaitAll(long timeoutMs) throws InterruptedException {
		long end = System.currentTimeMillis() + timeoutMs;
		while (busy() && System.currentTimeMillis() < end) Thread.sleep(20);
	}
}
