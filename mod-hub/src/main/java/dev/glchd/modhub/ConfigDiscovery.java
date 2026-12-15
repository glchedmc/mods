package dev.glchd.modhub;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.gui.screens.Screen;

import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Finds every installed mod that advertises a Mod Menu settings screen.
 * When the real Mod Menu jar is present, this uses
 * {@link FabricLoader#getEntrypointContainers}. When it isn't, the same
 * {@code modmenu} entrypoints are read from each mod's {@code fabric.mod.json}
 * and loaded against a tiny API stub so the other mods do not need Mod Menu
 * at runtime, and do not need any changes.
 */
public final class ConfigDiscovery {
	public interface Factory {
		Screen create(Screen parent) throws Exception;
	}

	public record ModConfig(String modId, String name, String version, Factory factory) {
	}

	public record Result(List<ModConfig> mods, List<String> failed) {
	}

	private ConfigDiscovery() {
	}

	public static Result discover() {
		List<ModConfig> mods = new ArrayList<>();
		List<String> failed = new ArrayList<>();
		if (modMenuApiPresent()) {
			discoverFromEntrypointContainers(mods, failed);
		} else {
			discoverWithStub(mods, failed);
		}
		mods.sort(Comparator.comparing(m -> m.name, String.CASE_INSENSITIVE_ORDER));
		return new Result(List.copyOf(mods), List.copyOf(failed));
	}

	private static boolean modMenuApiPresent() {
		if (FabricLoader.getInstance().isModLoaded("modmenu")) {
			return true;
		}
		try {
			Class.forName("com.terraformersmc.modmenu.api.ModMenuApi", false, ConfigDiscovery.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException e) {
			return false;
		}
	}

	/**
	 * Official path: Fabric already instantiated each {@code modmenu} entrypoint
	 * against the real Mod Menu API.
	 */
	private static void discoverFromEntrypointContainers(List<ModConfig> mods, List<String> failed) {
		try {
			@SuppressWarnings("unchecked")
			Class<Object> api = (Class<Object>) Class.forName("com.terraformersmc.modmenu.api.ModMenuApi");
			List<EntrypointContainer<Object>> containers = FabricLoader.getInstance().getEntrypointContainers("modmenu", api);
			for (EntrypointContainer<Object> container : containers) {
				ModMetadata meta = container.getProvider().getMetadata();
				if (ModHubClient.MOD_ID.equals(meta.getId())) {
					continue;
				}
				try {
					Factory factory = extractFactory(container.getEntrypoint());
					if (factory == null) {
						failed.add(meta.getName() + " (" + meta.getId() + "): no config screen factory");
						continue;
					}
					mods.add(entry(meta, factory));
				} catch (Throwable t) {
					failed.add(describe(meta, t));
					ModHubClient.LOGGER.warn("Could not read settings screen for {}", meta.getId(), t);
				}
			}
		} catch (Throwable t) {
			ModHubClient.LOGGER.warn("getEntrypointContainers(modmenu) failed, falling back to metadata", t);
			discoverWithStub(mods, failed);
		}
	}

	/**
	 * No Mod Menu installed: load each advertised {@code ModMenuCompat} against
	 * our compile-compatible stub so {@code getModConfigScreenFactory()} still
	 * returns the screen constructor.
	 */
	private static void discoverWithStub(List<ModConfig> mods, List<String> failed) {
		Set<String> classes = new HashSet<>();
		List<ModContainer> providers = new ArrayList<>();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			if (ModHubClient.MOD_ID.equals(mod.getMetadata().getId())) {
				continue;
			}
			List<String> found = readModMenuClasses(mod);
			if (!found.isEmpty()) {
				classes.addAll(found);
				providers.add(mod);
			}
		}
		ClassLoader loader = new StubClassLoader(ConfigDiscovery.class.getClassLoader(), classes);
		for (ModContainer mod : providers) {
			ModMetadata meta = mod.getMetadata();
			for (String className : readModMenuClasses(mod)) {
				try {
					Class<?> cls = Class.forName(className, true, loader);
					Object inst = cls.getDeclaredConstructor().newInstance();
					Factory factory = extractFactory(inst);
					if (factory == null) {
						failed.add(meta.getName() + " (" + meta.getId() + "): no config screen factory");
						continue;
					}
					mods.add(entry(meta, factory));
				} catch (Throwable t) {
					failed.add(describe(meta, t));
					ModHubClient.LOGGER.warn("Could not load settings screen for {} ({})", meta.getId(), className, t);
				}
			}
		}
	}

	private static ModConfig entry(ModMetadata meta, Factory factory) {
		return new ModConfig(meta.getId(), meta.getName(), meta.getVersion().getFriendlyString(), factory);
	}

	private static String describe(ModMetadata meta, Throwable t) {
		Throwable root = t;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		return meta.getName() + " (" + meta.getId() + "): " + root.getClass().getSimpleName() + ": " + root.getMessage();
	}

	private static Factory extractFactory(Object apiInstance) {
		if (apiInstance == null) {
			return null;
		}
		Object factory = invoke(apiInstance, "getModConfigScreenFactory");
		Factory wrapped = wrapFactory(factory);
		if (wrapped != null) {
			return wrapped;
		}
		Object map = invoke(apiInstance, "getProvidedConfigScreenFactories");
		if (map instanceof java.util.Map<?, ?> provided) {
			for (Object value : provided.values()) {
				Factory one = wrapFactory(value);
				if (one != null) {
					return one;
				}
			}
		}
		return null;
	}

	private static Factory wrapFactory(Object factory) {
		if (factory == null) {
			return null;
		}
		try {
			Method create = publicMethod(factory.getClass(), "create", Screen.class);
			return parent -> {
				Object screen = create.invoke(factory, parent);
				if (screen instanceof Screen s) {
					return s;
				}
				return null;
			};
		} catch (ReflectiveOperationException e) {
			ModHubClient.LOGGER.warn("Config factory {} has no create(Screen)", factory.getClass().getName(), e);
			return null;
		}
	}

	/**
	 * Finds a method through a public interface or superclass, so lambda / hidden classes
	 * (e.g. {@code ModMenuCompat$$Lambda}) can be invoked without IllegalAccessException.
	 */
	private static Method publicMethod(Class<?> cls, String name, Class<?>... args) throws NoSuchMethodException {
		java.util.ArrayDeque<Class<?>> todo = new java.util.ArrayDeque<>();
		todo.add(cls);
		while (!todo.isEmpty()) {
			Class<?> c = todo.poll();
			if (java.lang.reflect.Modifier.isPublic(c.getModifiers()) && !c.isHidden()) {
				try {
					return c.getMethod(name, args);
				} catch (NoSuchMethodException ignored) {
				}
			}
			todo.addAll(java.util.List.of(c.getInterfaces()));
			if (c.getSuperclass() != null) {
				todo.add(c.getSuperclass());
			}
		}
		Method m = cls.getMethod(name, args);
		m.setAccessible(true);
		return m;
	}

	private static Object invoke(Object target, String method) {
		try {
			return publicMethod(target.getClass(), method).invoke(target);
		} catch (NoSuchMethodException e) {
			return null;
		} catch (ReflectiveOperationException e) {
			ModHubClient.LOGGER.warn("Calling {} on {} failed", method, target.getClass().getName(), e);
			return null;
		}
	}

	private static List<String> readModMenuClasses(ModContainer mod) {
		Optional<Path> path = mod.findPath("fabric.mod.json");
		if (path.isEmpty()) {
			return List.of();
		}
		try (Reader reader = Files.newBufferedReader(path.get())) {
			JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
			if (!root.has("entrypoints") || !root.get("entrypoints").isJsonObject()) {
				return List.of();
			}
			JsonObject entrypoints = root.getAsJsonObject("entrypoints");
			if (!entrypoints.has("modmenu")) {
				return List.of();
			}
			List<String> out = new ArrayList<>();
			JsonElement element = entrypoints.get("modmenu");
			if (element.isJsonArray()) {
				JsonArray array = element.getAsJsonArray();
				for (JsonElement item : array) {
					String value = entryValue(item);
					if (value != null) {
						out.add(value);
					}
				}
			} else {
				String value = entryValue(element);
				if (value != null) {
					out.add(value);
				}
			}
			return out;
		} catch (Exception e) {
			ModHubClient.LOGGER.warn("Could not read fabric.mod.json for {}", mod.getMetadata().getId(), e);
			return List.of();
		}
	}

	private static String entryValue(JsonElement element) {
		if (element == null || element.isJsonNull()) {
			return null;
		}
		if (element.isJsonPrimitive()) {
			return element.getAsString();
		}
		if (element.isJsonObject() && element.getAsJsonObject().has("value")) {
			return element.getAsJsonObject().get("value").getAsString();
		}
		return null;
	}
}
