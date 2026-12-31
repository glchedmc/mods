package dev.glchd.lightstorage.selftest;
import dev.glchd.lightstorage.core.*;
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

check(Logic.kind(15,11,4)==1&&Logic.kind(11,11,4)==1,"bright light stores energy");
check(Logic.kind(0,11,4)==-1&&Logic.kind(4,11,4)==-1,"darkness creates hostile energy");
check(Logic.kind(7,11,4)==0,"middle light is neutral");
Config lightConfig=new Config();lightConfig.savedData.put("test:light",40.0);lightConfig.save(p);
check(Config.load(p).savedData.get("test:light")==40.0,"stored light persists");


  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
