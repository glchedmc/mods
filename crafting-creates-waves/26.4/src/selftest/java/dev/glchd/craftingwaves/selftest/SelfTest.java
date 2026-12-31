package dev.glchd.craftingwaves.selftest;
import dev.glchd.craftingwaves.core.*;
import java.nio.file.*;
public final class SelfTest {
 static int checks;
 static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 public static void main(String[] args)throws Exception{
  Path dir=Files.createTempDirectory("challenge-test");
  try{
   Config c=new Config();
   check(!c.enabled,"challenge starts stopped");
   c.enabled=true;c.ticks=123;c.intensity=999;c.grace=-2;
   Path p=dir.resolve("c.json");c.save(p);
   Config d=Config.load(p);
   check(d.enabled&&d.ticks==123,"world progress persists");
   check(d.intensity==300&&d.grace==0,"settings are clamped");
   d.resetProgress();check(d.ticks==0&&d.kills==0&&!d.completed,"reset progress");
   Files.writeString(p,"invalid {");
   check(!Config.load(p).enabled,"corrupt config falls back");

check(Logic.kind("minecraft:iron_pickaxe")==1,"pickaxes give haste");
check(Logic.kind("minecraft:diamond_chestplate")==2,"armor gives resistance");
check(Logic.kind("minecraft:iron_sword")==3,"weapons give strength");
check(Logic.kind("minecraft:oak_planks")==0,"ordinary blocks give no bonus");
check(Logic.noise(10,0)>Logic.noise(10,1),"ordinary crafting is noisier");
check(Logic.material("minecraft:diamond")>Logic.material("minecraft:stick"),"materials differ");


  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
