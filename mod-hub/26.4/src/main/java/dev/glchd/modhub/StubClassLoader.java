package dev.glchd.modhub;

import java.io.IOException;
import java.io.InputStream;
import java.util.Set;

/**
 * Child-first loader used only when the real Mod Menu jar is not installed.
 * It defines the tiny ModMenuApi / ConfigScreenFactory stub from resources,
 * then re-defines each mod's {@code ModMenuCompat} class so it can link
 * against that stub. Everything else (Minecraft, the actual settings
 * screens) is loaded from the parent game classloader.
 *
 * The stub is <em>not</em> on Mod Hub's regular classpath, so it cannot
 * clash with a real Mod Menu install.
 */
final class StubClassLoader extends ClassLoader {
	private static final String API_PREFIX = "com.terraformersmc.modmenu.api.";
	private final Set<String> entrypointClasses;

	StubClassLoader(ClassLoader parent, Set<String> entrypointClasses) {
		super("mod-hub-modmenu-stub", parent);
		this.entrypointClasses = entrypointClasses;
	}

	@Override
	protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
		synchronized (getClassLoadingLock(name)) {
			Class<?> found = findLoadedClass(name);
			if (found == null) {
				if (name.startsWith(API_PREFIX) || entrypointClasses.contains(name)) {
					found = findClass(name);
				} else {
					found = getParent().loadClass(name);
				}
			}
			if (resolve) {
				resolveClass(found);
			}
			return found;
		}
	}

	@Override
	protected Class<?> findClass(String name) throws ClassNotFoundException {
		byte[] bytes = name.startsWith(API_PREFIX) ? readStubBytes(name) : readParentBytes(name);
		return defineClass(name, bytes, 0, bytes.length);
	}

	private static byte[] readStubBytes(String name) throws ClassNotFoundException {
		String path = "/assets/mod_hub/stubs/" + name.replace('.', '/') + ".class";
		try (InputStream in = StubClassLoader.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new ClassNotFoundException(name + " (missing stub resource " + path + ")");
			}
			return in.readAllBytes();
		} catch (IOException e) {
			throw new ClassNotFoundException(name, e);
		}
	}

	private byte[] readParentBytes(String name) throws ClassNotFoundException {
		String path = name.replace('.', '/') + ".class";
		try (InputStream in = getParent().getResourceAsStream(path)) {
			if (in == null) {
				throw new ClassNotFoundException(name);
			}
			return in.readAllBytes();
		} catch (IOException e) {
			throw new ClassNotFoundException(name, e);
		}
	}
}
