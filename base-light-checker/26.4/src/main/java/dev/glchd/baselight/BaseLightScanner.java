package dev.glchd.baselight;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public final class BaseLightScanner {
   private static final Long2ObjectOpenHashMap<IntArrayList> COLUMNS = new Long2ObjectOpenHashMap();
   private static final LongOpenHashSet DIRTY = new LongOpenHashSet();
   private static final LongArrayFIFOQueue DIRTY_QUEUE = new LongArrayFIFOQueue();
   private static final int COLUMNS_PER_TICK = 256;
   private static final int LIGHT_REACH = 15;
   private static final int RECENTER_AFTER = 4;
   private static ClientLevel scanningLevel;
   private static int originX;
   private static int originY;
   private static int originZ;
   private static int scanRadius;
   private static int cursor;
   private static int lastSpotCount;

   private BaseLightScanner() {
   }

   public static void clear() {
      COLUMNS.clear();
      DIRTY.clear();
      DIRTY_QUEUE.clear();
      scanningLevel = null;
      cursor = 0;
      lastSpotCount = 0;
   }

   public static void kick() {
      DIRTY.clear();
      DIRTY_QUEUE.clear();
      cursor = 0;
      scanningLevel = null;
   }

   public static int spotCount() {
      return lastSpotCount;
   }

   static Long2ObjectOpenHashMap<IntArrayList> columns() {
      return COLUMNS;
   }

   public static void onBlockChanged(BlockPos pos) {
      if (scanningLevel != null && BaseLightConfig.get().enabled) {
         int r = 15;
         int x0 = pos.getX() - r;
         int x1 = pos.getX() + r;
         int z0 = pos.getZ() - r;
         int z1 = pos.getZ() + r;

         for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
               markDirty(x, z);
            }
         }
      }
   }

   static void onChunkUnloaded(int chunkX, int chunkZ) {
      if (!COLUMNS.isEmpty()) {
         int x0 = chunkX << 4;
         int z0 = chunkZ << 4;

         for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
               COLUMNS.remove(packXz(x, z));
            }
         }
      }
   }

   public static void tick(Minecraft mc) {
      BaseLightConfig cfg = BaseLightConfig.get();
      if (!cfg.enabled) {
         if (!COLUMNS.isEmpty() || scanningLevel != null) {
            clear();
         }
      } else {
         ClientLevel level = mc.level;
         LocalPlayer player = mc.player;
         if (level != null && player != null) {
            int radius = cfg.radius;
            int px = player.getBlockX();
            int py = player.getBlockY();
            int pz = player.getBlockZ();
            if (level != scanningLevel || radius != scanRadius || chebyshev(px, py, pz, originX, originY, originZ) >= 4) {
               recenter(level, px, py, pz, radius);
            }

            int budget = 256;
            budget -= drainDirty(level, originX, originY, originZ, radius, budget);
            int size = radius * 2 + 1;
            int total = size * size;
            if (total > 0) {
               if (cursor >= total) {
                  cursor = 0;
               }

               for (int scanned = 0; budget > 0 && scanned < total; scanned++) {
                  int i = cursor;
                  cursor = (cursor + 1) % total;
                  int dx = i % size - radius;
                  int dz = i / size - radius;
                  scanColumn(level, originX + dx, originY, originZ + dz, radius);
                  budget--;
               }

               recount(px, py, pz, radius);
            }
         } else {
            clear();
         }
      }
   }

   private static void recenter(ClientLevel level, int px, int py, int pz, int radius) {
      scanningLevel = level;
      originX = px;
      originY = py;
      originZ = pz;
      scanRadius = radius;
      cursor = 0;
      int keep = radius + 4;
      COLUMNS.long2ObjectEntrySet().removeIf(e -> {
         int x = unpackX(e.getLongKey());
         int z = unpackZ(e.getLongKey());
         return chebyshev(x, py, z, px, py, pz) > keep;
      });
      DIRTY.removeIf(key -> chebyshev(unpackX(key), py, unpackZ(key), px, py, pz) > keep);
   }

   private static int drainDirty(ClientLevel level, int ox, int oy, int oz, int radius, int budget) {
      int used = 0;

      while (used < budget && !DIRTY_QUEUE.isEmpty()) {
         long key = DIRTY_QUEUE.dequeueLong();
         if (DIRTY.remove(key)) {
            int x = unpackX(key);
            int z = unpackZ(key);
            if (chebyshev(x, oy, z, ox, oy, oz) > radius) {
               COLUMNS.remove(key);
            } else {
               scanColumn(level, x, oy, z, radius);
               used++;
            }
         }
      }

      if (DIRTY_QUEUE.isEmpty() && !DIRTY.isEmpty()) {
         DIRTY.clear();
      }

      return used;
   }

   private static void markDirty(int x, int z) {
      long key = packXz(x, z);
      if (DIRTY.add(key)) {
         DIRTY_QUEUE.enqueue(key);
      }
   }

   private static void scanColumn(ClientLevel level, int x, int oy, int z, int radius) {
      long key = packXz(x, z);
      IntArrayList list = (IntArrayList)COLUMNS.get(key);
      if (list != null) {
         list.clear();
      }

      int chunkX = x >> 4;
      int chunkZ = z >> 4;
      LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
      if (chunk == null) {
         if (list != null && list.isEmpty()) {
            COLUMNS.remove(key);
         }
      } else {
         int minY = Math.max(level.getMinY(), oy - radius);
         int maxY = Math.min(level.getMaxY() - 2, oy + radius);
         if (minY > maxY) {
            if (list != null && list.isEmpty()) {
               COLUMNS.remove(key);
            }
         } else {
            MutableBlockPos surface = new MutableBlockPos();
            MutableBlockPos feet = new MutableBlockPos();
            MutableBlockPos head = new MutableBlockPos();

            for (int y = minY; y <= maxY; y++) {
               surface.set(x, y, z);
               BlockState below = level.getBlockState(surface);
               if (!below.isAir() && below.isValidSpawn(level, surface, EntityTypes.ZOMBIE)) {
                  feet.set(x, y + 1, z);
                  head.set(x, y + 2, z);
                  BlockState feetState = level.getBlockState(feet);
                  if (NaturalSpawner.isValidEmptySpawnBlock(level, feet, feetState, feetState.getFluidState(), EntityTypes.ZOMBIE)) {
                     BlockState headState = level.getBlockState(head);
                     if (NaturalSpawner.isValidEmptySpawnBlock(level, head, headState, headState.getFluidState(), EntityTypes.ZOMBIE)
                        && level.getBrightness(LightLayer.BLOCK, feet) <= 0
                        && level.getWorldBorder().isWithinBounds(feet)) {
                        boolean skyLit = level.getBrightness(LightLayer.SKY, feet) > 0;
                        if (list == null) {
                           list = new IntArrayList(8);
                           COLUMNS.put(key, list);
                        }

                        list.add(y << 1 | (skyLit ? 1 : 0));
                     }
                  }
               }
            }

            if (list != null && list.isEmpty()) {
               COLUMNS.remove(key);
            }
         }
      }
   }

   private static void recount(int px, int py, int pz, int radius) {
      int n = 0;
      boolean showSky = BaseLightConfig.get().showSkyLitSpots;
      ObjectIterator var6 = COLUMNS.long2ObjectEntrySet().iterator();

      while (var6.hasNext()) {
         Entry<IntArrayList> e = (Entry<IntArrayList>)var6.next();
         int x = unpackX(e.getLongKey());
         int z = unpackZ(e.getLongKey());
         IntArrayList list = (IntArrayList)e.getValue();
         if (list != null) {
            int i = 0;

            for (int s = list.size(); i < s; i++) {
               int packed = list.getInt(i);
               int y = packed >> 1;
               boolean skyLit = (packed & 1) != 0;
               if ((!skyLit || showSky) && chebyshev(x, y, z, px, py, pz) <= radius) {
                  n++;
               }
            }
         }
      }

      lastSpotCount = n;
   }

   static int chebyshev(int x, int y, int z, int ox, int oy, int oz) {
      return Math.max(Math.max(Math.abs(x - ox), Math.abs(y - oy)), Math.abs(z - oz));
   }

   static long packXz(int x, int z) {
      return (long)x << 32 ^ z & 4294967295L;
   }

   static int unpackX(long key) {
      return (int)(key >> 32);
   }

   static int unpackZ(long key) {
      return (int)key;
   }
}
