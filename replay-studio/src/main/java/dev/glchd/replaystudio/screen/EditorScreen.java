package dev.glchd.replaystudio.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.replaystudio.Config;
import dev.glchd.replaystudio.Hud;
import dev.glchd.replaystudio.Studio;
import dev.glchd.replaystudio.core.Channel;
import dev.glchd.replaystudio.core.Ease;
import dev.glchd.replaystudio.core.Moves;
import dev.glchd.replaystudio.core.Pixels;
import dev.glchd.replaystudio.core.Poses;
import dev.glchd.replaystudio.core.Project;
import dev.glchd.replaystudio.core.ReplayData;
import dev.glchd.replaystudio.replay.Playback;
import dev.glchd.replaystudio.replay.Playback.Cam;
import dev.glchd.replaystudio.replay.Playback.Session;
import dev.glchd.replaystudio.replay.RenderJob;
import dev.glchd.replaystudio.ui.Ui;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The replay editor (Flashback-style): the world view with a free camera, a keyframe timeline at the bottom (camera,
 * speed, time of day, weather and one row per animated entity), an inspector on the right, camera moves, pose presets,
 * player POVs, a 9:16 guide, green screen, and the render dialog.
 */
public class EditorScreen extends Panel {
	private static final int K_CAM = 0, K_SPEED = 1, K_TIME = 2, K_WEATHER = 3, K_POS = 4, K_POSE = 5;
	private static final String[] KIND = {"Camera", "Speed", "Time of day", "Weather", "Position", "Pose"};

	private record Sel(int kind, Channel ch, Channel.Key key, @Nullable String track) {
	}

	private @Nullable Sel sel;
	private double viewStart = -1, viewEnd = -1;
	private boolean uiHidden;
	private int modal; // 1 render, 2 POV picker, 3 help
	private double moveSeconds = 6, shakeAmount = 1;
	private int limb = 2;
	private int inspScroll, inspContent;
	private final Set<Integer> held = new HashSet<>();
	private int glowing = Integer.MIN_VALUE;
	private boolean closing;
	// layout
	private int tlY, ax0, ax1, insX, insY, insW, insH;

	public EditorScreen(@Nullable Screen parent) {
		super("Replay Editor", parent);
	}

	private @Nullable Session s() {
		return Playback.session();
	}

	// ============================================================================================ helpers
	private double xToT(double x) {
		return viewStart + (x - ax0) / Math.max(1, ax1 - ax0) * (viewEnd - viewStart);
	}

	private int tToX(double t) {
		return ax0 + (int) Math.round((t - viewStart) / Math.max(1e-6, viewEnd - viewStart) * (ax1 - ax0));
	}

	private static String time(double ticks) {
		return Studio.fmtTime(ticks / 20.0);
	}

	private void diamond(GuiGraphicsExtractor g, int cx, int cy, int color) {
		for (int i = -3; i <= 3; i++) {
			int w = 3 - Math.abs(i);
			g.fill(cx - w, cy + i, cx + w + 1, cy + i + 1, color);
		}
	}

	private void square(GuiGraphicsExtractor g, int cx, int cy, int color) {
		g.fill(cx - 2, cy - 2, cx + 3, cy + 3, color);
	}

	private void setT(Session s, double t) {
		s.t = Math.max(0, Math.min(s.data.ticks - 1, t));
		s.playing = false;
	}

	private void autoKey(Channel c, double[] v, Session s) {
		Channel.Key k = c.put(s.t, v, Ease.SMOOTH);
		if (sel != null && sel.ch() == c) {
			sel = new Sel(sel.kind(), c, k, sel.track());
		}
	}

	private Project.@Nullable EntityTrack track(Session s, int id) {
		return s.proj.tracks.get(Integer.toString(id));
	}

	private String entName(Session s, int id) {
		ReplayData.Ent e = s.data.ents.get(id);
		if (e == null) {
			return "?";
		}
		if (!e.name.isEmpty()) {
			return e.name;
		}
		String t = e.type.replace("minecraft:", "").replace('_', ' ');
		return t.isEmpty() ? "entity" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
	}

	/** Entity for camera moves: the selection, else the first player alive now. */
	private int moveTarget(Session s) {
		if (s.selected != Integer.MIN_VALUE && s.data.ents.containsKey(s.selected) && s.data.ents.get(s.selected).alive(s.t)) {
			return s.selected;
		}
		for (ReplayData.Ent e : s.data.players()) {
			if (e.alive(s.t)) {
				return e.id;
			}
		}
		return Integer.MIN_VALUE;
	}

