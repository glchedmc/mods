package dev.glchd.returningchunks.core;
import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Config {
 public static final String[] SETTINGS={"interval","warning","area","killsToMove","blocksToMove","verticalLimit","penaltySeconds","guide","warningColor","dangerColor","effectColor","intensity","grace","dimensionScaling","stopAtDragon","affectCreative","particles","sounds"};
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
    public int interval = 180;
    public int warning = 30;
    public int area = 0;
    public int killsToMove = 5;
    public int blocksToMove = 150;
    public boolean verticalLimit = false;
    public int penaltySeconds = 10;
    public boolean guide = true;
    public int warningColor = 0xFFD166;
    public int dangerColor = 0xFF4545;
    public int effectColor = 0x4CC9F0;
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
    public int corner = 1;
    public int offsetX = 4;
    public int offsetY = 4;
    public double scale = 1.0;
    public int bgOpacity = 80;
    public int accentColor = 0x4CC9F0;
    public int textColor = 0xF2F7FF;
    public int bgColor = 0x101016;

 public Map<String,Anchor> savedData=new HashMap<>();
 public static final class Anchor{
  public String dim;public int x,y,z;public long remaining;
  public long overdue;public boolean left;public int kills,blocks;public boolean movePending;
 }

public void resetProgress(){ticks=0;graceUntil=0;kills=0;completed=false;}
public void sanitize(){
        interval = Math.max(30, Math.min(1200, interval));
        warning = Math.max(5, Math.min(120, warning));
        area = Math.max(0, Math.min(1, area));
        killsToMove = Math.max(1, Math.min(30, killsToMove));
        blocksToMove = Math.max(20, Math.min(1000, blocksToMove));

        penaltySeconds = Math.max(3, Math.min(60, penaltySeconds));

        warningColor &= 0xFFFFFF;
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
if(savedData==null)savedData=new HashMap<>();savedData.values().removeIf(a->a==null||a.dim==null);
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
