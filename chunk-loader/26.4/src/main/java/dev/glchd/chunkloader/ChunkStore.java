package dev.glchd.chunkloader;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** The chunks Chunk Loader keeps loaded in one dimension. Saved with the world (data/chunk_loader/chunks.dat inside each dimension). */
public final class ChunkStore extends SavedData {
	public static final Codec<ChunkStore> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.LONG.listOf().optionalFieldOf("chunks", List.of()).forGetter(ChunkStore::asList)
	).apply(i, ChunkStore::new));
	public static final SavedDataType<ChunkStore> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(ChunkLoaderMod.MOD_ID, "chunks"), ChunkStore::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private final LongSet chunks = new LongLinkedOpenHashSet();

	public ChunkStore() {
	}

	private ChunkStore(List<Long> list) {
		chunks.addAll(list);
	}

	public static ChunkStore get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	private List<Long> asList() {
		return new LongArrayList(chunks);
	}

	public LongSet chunks() {
		return chunks;
	}

	public boolean add(long packed) {
		boolean b = chunks.add(packed);
		if (b) {
			setDirty();
		}
		return b;
	}

	public boolean remove(long packed) {
		boolean b = chunks.remove(packed);
		if (b) {
			setDirty();
		}
		return b;
	}

	public void clear() {
		if (!chunks.isEmpty()) {
			chunks.clear();
			setDirty();
		}
	}
}
