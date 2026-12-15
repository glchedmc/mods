package dev.glchd.fullchunkrender;

import it.unimi.dsi.fastutil.longs.LongList;

/** One chunk renderer (vanilla or Sodium). */
public interface SectionBackend {
	String name();

	/** 1 = built (has a mesh, even an empty one), 0 = waiting to be built, -1 = renderer has no slot for it yet. */
	int state(long sectionNode);

	/** Called twice a second with every section that should be built but is not. */
	void repair(LongList pending);
}
