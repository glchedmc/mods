package dev.glchd.replaystudio.core;

import java.nio.file.Path;

/** Resolution presets for the Replay Editor Export / Render panel. */
public enum RenderPreset {
	WINDOW("Window", 0, 0, false),
	HD_720("720p", 1280, 720, false),
	FHD_1080("1080p", 1920, 1080, false),
	SHORTS_9_16("Shorts 9:16", 1080, 1920, true),
	UHD_4K("4K", 3840, 2160, false);

	public final String label;
	public final int width;
	public final int height;
	public final boolean vertical;

	RenderPreset(String label, int width, int height, boolean vertical) {
		this.label = label;
		this.width = width;
		this.height = height;
		this.vertical = vertical;
	}

	public static RenderPreset byIndex(int idx) {
		RenderPreset[] vals = values();
		return (idx >= 0 && idx < vals.length) ? vals[idx] : WINDOW;
	}

	/** Computes even output {width, height} for this preset given the current window size and legacy flags. */
	public int[] dimensions(int winW, int winH, boolean forceVertical, boolean half) {
		int ow, oh;
		if (this == WINDOW) {
			ow = Math.max(2, winW);
			oh = Math.max(2, winH);
			if (forceVertical) {
				int[] v = Pixels.vertical(ow, oh);
				ow = v[2];
				oh = v[3];
			}
			if (half) {
				ow = Math.max(2, ow / 2);
				oh = Math.max(2, oh / 2);
			}
		} else {
			ow = width;
			oh = height;
			if (forceVertical && !vertical) {
				// Flip 16:9 preset into 9:16 when Shorts mode is forced
				int tmp = ow;
				ow = oh;
				oh = tmp;
			}
		}
		return new int[] {Math.max(2, ow & ~1), Math.max(2, oh & ~1)};
	}

	/** Ready-to-run ffmpeg command saved alongside PNG frame exports when ffmpeg isn't installed. */
	public static String ffmpegCommand(Path pngDir, int fps) {
		String dir = pngDir == null ? "." : pngDir.toAbsolutePath().toString();
		String outName = (pngDir == null ? "render" : pngDir.getFileName().toString()) + ".mp4";
		return "ffmpeg -framerate " + fps + " -i \"" + dir + "/frame_%05d.png\" -c:v libx264 -preset medium -crf 17 -pix_fmt yuv420p -movflags +faststart \"" + outName + "\"";
	}
}
