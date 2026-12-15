package dev.glchd.fullchunkrender;

public final class Backends {
	private Backends() {
	}

	private static SectionBackend backend;

	public static SectionBackend get() {
		if (backend == null) {
			backend = FullChunkRender.sodiumLoaded() ? new dev.glchd.fullchunkrender.sodium.SodiumBackend() : new VanillaBackend();
		}
		return backend;
	}
}
