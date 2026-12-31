package dev.glchd.mobpuzzle.core;
import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Config {
 public static final String[] SETTINGS={"patternSeconds","completeSeconds","tileCount","eruptionDamage","requireMobs","completedColor","dangerColor","effectColor","intensity","grace","dimensionScaling","stopAtDragon","affectCreative","particles","sounds"};
 public boolean enabled=false;
 public boolean completed=false;
 public long ticks=0;
 public long graceUntil=0;
 public int kills=0;
 public List<Change> changes=new ArrayList<>();
 public static final class Change {
  public String dim;
  public long pos;
  public String original,originalTag;
  public String replacement;
  public long expires;
  public transient net.minecraft.world.level.block.state.BlockState originalState;
 }
    public int patternSeconds = 20;
    public int completeSeconds = 10;
    public int tileCount = 4;
    public double eruptionDamage = 4.0;
    public boolean requireMobs = true;
    public int completedColor = 0x62F27A;
    public int dangerColor = 0xFFB23F;
    public int effectColor = 0x40E0D0;
    public int intensity = 100;
    public int grace = 5;
    public boolean dimensionScaling = true;
    public boolean stopAtDragon = true;
    public boolean affectCreative = false;
    public boolean particles = true;
    public boolean sounds = true;
    public boolean hudEnabled = true;
    public boolean showTitle = true;
    public boolean showStats = true;
    public int corner = 0;
    public int offsetX = 4;
    public int offsetY = 4;
    public double scale = 1.0;
    public int bgOpacity = 80;
    public int accentColor = 0x40E0D0;
    public int textColor = 0xF2F7FF;
    public int bgColor = 0x101016;

public void resetProgress(){ticks=0;graceUntil=0;kills=0;completed=false;}
public void sanitize(){
        patternSeconds = Math.max(5, Math.min(90, patternSeconds));
        completeSeconds = Math.max(4, Math.min(30, completeSeconds));
        tileCount = Math.max(2, Math.min(8, tileCount));
        if (!Double.isFinite(eruptionDamage)) eruptionDamage = 4.0;
        eruptionDamage = Math.max(0.0, Math.min(16.0, eruptionDamage));

        completedColor &= 0xFFFFFF;
        dangerColor &= 0xFFFFFF;
        effectColor &= 0xFFFFFF;
        intensity = Math.max(25, Math.min(300, intensity));
        grace = Math.max(0, Math.min(60, grace));








        corner = Math.max(0, Math.min(3, corner));
        offsetX = Math.max(0, Math.min(300, offsetX));
        offsetY = Math.max(0, Math.min(300, offsetY));
        if (!Double.isFinite(scale)) scale = 1.0;
        scale = Math.max(0.5, Math.min(3, scale));
        bgOpacity = Math.max(0, Math.min(100, bgOpacity));
        accentColor &= 0xFFFFFF;
        textColor &= 0xFFFFFF;
        bgColor &= 0xFFFFFF;

 if(ticks<0)ticks=0;
 if(changes==null)changes=new ArrayList<>();
 changes.removeIf(ch->ch==null||ch.dim==null||ch.original==null||ch.replacement==null);
}

 private static final Gson GSON=new GsonBuilder().setPrettyPrinting().create();
 public static Config load(Path file){
  try{
   if(Files.exists(file)){Config c=GSON.fromJson(Files.readString(file,StandardCharsets.UTF_8),Config.class);if(c!=null){c.sanitize();return c;}}
  }catch(Exception e){
   try{Files.copy(file,file.resolveSibling(file.getFileName()+".broken"),StandardCopyOption.REPLACE_EXISTING);}catch(Exception ignored){}
  }
  Config c=new Config();c.sanitize();return c;
 }
 public void save(Path file)throws Exception{
  sanitize();
  if(file.getParent()!=null)Files.createDirectories(file.getParent());
  Path tmp=file.resolveSibling(file.getFileName()+".tmp");
  Files.writeString(tmp,GSON.toJson(this),StandardCharsets.UTF_8);
  Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
 }
}
