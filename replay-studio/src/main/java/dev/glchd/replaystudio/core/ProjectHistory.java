package dev.glchd.replaystudio.core;

import com.google.gson.Gson;
import java.util.ArrayDeque;
import java.util.Deque;

/** Pure-Java Undo / Redo snapshot stack for Project edits (up to MAX_STEPS states). */
public final class ProjectHistory {
	public static final int MAX_STEPS = 50;
	private static final Gson GSON = new Gson();
	private final Deque<String> undo = new ArrayDeque<>();
	private final Deque<String> redo = new ArrayDeque<>();
	private String lastSaved = "";

	public void clear() {
		undo.clear();
		redo.clear();
		lastSaved = "";
	}

	/** Captures the current project state before a mutation. Skips duplicate consecutive snapshots. */
	public void checkpoint(Project p) {
		if (p == null) {
			return;
		}
		String snap = GSON.toJson(p);
		if (!undo.isEmpty() && undo.peekLast().equals(snap)) {
			return;
		}
		undo.addLast(snap);
		while (undo.size() > MAX_STEPS) {
			undo.removeFirst();
		}
		redo.clear();
		lastSaved = snap;
	}

	public boolean canUndo() {
		return !undo.isEmpty();
	}

	public boolean canRedo() {
		return !redo.isEmpty();
	}

	public int undoCount() {
		return undo.size();
	}

	public int redoCount() {
		return redo.size();
	}

	/** Restores the previous snapshot and pushes current into redo. Returns restored Project or null. */
	public Project undo(Project current, int ticks) {
		if (undo.isEmpty() || current == null) {
			return null;
		}
		redo.addLast(GSON.toJson(current));
		while (redo.size() > MAX_STEPS) {
			redo.removeFirst();
		}
		String prev = undo.removeLast();
		Project restored = GSON.fromJson(prev, Project.class);
		if (restored != null) {
			restored.normalize(ticks);
		}
		lastSaved = prev;
		return restored;
	}

	/** Restores the next snapshot from redo and pushes current into undo. Returns restored Project or null. */
	public Project redo(Project current, int ticks) {
		if (redo.isEmpty() || current == null) {
			return null;
		}
		undo.addLast(GSON.toJson(current));
		while (undo.size() > MAX_STEPS) {
			undo.removeFirst();
		}
		String next = redo.removeLast();
		Project restored = GSON.fromJson(next, Project.class);
		if (restored != null) {
			restored.normalize(ticks);
		}
		lastSaved = next;
		return restored;
	}

	public String lastSnapshot() {
		return lastSaved;
	}
}
