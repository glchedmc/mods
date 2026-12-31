package dev.glchd.traveldirection.selftest;
import dev.glchd.traveldirection.core.*;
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

check(Logic.direction(0,0)==0&&Logic.direction(4,0)==0&&Logic.direction(3,0)==3,"clockwise cycle wraps");
check(Logic.direction(1,1)==2,"opposite direction pattern");
check(Math.abs(Logic.alignment(0,-1,0,-1)-1)<1e-9,"moving north aligns");
check(Math.abs(Logic.alignment(1,0,-1,0)+1)<1e-9,"opposite movement");
check(Logic.alignment(0,0,1,0)==0,"standing still has no direction");


  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
