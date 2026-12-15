package dev.glchd.structureprinter.schem;

import com.mojang.serialization.Dynamic;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Turns palette entries ("Name" + "Properties", or "id" + "properties", or a state string) into block states, upgrading old names. */
public final class BlockResolver {
	private final int dataVersion;
	private final List<String> unknown;
	private final Map<String, BlockState> cache = new HashMap<>();

	public BlockResolver(int dataVersion, List<String> unknown) {
		this.dataVersion = dataVersion;
		this.unknown = unknown;
	}

	public static int currentDataVersion() {
		return SharedConstants.getCurrentVersion().dataVersion().version();
	}

	/** Palette compound in either the old (Name/Properties) or the 26.x (id/properties) layout. */
	public BlockState fromTag(CompoundTag tag) {
		String name = tag.getStringOr("Name", tag.getStringOr("id", "minecraft:air"));
		CompoundTag props = tag.getCompound("Properties").orElse(tag.getCompoundOrEmpty("properties"));
		Map<String, String> p = new LinkedHashMap<>();
		for (String k : props.keySet()) {
			p.put(k, props.getStringOr(k, ""));
		}
		return resolve(name, p);
	}

	/** "minecraft:oak_stairs[facing=north,half=top]" */
	public BlockState fromString(String s) {
		String name = s;
		Map<String, String> p = new LinkedHashMap<>();
		int b = s.indexOf('[');
		if (b >= 0) {
			name = s.substring(0, b);
			String inner = s.substring(b + 1, s.endsWith("]") ? s.length() - 1 : s.length());
			for (String kv : inner.split(",")) {
				int e = kv.indexOf('=');
				if (e > 0) {
					p.put(kv.substring(0, e).trim(), kv.substring(e + 1).trim());
				}
			}
		}
		return resolve(name, p);
	}

	public BlockState resolve(String name, Map<String, String> props) {
		String key = name + props;
		BlockState cached = cache.get(key);
		if (cached != null) {
			return cached;
		}
		BlockState st = doResolve(name, props);
		cache.put(key, st);
		return st;
	}

	private BlockState doResolve(String name, Map<String, String> props) {
		String n = name;
		Map<String, String> p = props;
		int cur = currentDataVersion();
		if (dataVersion > 0 && dataVersion < cur) {
			try {
				CompoundTag in = new CompoundTag();
				in.putString("Name", name);
				if (!props.isEmpty()) {
					CompoundTag pt = new CompoundTag();
					props.forEach(pt::putString);
					in.put("Properties", pt);
				}
				Tag out = DataFixers.getDataFixer().update(References.BLOCK_STATE, new Dynamic<>(NbtOps.INSTANCE, in), dataVersion, cur).getValue();
				if (out instanceof CompoundTag ct) {
					n = ct.getStringOr("Name", ct.getStringOr("id", name));
					CompoundTag pt = ct.getCompound("Properties").orElse(ct.getCompoundOrEmpty("properties"));
					Map<String, String> np = new LinkedHashMap<>();
					for (String k : pt.keySet()) {
						np.put(k, pt.getStringOr(k, ""));
					}
					p = np;
				}
			} catch (Throwable ignored) {
				// fall back to the names as written
			}
		}
		Identifier id = Identifier.tryParse(n);
		Optional<Block> block = id == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(id);
		if (block.isEmpty() || (block.get() == Blocks.AIR && !n.endsWith("air"))) {
			if (!unknown.contains(name)) {
				unknown.add(name);
			}
			return Blocks.AIR.defaultBlockState();
		}
		BlockState st = block.get().defaultBlockState();
		for (Map.Entry<String, String> e : p.entrySet()) {
			Property<?> prop = block.get().getStateDefinition().getProperty(e.getKey());
			if (prop != null) {
				st = with(st, prop, e.getValue());
			}
		}
		return st;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState st, Property<T> prop, String value) {
		Optional<T> v = prop.getValue(value);
		return v.isPresent() ? st.setValue(prop, v.get()) : st;
	}

	/** Old layout palette entry (Name/Properties) plus the 26.x keys (id/properties), so any reader understands it. */
	public static CompoundTag toTag(BlockState st) {
		CompoundTag t = new CompoundTag();
		String name = BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
		t.putString("Name", name);
		if (!st.isSingletonState()) {
			CompoundTag p = new CompoundTag();
			st.getValues().forEach(v -> p.putString(v.property().getName(), v.valueName()));
			t.put("Properties", p);
		}
		return t;
	}
}