	// ============================================================================================ frame
	@Override
	public void tick() {
		Session s = s();
		if (s == null) {
			if (!closing) {
				closing = true;
				Minecraft.getInstance().gui.setScreen(parent);
			}
			return;
		}
		boolean fast = held.contains(InputConstants.KEY_LCONTROL) || held.contains(InputConstants.KEY_RCONTROL);
		boolean typingBlocked = modal != 0 || RenderJob.active();
		s.inFwd = typingBlocked ? 0 : (held.contains(InputConstants.KEY_W) ? 1 : 0) - (held.contains(InputConstants.KEY_S) ? 1 : 0);
		s.inStrafe = typingBlocked ? 0 : (held.contains(InputConstants.KEY_D) ? 1 : 0) - (held.contains(InputConstants.KEY_A) ? 1 : 0);
		s.inUp = typingBlocked ? 0 : (held.contains(InputConstants.KEY_E) ? 1 : 0) - (held.contains(InputConstants.KEY_Q) ? 1 : 0);
		s.inFast = fast;
		// outline the selected ghost (never in renders)
		int want = RenderJob.active() ? Integer.MIN_VALUE : s.selected;
		if (want != glowing) {
			Entity old = Playback.ghost(glowing);
			if (old != null) {
				old.setGlowingTag(false);
			}
			glowing = want;
		}
		Entity g = Playback.ghost(glowing);
		if (g != null && !g.hasGlowingTag()) {
			g.setGlowingTag(true);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor g) {
		Session s = s();
		if (s == null) {
			return;
		}
		Project p = s.proj;
		if (viewStart < 0 || viewEnd <= viewStart) {
			viewStart = 0;
			viewEnd = Math.max(20, s.data.ticks - 1);
		}
		if (p.verticalGuide || p.renderVertical) {
			int[] v = Pixels.vertical(width, height);
			g.fill(0, 0, v[0], height, 0x99000000);
			g.fill(v[0] + v[2], 0, width, height, 0x99000000);
			g.outline(v[0], v[1], v[2], v[3], 0xAAFFFFFF);
		}
		if (RenderJob.active()) {
			String st = RenderJob.status();
			int w = Math.max(220, font.width(st) + 20);
			int x = (width - w) / 2;
			Ui.rrb(g, x, 6, w, 30, 5, Ui.C_PANEL, Ui.C_PANEL_BORDER);
			label(g, st, x + 10, 10, Ui.C_TEXT);
			Ui.rr(g, x + 10, 23, w - 20, 5, 2, Ui.C_TRACK);
			Ui.rr(g, x + 10, 23, Math.max(4, (int) ((w - 20) * RenderJob.progress())), 5, 2, Ui.C_GOOD);
			return;
		}
		if (uiHidden) {
			label(g, "Tab: show editor   Space: play   " + time(s.t), 6, height - 12, 0xAAFFFFFF);
			return;
		}
		drawTop(g, s);
		drawTimeline(g, s);
		drawInspector(g, s);
		if (s.selected != Integer.MIN_VALUE) {
			Entity e = Playback.ghost(s.selected);
			String txt = "Selected: " + entName(s, s.selected) + (e == null ? " (not in this moment)" : "");
			label(g, txt, 8, 24, Ui.C_GOOD);
		}
		if (modal == 1) {
			drawRender(g, s);
		} else if (modal == 2) {
			drawPov(g, s);
		} else if (modal == 3) {
			drawHelp(g);
		}
	}

	// ============================================================================================ top bar
	private void drawTop(GuiGraphicsExtractor g, Session s) {
		Ui.rrb(g, 4, 2, width - 8, 18, 5, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		int x = 8;
		button(g, x, 4, 40, 14, "Close", false, true, this::onClose, "Leave the editor (saves the project).");
		x += 44;
		Component t = Component.literal("Replay Editor").withStyle(ChatFormatting.BOLD);
		g.text(font, t, x, 7, Ui.C_TEXT, false);
		x += font.width(t) + 8;
		String name = s.file.getFileName().toString().replace(".rsr", "");
		label(g, clipText(name, Math.max(20, width / 2 - x - 120)), x, 7, Ui.C_SUB);
		int rx = width - 8;
		rx -= 52;
		button(g, rx, 4, 50, 14, "Render", true, true, () -> modal = 1, "Render the in-out range to MP4 (ffmpeg) or PNG frames.");
		rx -= 22;
		button(g, rx, 4, 20, 14, "?", modal == 3, true, () -> modal = modal == 3 ? 0 : 3, "Controls");
		rx -= 52;
		button(g, rx, 4, 50, 14, "Players", s.mode == Cam.POV, true, () -> modal = 2, "Jump into a recorded player's first-person view (P).");
		for (int i = Cam.values().length - 1; i >= 0; i--) {
			Cam c = Cam.values()[i];
			rx -= 36;
			final Cam cc = c;
			button(g, rx, 4, 34, 14, c.label, s.mode == c, true, () -> setMode(s, cc),
				switch (c) {
					case FREE -> "Fly freely (WASD, E/Q, right-drag to look).";
					case PATH -> "Follow the camera keyframes.";
					case POV -> "First-person view of a recorded player.";
				});
		}
		rx -= 6;
		String clock = time(s.t) + " / " + time(s.data.ticks - 1);
		label(g, clock, rx - font.width(clock), 7, Ui.C_TEXT);
	}

	private void setMode(Session s, Cam c) {
		if (c == Cam.POV && s.povId == Integer.MIN_VALUE) {
			modal = 2;
			return;
		}
		if (c == Cam.FREE && s.mode != Cam.FREE) {
			System.arraycopy(s.pose, 0, s.free, 0, 6);
		}
		if (c == Cam.PATH && s.proj.camera.isEmpty()) {
			Hud.toast("No camera keyframes yet - fly somewhere and press K", Hud.WARN);
		}
		s.mode = c;
	}

	// ============================================================================================ timeline
	private void drawTimeline(GuiGraphicsExtractor g, Session s) {
		Project p = s.proj;
		List<String> trackIds = new ArrayList<>(p.tracks.keySet());
		int rows = 4 + Math.min(6, trackIds.size());
		int rowH = 12;
		int tlH = 20 + 13 + rows * rowH + 6;
		tlY = height - tlH - 2;
		ax0 = 8 + 76;
		ax1 = width - 12;
		Ui.rrb(g, 4, tlY, width - 8, tlH, 5, Ui.C_PANEL, Ui.C_PANEL_BORDER);

		// transport
		int x = 8, y = tlY + 3;
		button(g, x, y, 18, 14, "|<", false, true, () -> setT(s, p.in), "Jump to in point (Home)");
		x += 20;
		button(g, x, y, 18, 14, "<", false, true, () -> setT(s, s.t - 20), "Back 1 s (Left; Shift = 1 tick)");
		x += 20;
		button(g, x, y, 30, 14, s.playing ? "||" : "\u25B6", s.playing, true, () -> togglePlay(s), "Play / pause (Space)");
		x += 32;
		button(g, x, y, 18, 14, ">", false, true, () -> setT(s, s.t + 20), "Forward 1 s (Right; Shift = 1 tick)");
		x += 20;
		button(g, x, y, 18, 14, ">|", false, true, () -> setT(s, p.out), "Jump to out point (End)");
		x += 24;
		button(g, x, y, 34, 14, "In", false, true, () -> setIn(s), "Set in point here (I)");
		x += 36;
		button(g, x, y, 34, 14, "Out", false, true, () -> setOut(s), "Set out point here (O)");
		x += 40;
		button(g, x, y, 54, 14, "+ Key (K)", false, true, () -> addCamKey(s), "Camera keyframe from the current view.");
		x += 56;
		button(g, x, y, 54, 14, "Marker (M)", false, true, () -> addMarker(s), "Marker at the playhead. Right-click a marker to delete it.");
		x += 60;
		String sp = String.format(Locale.ROOT, "speed %.2fx", p.speedAt(s.t));
		label(g, sp, x, y + 3, Ui.C_SUB);
		x += font.width(sp) + 10;
		String io = "in " + time(p.in) + "  out " + time(p.out) + "  (" + Studio.fmtTime((p.out - p.in) / 20.0) + ")";
		if (x + font.width(io) < width - 12) {
			label(g, io, x, y + 3, Ui.C_SUB);
		}

		// ruler
		int ry = tlY + 20;
		g.fill(ax0, ry, ax1, ry + 12, 0xFF15151D);
		double secs = (viewEnd - viewStart) / 20.0;
		double[] steps = {0.25, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600};
		double step = steps[steps.length - 1];
		for (double st : steps) {
			if ((ax1 - ax0) / (secs / st) >= 46) {
				step = st;
				break;
			}
		}
		double first = Math.ceil(viewStart / 20.0 / step) * step;
		for (double sec = first; sec * 20 <= viewEnd; sec += step) {
			int tx = tToX(sec * 20);
			g.fill(tx, ry + 8, tx + 1, ry + 12, 0xFF4A4A60);
			label(g, Studio.fmtTime(sec).replaceAll("\\.00$", ""), tx + 2, ry + 2, 0xFF7A7A90);
		}
		Hit rh = hit(ax0, ry, ax1 - ax0, 12);
		if (rh != null) {
			rh.drag = (mx, my) -> setT(s, xToT(mx));
			rh.tip = null;
		}
		// rows
		int rowsY = ry + 13;
		int rowsBottom = rowsY + rows * rowH;
		String[] names = {"Camera", "Speed", "Time", "Weather"};
		Channel[] chans = {p.camera, p.speed, p.time, p.weather};
		for (int i = 0; i < rows; i++) {
			int yy = rowsY + i * rowH;
			g.fill(8, yy, ax1, yy + rowH - 1, i % 2 == 0 ? 0xFF14141B : 0xFF17171F);
			if (i < 4) {
				label(g, names[i], 12, yy + 2, Ui.C_SUB);
				drawKeys(g, s, chans[i], i, null, yy, rowH, false);
				Hit eh = hit(ax0, yy, ax1 - ax0, rowH - 1);
				if (eh != null) {
					eh.drag = (mx, my) -> setT(s, xToT(mx));
				}
			} else {
				String id = trackIds.get(i - 4);
				Project.EntityTrack tr = p.tracks.get(id);
				int recId = Integer.parseInt(id);
				boolean selRow = s.selected == recId;
				String nm = clipText((tr.name.isEmpty() ? entName(s, recId) : tr.name), 70);
				label(g, nm, 12, yy + 2, selRow ? Ui.C_GOOD : Ui.C_TEXT);
				Hit lh = hit(8, yy, ax0 - 10, rowH - 1);
				if (lh != null) {
					lh.left = () -> {
						s.selected = recId;
						sel = null;
					};
					lh.tip = "Select this character. Diamonds = position keys, squares = pose keys.";
				}
				Hit eh = hit(ax0, yy, ax1 - ax0, rowH - 1);
				if (eh != null) {
					eh.drag = (mx, my) -> setT(s, xToT(mx));
				}
				drawKeys(g, s, tr.pos, K_POS, id, yy, rowH, false);
				drawKeys(g, s, tr.pose, K_POSE, id, yy, rowH, true);
			}
		}
		// in/out shading
		int inX = tToX(p.in), outX = tToX(p.out);
		if (inX > ax0) g.fill(ax0, ry, Math.min(ax1, inX), rowsBottom, 0x66000000);
		if (outX < ax1) g.fill(Math.max(ax0, outX), ry, ax1, rowsBottom, 0x66000000);
		// markers (recorded = grey, yours = yellow)
		for (ReplayData.Marker m : s.data.markers) {
			int mx = tToX(m.tick());
			if (mx >= ax0 && mx <= ax1) {
				g.fill(mx, ry, mx + 1, ry + 12, 0xFFAAAAAA);
				Hit h = hit(mx - 3, ry, 7, 12);
				if (h != null) {
					h.left = () -> setT(s, m.tick());
					h.tip = m.label() + " (recorded)";
				}
			}
		}
		for (Project.Marker m : new ArrayList<>(p.markers)) {
			int mx = tToX(m.t);
			if (mx >= ax0 && mx <= ax1) {
				g.fill(mx - 2, ry, mx + 3, ry + 4, Ui.C_WARN);
				g.fill(mx, ry, mx + 1, ry + 12, Ui.C_WARN);
				Hit h = hit(mx - 3, ry, 7, 12);
				if (h != null) {
					h.left = () -> setT(s, m.t);
					h.right = () -> p.markers.remove(m);
					h.tip = m.label + " - click to jump, right-click to delete";
				}
			}
		}
		// playhead
		int px = tToX(s.t);
		if (px >= ax0 && px <= ax1) {
			g.fill(px, ry - 2, px + 1, rowsBottom, Ui.C_ACCENT);
			g.fill(px - 3, ry - 2, px + 4, ry + 1, Ui.C_ACCENT);
		}
	}

	private void drawKeys(GuiGraphicsExtractor g, Session s, Channel c, int kind, @Nullable String track, int yy, int rowH, boolean squares) {
		for (Channel.Key k : new ArrayList<>(c.keys)) {
			int kx = tToX(k.t);
			if (kx < ax0 - 3 || kx > ax1 + 3) {
				continue;
			}
			boolean selected = sel != null && sel.key() == k;
			int col = selected ? 0xFFFFFFFF : switch (kind) {
				case K_CAM -> Ui.C_ACCENT;
				case K_SPEED -> 0xFFFF9F43;
				case K_TIME -> Ui.C_WARN;
				case K_WEATHER -> 0xFF6BC4FF;
				case K_POSE -> 0xFFC78BFF;
				default -> Ui.C_GOOD;
			};
			int cy = squares ? yy + rowH - 4 : yy + 5;
			if (squares) {
				square(g, kx, cy, col);
			} else {
				diamond(g, kx, cy, col);
			}
			Hit h = hit(kx - 4, squares ? yy + 6 : yy, 9, squares ? 6 : 8);
			if (h != null) {
				h.left = () -> {
					sel = new Sel(kind, c, k, track);
					if (track != null) {
						s.selected = Integer.parseInt(track);
					}
				};
				h.drag = (mx, my) -> {
					k.t = Math.max(0, Math.min(s.data.ticks - 1, xToT(mx)));
					c.sort();
				};
				h.release = c::sort;
				h.right = () -> {
					c.keys.remove(k);
					if (sel != null && sel.key() == k) {
						sel = null;
					}
				};
				h.tip = KIND[kind] + " key at " + time(k.t) + " (" + k.ease.label + ") - drag to move, right-click to delete";
			}
		}
	}

	// ============================================================================================ inspector
	private void drawInspector(GuiGraphicsExtractor g, Session s) {
		insW = 176;
		insX = width - insW - 4;
		insY = 24;
		insH = tlY - insY - 4;
		if (insH < 60) {
			return;
		}
		Ui.rrb(g, insX, insY, insW, insH, 5, 0xE6101016, Ui.C_PANEL_BORDER);
		int x = insX + 8, w = insW - 16;
		inspScroll = Math.max(0, Math.min(Math.max(0, inspContent - insH + 12), inspScroll));
		g.enableScissor(insX + 1, insY + 1, insX + insW - 1, insY + insH - 1);
		clip(insX + 1, insY + 1, insX + insW - 1, insY + insH - 1);
		int y0 = insY + 6 - inspScroll;
		int y;
		if (sel != null) {
			y = keyPanel(g, s, x, y0, w);
		} else if (s.selected != Integer.MIN_VALUE) {
			y = entityPanel(g, s, x, y0, w);
		} else {
			y = scenePanel(g, s, x, y0, w);
		}
		inspContent = y - y0 + 6;
		g.disableScissor();
		clip(0, 0, width, height);
	}

	private int easeChips(GuiGraphicsExtractor g, int x, int y, int w, Channel.Key k) {
		Ease[] es = Ease.values();
		int cw = (w - 4) / 3;
		for (int i = 0; i < es.length; i++) {
			Ease e = es[i];
			button(g, x + (i % 3) * (cw + 2), y + (i / 3) * 16, cw, 14, e.label, k.ease == e, true, () -> k.ease = e,
				"How the move into the next keyframe accelerates.");
		}
		return y + 34;
	}

	private int keyPanel(GuiGraphicsExtractor g, Session s, int x, int y, int w) {
		Sel se = sel;
		Channel.Key k = se.key();
		if (!se.ch().keys.contains(k)) {
			sel = null;
			return y;
		}
		header(g, x, y, w, KIND[se.kind()] + " keyframe");
		y += 14;
		label(g, "at " + time(k.t), x, y, Ui.C_SUB);
		y += 12;
		y = easeChips(g, x, y, w, k);
		switch (se.kind()) {
			case K_CAM -> {
				slider(g, x, y, w, "Field of view", 10, 140, 1, k.v[5], String.format(Locale.ROOT, "%.0f", k.v[5]), v -> k.v[5] = v, null);
				y += 24;
				button(g, x, y, w, 14, "Set to current view", false, true, () -> {
					double fov = k.v[5];
					k.v = s.pose.clone();
					k.v[5] = fov;
				}, "Replace this key's position and angle with what you see now.");
				y += 18;
			}
			case K_SPEED -> {
				slider(g, x, y, w, "Speed", 0.05, 4, 0.05, k.v[0], String.format(Locale.ROOT, "%.2fx", k.v[0]), v -> k.v[0] = v, null);
				y += 24;
			}
			case K_TIME -> {
				slider(g, x, y, w, "Time of day", 0, 24000, 100, k.v[0], dayLabel(k.v[0]), v -> k.v[0] = v, null);
				y += 24;
			}
			case K_WEATHER -> {
				slider(g, x, y, w, "Rain", 0, 1, 0.05, k.v[0], String.format(Locale.ROOT, "%.0f%%", k.v[0] * 100), v -> k.v[0] = v, null);
				y += 24;
				slider(g, x, y, w, "Thunder", 0, 1, 0.05, k.v[1], String.format(Locale.ROOT, "%.0f%%", k.v[1] * 100), v -> k.v[1] = v, null);
				y += 24;
			}
			default -> {
				label(g, "Edit the values in the character panel", x, y, Ui.C_SUB);
				y += 12;
			}
		}
		int bw = (w - 4) / 3;
		button(g, x, y, bw, 14, "Jump", false, true, () -> setT(s, k.t), "Move the playhead to this key.");
		button(g, x + bw + 2, y, bw, 14, "Delete", false, true, () -> {
			se.ch().keys.remove(k);
			sel = null;
		}, "Delete (Del)");
		button(g, x + (bw + 2) * 2, y, bw, 14, "Done", false, true, () -> sel = null, null);
		return y + 18;
	}

	private static String dayLabel(double ticks) {
		int h = (int) ((ticks / 1000.0 + 6) % 24);
		int m = (int) ((ticks % 1000) * 60 / 1000);
		return String.format(Locale.ROOT, "%02d:%02d", h, m);
	}

	private int scenePanel(GuiGraphicsExtractor g, Session s, int x, int y, int w) {
		Project p = s.proj;
		header(g, x, y, w, "Camera moves");
		y += 14;
		slider(g, x, y, w, "Length", 1, 30, 0.5, moveSeconds, String.format(Locale.ROOT, "%.1f s", moveSeconds), v -> moveSeconds = v,
			"How long the next one-click move lasts, starting at the playhead.");
		y += 24;
		int bw = (w - 2) / 2;
		button(g, x, y, bw, 14, "Orbit", false, true, () -> orbit(s), "Circle the selected character (or the point you're looking at).");
		button(g, x + bw + 2, y, bw, 14, "Follow", false, true, () -> follow(s), "Smoothly follow the selected character (or the first player).");
		y += 16;
		button(g, x, y, bw, 14, "Slow-mo", false, true, () -> {
			Moves.slowMo(p, s.t, moveSeconds * 20, 0.25);
			Hud.toast("Slow-mo ramp added (speed row)", Hud.GOOD);
		}, "Ease down to 0.25x, hold, ease back to 1x.");
		button(g, x + bw + 2, y, bw, 14, "Shake", false, true, () -> {
			Moves.shake(p, s.t, moveSeconds * 20, shakeAmount, s.pose.clone(), System.nanoTime());
			s.mode = Cam.PATH;
			Hud.toast("Handheld shake added", Hud.GOOD);
		}, "Handheld wobble layered on the camera path.");
		y += 16;
		slider(g, x, y, w, "Shake strength", 0.2, 4, 0.1, shakeAmount, String.format(Locale.ROOT, "%.1f", shakeAmount), v -> shakeAmount = v, null);
		y += 24;
		button(g, x, y, bw, 14, "+ Camera key", false, true, () -> addCamKey(s), "Keyframe from the current view (K).");
		button(g, x + bw + 2, y, bw, 14, "Clear path", false, !p.camera.isEmpty(), () -> {
			p.camera.keys.clear();
			sel = null;
		}, "Delete every camera keyframe.");
		y += 20;

		header(g, x, y, w, "World");
		y += 14;
		toggle(g, x, y, w, "Hide live entities", p.hideLive, () -> p.hideLive = !p.hideLive, "Hide mobs and players that are in the world now (not recorded).");
		y += 16;
		toggle(g, x, y, w, "Recorded time of day", p.recordedTime, () -> p.recordedTime = !p.recordedTime, null);
		y += 16;
		toggle(g, x, y, w, "Recorded weather", p.recordedWeather, () -> p.recordedWeather = !p.recordedWeather, null);
		y += 16;
		double tod = p.time.isEmpty() ? Math.floorMod(s.data.dayAt(s.t), 24000L) : p.time.sample(s.t)[0];
		slider(g, x, y, w, "Time of day (keys)", 0, 24000, 100, tod, dayLabel(tod), v -> autoKey(p.time, new double[] {v}, s),
			"Drag to drop a time-of-day keyframe at the playhead.");
		y += 24;
		int cw = (w - 6) / 4;
		String[] wx = {"Clear", "Rain", "Storm", "Reset"};
		for (int i = 0; i < 4; i++) {
			final int k = i;
			button(g, x + i * (cw + 2), y, cw, 14, wx[i], false, true, () -> {
				switch (k) {
					case 0 -> autoKey(p.weather, new double[] {0, 0}, s);
					case 1 -> autoKey(p.weather, new double[] {1, 0}, s);
					case 2 -> autoKey(p.weather, new double[] {1, 1}, s);
					default -> {
						p.weather.keys.clear();
						p.time.keys.clear();
					}
				}
			}, k == 3 ? "Remove all time and weather keys." : "Weather keyframe at the playhead.");
		}
		y += 18;
		slider(g, x, y, w, "Speed (keys)", 0.05, 4, 0.05, p.speedAt(s.t), String.format(Locale.ROOT, "%.2fx", p.speedAt(s.t)),
			v -> autoKey(p.speed, new double[] {v}, s), "Drag to drop a speed keyframe (time remapping).");
		y += 24;
		button(g, x, y, w, 14, "Clear speed keys", false, !p.speed.isEmpty(), () -> p.speed.keys.clear(), null);
		y += 20;

		header(g, x, y, w, "Look");
		y += 14;
		toggle(g, x, y, w, "9:16 guide (Shorts)", p.verticalGuide, () -> p.verticalGuide = !p.verticalGuide, "Shows the vertical crop (G).");
		y += 16;
		toggle(g, x, y, w, "Green screen", p.chroma, () -> p.chroma = !p.chroma, "Replace the sky with a flat chroma colour (also no clouds or rain).");
		y += 16;
		if (p.chroma) {
			String[] cs = {"Green", "Blue", "Custom"};
			int c3 = (w - 4) / 3;
			for (int i = 0; i < 3; i++) {
				final int k = i;
				button(g, x + i * (c3 + 2), y, c3, 14, cs[i], p.chromaChoice == i, true, () -> p.chromaChoice = k, null);
			}
			y += 16;
			if (p.chromaChoice == 2) {
				float[] hsv = java.awt.Color.RGBtoHSB(p.chromaCustom >> 16 & 255, p.chromaCustom >> 8 & 255, p.chromaCustom & 255, null);
				slider(g, x, y, w, "Hue", 0, 1, 0.005, hsv[0], String.format(Locale.ROOT, "%.0f", hsv[0] * 360),
					v -> p.chromaCustom = 0xFF000000 | Ui.hsv((float) v, 1f, 0.85f), null);
				y += 24;
			}
			Ui.rr(g, x, y, w, 8, 3, p.chromaColor());
			y += 12;
			toggle(g, x, y, w, "Hide terrain too", p.chromaHideTerrain, () -> p.chromaHideTerrain = !p.chromaHideTerrain,
				"Only entities and players are drawn over the colour (block entities like chests still show).");
			y += 16;
		}
		label(g, "Click a character to animate it.", x, y + 2, Ui.C_SUB);
		return y + 14;
	}

	private int entityPanel(GuiGraphicsExtractor g, Session s, int x, int y, int w) {
		int id = s.selected;
		ReplayData.Ent e = s.data.ents.get(id);
		if (e == null) {
			s.selected = Integer.MIN_VALUE;
			return y;
		}
		Project p = s.proj;
		header(g, x, y, w, clipText(entName(s, id), w - 30));
		y += 13;
		label(g, clipText(e.type, w), x, y, Ui.C_SUB);
		y += 12;
		int bw = (w - 4) / 3;
		button(g, x, y, bw, 14, "POV", false, e.isPlayer() || Playback.ghost(id) instanceof LivingEntity, () -> {
			s.povId = id;
			s.mode = Cam.POV;
		}, "See through its eyes.");
		button(g, x + bw + 2, y, bw, 14, "Follow", false, true, () -> follow(s), "Camera follows it (uses the move length).");
		button(g, x + (bw + 2) * 2, y, bw, 14, "Orbit", false, true, () -> orbit(s), "Camera circles it.");
		y += 16;
		button(g, x, y, w, 14, "Deselect", false, true, () -> s.selected = Integer.MIN_VALUE, "Esc");
		y += 20;

		Project.EntityTrack tr = track(s, id);
		header(g, x, y, w, "Animation");
		y += 14;
		if (tr == null) {
			for (String line : wrap("Keyframe its position, rotation and limb poses. Keys override the recording between the first and last key.", w)) {
				label(g, line, x, y, Ui.C_SUB);
				y += 10;
			}
			y += 2;
			button(g, x, y, w, 14, "Add animation track", true, true, () -> {
				Project.EntityTrack t = new Project.EntityTrack();
				t.name = entName(s, id);
				t.type = e.type;
				p.tracks.put(Integer.toString(id), t);
			}, null);
			return y + 18;
		}
		double[] cur = Playback.sampleEntity(id, s.t);
		if (cur == null) {
			label(g, "Not in the recording at this moment.", x, y, Ui.C_WARN);
			y += 12;
		} else {
			label(g, "Position & rotation", x, y, Ui.C_TEXT);
			y += 11;
			final double[] base = cur;
			button(g, x, y, w, 14, "Key position here", false, true, () -> autoKey(tr.pos, base.clone(), s),
				"Keyframe the current position/rotation (from the recording or the track).");
			y += 16;
			String[] ax = {"X", "Y", "Z"};
			int nw = (w - 10) / 6;
			for (int i = 0; i < 3; i++) {
				final int a = i;
				button(g, x + i * 2 * (nw + 2), y, nw, 14, ax[i] + "-", false, true, () -> nudge(s, tr, base, a, -0.25), "Move 0.25 blocks (auto-key)");
				button(g, x + (i * 2 + 1) * (nw + 2), y, nw, 14, ax[i] + "+", false, true, () -> nudge(s, tr, base, a, 0.25), "Move 0.25 blocks (auto-key)");
			}
			y += 16;
			slider(g, x, y, w, "Facing", -180, 180, 1, wrap180(base[3]), String.format(Locale.ROOT, "%.0f\u00B0", wrap180(base[3])), v -> {
				double[] nv = base.clone();
				nv[3] = v;
				nv[5] = v;
				nv[6] = v;
				autoKey(tr.pos, nv, s);
			}, "Body and head turn (auto-key).");
			y += 24;
			slider(g, x, y, w, "Head pitch", -90, 90, 1, base[4], String.format(Locale.ROOT, "%.0f\u00B0", base[4]), v -> {
				double[] nv = base.clone();
				nv[4] = v;
				autoKey(tr.pos, nv, s);
			}, null);
			y += 24;
			button(g, x, y, w, 14, "Clear position keys", false, !tr.pos.isEmpty(), () -> tr.pos.keys.clear(), null);
			y += 20;
		}

		boolean living = Playback.ghost(id) instanceof LivingEntity || e.isPlayer();
		if (living) {
			label(g, "Limb pose (humanoid models)", x, y, Ui.C_TEXT);
			y += 11;
			int lw = (w - 4) / 3;
			for (int i = 0; i < 6; i++) {
				final int k = i;
				button(g, x + (i % 3) * (lw + 2), y + (i / 3) * 16, lw, 14, Project.LIMBS[i], limb == i, true, () -> limb = k,
					tr.limbs[i] ? "Overridden by keys" : "Not keyed yet (uses the recording)");
				if (tr.limbs[i]) {
					Ui.rr(g, x + (i % 3) * (lw + 2) + lw - 5, y + (i / 3) * 16 + 2, 3, 3, 1, 0xFFC78BFF);
				}
			}
			y += 34;
			double[] pv = tr.pose.isEmpty() ? new double[18] : tr.pose.sample(s.t);
			String[] axn = {"Pitch", "Yaw", "Roll"};
			for (int a = 0; a < 3; a++) {
				final int idx = limb * 3 + a;
				slider(g, x, y, w, axn[a], -180, 180, 1, pv[idx], String.format(Locale.ROOT, "%.0f\u00B0", pv[idx]), v -> {
					double[] nv = tr.pose.isEmpty() ? new double[18] : tr.pose.sample(s.t);
					nv[idx] = v;
					tr.limbs[limb] = true;
					autoKey(tr.pose, nv, s);
				}, "Auto-keys the pose at the playhead.");
				y += 24;
			}
			label(g, "Pose presets", x, y, Ui.C_TEXT);
			y += 11;
			List<Poses.Preset> presets = Poses.all();
			int pw = (w - 4) / 3;
			for (int i = 0; i < presets.size(); i++) {
				Poses.Preset pr = presets.get(i);
				button(g, x + (i % 3) * (pw + 2), y + (i / 3) * 16, pw, 14, pr.name(), false, true, () -> applyPreset(s, id, tr, pr),
					"Drops pose keys at the playhead (holds 3 s) - tweak them after.");
			}
			y += ((presets.size() + 2) / 3) * 16 + 2;
			button(g, x, y, w, 14, "Clear pose keys", false, !tr.pose.isEmpty(), () -> {
				tr.pose.keys.clear();
				java.util.Arrays.fill(tr.limbs, false);
			}, null);
			y += 18;
		}
		button(g, x, y, w, 14, "Remove animation track", false, true, () -> {
			p.tracks.remove(Integer.toString(id));
			sel = null;
		}, "Back to exactly what was recorded.");
		return y + 18;
	}

	private static double wrap180(double a) {
		a = a % 360;
		if (a > 180) a -= 360;
		if (a < -180) a += 360;
		return a;
	}

	private void nudge(Session s, Project.EntityTrack tr, double[] base, int axis, double d) {
		double[] nv = base.clone();
		nv[axis] += d;
		autoKey(tr.pos, nv, s);
	}

	private void applyPreset(Session s, int id, Project.EntityTrack tr, Poses.Preset pr) {
		double last = 0;
		for (Poses.Key k : pr.keys()) {
			double t = s.t + k.dt();
			double[] base = tr.pose.isEmpty() ? new double[18] : tr.pose.sample(t);
			for (int l = 0; l < 6; l++) {
				if (k.mask()[l]) {
					System.arraycopy(k.v(), l * 3, base, l * 3, 3);
					tr.limbs[l] = true;
				}
			}
			tr.pose.put(t, base, Ease.SMOOTH);
			last = Math.max(last, k.dt());
		}
		if (pr.keys().size() == 1) {
			// hold the pose for 3 seconds so it doesn't override the rest of the replay
			tr.pose.put(s.t + 60, pr.keys().get(0).v().clone(), Ease.SMOOTH);
			last = 60;
		}
		if (pr.yOffset() != 0) {
			double[] w = Playback.sampleEntity(id, s.t);
			if (w != null) {
				w[1] += pr.yOffset();
				tr.pos.put(s.t, w, Ease.SMOOTH);
				tr.pos.put(s.t + Math.max(60, last), w.clone(), Ease.SMOOTH);
			}
		}
		Hud.toast(pr.name() + " pose added", Hud.GOOD);
	}

	// ============================================================================================ actions
	private void togglePlay(Session s) {
		if (!s.playing && s.t >= s.proj.out - 0.01) {
			s.t = s.proj.in;
		}
		s.playing = !s.playing;
	}

	private void setIn(Session s) {
		s.proj.in = Math.max(0, Math.min(s.t, s.proj.out - 1));
	}

	private void setOut(Session s) {
		s.proj.out = Math.min(s.data.ticks - 1, Math.max(s.t, s.proj.in + 1));
	}

	private void addCamKey(Session s) {
		Channel.Key k = s.proj.camera.put(s.t, s.pose.clone(), Ease.SMOOTH);
		sel = null;
		int n = s.proj.camera.keys.size();
		Hud.toast("Camera key " + n + " at " + time(k.t) + (n == 2 ? " - press Path to follow it" : ""), Hud.GOOD);
	}

	private void addMarker(Session s) {
		s.proj.markers.add(new Project.Marker(s.t, "Marker " + (s.proj.markers.size() + 1)));
	}

	private void orbit(Session s) {
		int id = moveTarget(s);
		double cx, cy, cz;
		double[] w = id == Integer.MIN_VALUE ? null : Playback.sampleEntity(id, s.t);
		if (w != null) {
			cx = w[0];
			cy = w[1] + 1.0;
			cz = w[2];
		} else {
			double[] lp = Playback.lookPoint();
			cx = lp[0];
			cy = lp[1];
			cz = lp[2];
		}
		double dx = s.pose[0] - cx, dz = s.pose[2] - cz;
		double radius = Math.max(3, Math.hypot(dx, dz));
		double height = Math.max(-2, Math.min(8, s.pose[1] - cy));
		double start = Math.toDegrees(Math.atan2(dz, dx));
		Moves.orbit(s.proj, s.t, moveSeconds * 20, cx, cy, cz, radius, height, start, 360, s.pose[5]);
		s.mode = Cam.PATH;
		Hud.toast("Orbit added (" + (w != null ? entName(s, id) : "look point") + ")", Hud.GOOD);
	}

	private void follow(Session s) {
		int id = moveTarget(s);
		if (id == Integer.MIN_VALUE) {
			Hud.toast("Select a character to follow", Hud.WARN);
			return;
		}
		Moves.follow(s.proj, s.t, moveSeconds * 20, t -> {
			double[] w = Playback.sampleEntity(id, t);
			return w == null ? null : new double[] {w[0], w[1], w[2], w[6]};
		}, 4.5, 2.2, s.pose[5]);
		s.mode = Cam.PATH;
		Hud.toast("Follow cam added (" + entName(s, id) + ")", Hud.GOOD);
	}

	// ============================================================================================ modals
	private int[] modalBox(GuiGraphicsExtractor g, int w, int h, String title) {
		int x = (width - w) / 2, y = (height - h) / 2;
		g.fill(0, 0, width, height, 0x66000000);
		Hit block = hit(0, 0, width, height);
		if (block != null) {
			block.left = () -> {
			};
		}
		Ui.rrb(g, x, y, w, h, 6, Ui.C_PANEL, Ui.C_PANEL_BORDER);
		Ui.rr(g, x + 8, y + 8, 3, 12, 1, Ui.C_ACCENT);
		g.text(font, Component.literal(title).withStyle(ChatFormatting.BOLD), x + 16, y + 10, Ui.C_TEXT, false);
		button(g, x + w - 22, y + 6, 14, 14, "x", false, true, () -> modal = 0, "Close (Esc)");
		return new int[] {x, y};
	}

	private void drawRender(GuiGraphicsExtractor g, Session s) {
		Project p = s.proj;
		int[] o = modalBox(g, 300, 214, "Render video");
		int x = o[0] + 12, y = o[1] + 28, w = 276;
		int frames = p.frameTimes(p.renderFps, 60 * 60 * 60).length;
		label(g, "Range: " + time(p.in) + " - " + time(p.out) + "   " + frames + " frames (" + Studio.fmtTime(frames / (double) p.renderFps) + ")", x, y,
			Ui.C_SUB);
		y += 14;
		label(g, "Frame rate", x, y + 3, Ui.C_TEXT);
		int[] fps = {24, 30, 60};
		for (int i = 0; i < 3; i++) {
			final int f = fps[i];
			button(g, x + 110 + i * 56, y, 52, 14, f + " fps", p.renderFps == f, true, () -> p.renderFps = f, null);
		}
		y += 18;
		label(g, "Size", x, y + 3, Ui.C_TEXT);
		int mw = Minecraft.getInstance().getWindow().getWidth(), mh = Minecraft.getInstance().getWindow().getHeight();
		button(g, x + 110, y, 80, 14, "Full " + mh + "p", !p.renderHalf, true, () -> p.renderHalf = false, "The window's own resolution.");
		button(g, x + 194, y, 80, 14, "Half " + (mh / 2) + "p", p.renderHalf, true, () -> p.renderHalf = true, null);
		y += 18;
		label(g, "Shape", x, y + 3, Ui.C_TEXT);
		button(g, x + 110, y, 80, 14, "16:9", !p.renderVertical, true, () -> p.renderVertical = false, null);
		button(g, x + 194, y, 80, 14, "9:16 Shorts", p.renderVertical, true, () -> p.renderVertical = true, "Centre crop for Shorts/TikTok.");
		y += 18;
		label(g, "Format", x, y + 3, Ui.C_TEXT);
		boolean ff = Studio.hasFfmpeg();
		button(g, x + 110, y, 80, 14, "MP4", p.renderFormat == 0 && ff, ff, () -> p.renderFormat = 0, ff ? "H.264 via ffmpeg" : "Needs ffmpeg");
		button(g, x + 194, y, 80, 14, "PNG frames", p.renderFormat == 1 || !ff, true, () -> p.renderFormat = 1, "Numbered PNGs in a folder.");
		y += 20;
		int ow = mw, oh = mh;
		if (p.renderVertical) {
			int[] v = Pixels.vertical(mw, mh);
			ow = v[2];
			oh = v[3];
		}
		if (p.renderHalf) {
			ow /= 2;
			oh /= 2;
		}
		label(g, "Output " + (ow & ~1) + "x" + (oh & ~1) + (p.chroma ? "  -  green screen on" : "") + (p.camera.isEmpty() ? "  -  free camera" : ""), x, y,
			Ui.C_SUB);
		y += 11;
		for (String line : wrap(Studio.ffmpegStatus() + ". Renders go to .minecraft/replaystudio/renders. Keep the game window focused; it renders frame by frame.", w)) {
			label(g, line, x, y, ff ? 0xFF7A7A90 : Ui.C_WARN);
			y += 10;
		}
		y += 4;
		button(g, x, y, 130, 16, "Start render", true, true, () -> {
			String err = RenderJob.start(p);
			if (err != null) {
				Hud.toast(err, Hud.WARN);
			} else {
				modal = 0;
				s.playing = false;
				Playback.saveProject();
			}
		}, null);
		button(g, x + 136, y, 130, 16, "Open renders folder", false, true, () -> Studio.open(Studio.renders()), null);
	}

	private void drawPov(GuiGraphicsExtractor g, Session s) {
		List<ReplayData.Ent> ps = s.data.players();
		int h = 52 + Math.max(1, ps.size()) * 16;
		int[] o = modalBox(g, 220, Math.min(height - 20, h), "Player POV");
		int x = o[0] + 12, y = o[1] + 28;
		if (ps.isEmpty()) {
			label(g, "No players in this recording.", x, y, Ui.C_SUB);
		}
		String me = s.data.meta.getOrDefault("recorder", "");
		for (ReplayData.Ent e : ps) {
			boolean alive = e.alive(s.t);
			String n = (e.name.isEmpty() ? "Player" : e.name) + (e.name.equals(me) ? " (recorder)" : "") + (alive ? "" : " - not here now");
			button(g, x, y, 196, 14, n, s.mode == Cam.POV && s.povId == e.id, true, () -> {
				s.povId = e.id;
				s.mode = Cam.POV;
				s.selected = e.id;
				modal = 0;
			}, null);
			y += 16;
		}
		button(g, x, y + 4, 196, 14, "Back to free camera", false, true, () -> {
			setMode(s, Cam.FREE);
			modal = 0;
		}, null);
	}

	private void drawHelp(GuiGraphicsExtractor g) {
		String[] lines = {"Space  play / pause", "Left / Right  step 1 s  (Shift: 1 tick)", "Home / End  jump to in / out", "I / O  set in / out point",
			"W A S D  fly,  E / Q  up / down,  Ctrl  fast", "Right-drag  look around,  wheel  fly speed", "Left-click a character  select it",
			"K  camera keyframe,  M  marker,  Del  delete key", "C  cycle Free / Path / POV,  P  player POV", "G  9:16 guide,  Tab  hide editor,  R  render",
			"Timeline: wheel zoom, Shift+wheel pan, drag keys", "Esc  deselect / close (saves)"};
		int[] o = modalBox(g, 300, 40 + lines.length * 11, "Editor controls");
		for (int i = 0; i < lines.length; i++) {
			label(g, lines[i], o[0] + 14, o[1] + 28 + i * 11, Ui.C_TEXT);
		}
	}

	// ============================================================================================ input
	@Override
	protected boolean clickEmpty(double mx, double my, int button, boolean doubleClick) {
		Session s = s();
		if (s == null || modal != 0 || RenderJob.active()) {
			return true;
		}
		if (button == InputConstants.MOUSE_BUTTON_LEFT && (uiHidden || my < tlY)) {
			int id = Playback.pick(mx, my, width, height);
			s.selected = id;
			sel = null;
			return true;
		}
		return true;
	}

	@Override
	protected boolean dragEmpty(double mx, double my, int button, double dx, double dy) {
		Session s = s();
		if (s == null || RenderJob.active()) {
			return false;
		}
		if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
			if (s.mode != Cam.FREE) {
				System.arraycopy(s.pose, 0, s.free, 0, 6);
				s.mode = Cam.FREE;
			}
			s.free[3] += dx * 0.3;
			s.free[4] = Math.max(-90, Math.min(90, s.free[4] + dy * 0.3));
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		Session s = s();
		if (s == null || RenderJob.active() || modal != 0) {
			return true;
		}
		if (!uiHidden && x >= insX && x < insX + insW && y >= insY && y < insY + insH) {
			inspScroll -= (int) Math.round(sy * 20);
			return true;
		}
		if (!uiHidden && y >= tlY) {
			double span = viewEnd - viewStart;
			boolean shift = held.contains(InputConstants.KEY_LSHIFT) || held.contains(InputConstants.KEY_RSHIFT);
			if (shift) {
				double d = -sy * span * 0.1;
				viewStart += d;
				viewEnd += d;
			} else {
				double at = xToT(Math.max(ax0, Math.min(ax1, x)));
				double f = sy > 0 ? 0.8 : 1.25;
				double ns = Math.max(20, Math.min(s.data.ticks + 20, span * f));
				viewStart = at - (at - viewStart) * ns / span;
				viewEnd = viewStart + ns;
			}
			if (viewStart < 0) {
				viewEnd -= viewStart;
				viewStart = 0;
			}
			return true;
		}
		Config c = Config.get();
		c.flySpeed = Math.max(0.5, Math.min(100, c.flySpeed * (sy > 0 ? 1.15 : 1 / 1.15)));
		Hud.toast(String.format(Locale.ROOT, "Fly speed %.1f blocks/s", c.flySpeed), Hud.INFO);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		Session s = s();
		int k = event.key();
		if (s == null) {
			return super.keyPressed(event);
		}
		if (RenderJob.active()) {
			if (k == InputConstants.KEY_ESCAPE) {
				RenderJob.cancel();
			}
			return true;
		}
		held.add(k);
		boolean shift = held.contains(InputConstants.KEY_LSHIFT) || held.contains(InputConstants.KEY_RSHIFT);
		boolean ctrl = held.contains(InputConstants.KEY_LCONTROL) || held.contains(InputConstants.KEY_RCONTROL);
		if (k == InputConstants.KEY_ESCAPE) {
			if (modal != 0) {
				modal = 0;
			} else if (sel != null) {
				sel = null;
			} else if (s.selected != Integer.MIN_VALUE) {
				s.selected = Integer.MIN_VALUE;
			} else {
				onClose();
			}
			return true;
		}
		if (modal != 0) {
			return true;
		}
		if (k == InputConstants.KEY_SPACE) {
			togglePlay(s);
		} else if (k == InputConstants.KEY_LEFT) {
			setT(s, s.t - (shift ? 1 : 20));
		} else if (k == InputConstants.KEY_RIGHT) {
			setT(s, s.t + (shift ? 1 : 20));
		} else if (k == InputConstants.KEY_HOME) {
			setT(s, s.proj.in);
		} else if (k == InputConstants.KEY_END) {
			setT(s, s.proj.out);
		} else if (k == InputConstants.KEY_I) {
			setIn(s);
		} else if (k == InputConstants.KEY_O) {
			setOut(s);
		} else if (k == InputConstants.KEY_K) {
			addCamKey(s);
		} else if (k == InputConstants.KEY_M) {
			addMarker(s);
		} else if (k == InputConstants.KEY_DELETE || k == InputConstants.KEY_BACKSPACE) {
			if (sel != null) {
				sel.ch().keys.remove(sel.key());
				sel = null;
			}
		} else if (k == InputConstants.KEY_C && !ctrl) {
			Cam[] cs = Cam.values();
			setMode(s, cs[(s.mode.ordinal() + 1) % cs.length]);
		} else if (k == InputConstants.KEY_P) {
			modal = 2;
		} else if (k == InputConstants.KEY_G) {
			s.proj.verticalGuide = !s.proj.verticalGuide;
		} else if (k == InputConstants.KEY_TAB) {
			uiHidden = !uiHidden;
		} else if (k == InputConstants.KEY_R && !ctrl) {
			modal = 1;
		} else if (k == InputConstants.KEY_S && ctrl) {
			Playback.saveProject();
			Hud.toast("Project saved", Hud.GOOD);
		}
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		held.remove(event.key());
		return true;
	}

	@Override
	public void removed() {
		held.clear();
		Session s = s();
		if (s != null) {
			s.inFwd = s.inStrafe = s.inUp = 0;
		}
		Entity g = Playback.ghost(glowing);
		if (g != null) {
			g.setGlowingTag(false);
		}
		if (!closing) {
			closing = true;
			Playback.close();
		}
	}

	@Override
	public void onClose() {
		closing = true;
		Playback.close();
		Minecraft.getInstance().gui.setScreen(parent);
	}
}
