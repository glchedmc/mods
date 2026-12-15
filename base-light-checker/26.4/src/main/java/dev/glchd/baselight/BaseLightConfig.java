package dev.glchd.baselight;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class BaseLightConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static BaseLightConfig INSTANCE = new BaseLightConfig();
   public static final int MIN_RADIUS = 8;
   public static final int MAX_RADIUS = 48;
   public static final int DEFAULT_RADIUS = 24;
   public boolean enabled = true;
   public int radius = 24;
   public int darkColor = 16726843;
   public int skyLitColor = 16765514;
   public boolean showSkyLitSpots = true;
   public boolean throughWalls = true;
   public float strokeWidth = 2.0F;

   public static BaseLightConfig get() {
      return INSTANCE;
   }

   private static Path file() {
      return FabricLoader.getInstance().getConfigDir().resolve("base-light-checker.json");
   }

   public static void load() {
      Path f = file();
      if (Files.exists(f)) {
         try {
            BaseLightConfig c = (BaseLightConfig)GSON.fromJson(Files.readString(f), BaseLightConfig.class);
            if (c != null) {
               INSTANCE = c;
            }
         } catch (Exception var2) {
            BaseLightMod.LOGGER.warn("Could not read {}, using defaults: {}", f, var2.toString());
         }
      }

      INSTANCE.clamp();
      save();
   }

   public static void save() {
      INSTANCE.clamp();

      try {
         Files.createDirectories(file().getParent());
         Files.writeString(file(), GSON.toJson(INSTANCE));
      } catch (Exception var1) {
         BaseLightMod.LOGGER.warn("Could not save config: {}", var1.toString());
      }
   }

   public void clamp() {
      this.radius = Math.max(8, Math.min(48, this.radius));
      this.darkColor &= 16777215;
      this.skyLitColor &= 16777215;
      this.strokeWidth = Math.max(0.5F, Math.min(6.0F, this.strokeWidth));
   }
}
