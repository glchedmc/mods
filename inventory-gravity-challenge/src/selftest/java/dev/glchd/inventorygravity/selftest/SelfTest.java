package dev.glchd.inventorygravity.selftest;
import dev.glchd.inventorygravity.core.*;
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

check(Logic.locked(0,2,-1)&&Logic.locked(1,2,-1),"favorite slots are locked");
check(!Logic.locked(2,2,-1)&&Logic.locked(5,2,5),"selected slot can be locked");
check(!Logic.locked(9,9,5),"storage slots are separate");
check(Logic.interval(15,1)==300&&Logic.interval(15,3)<300,"intensity changes shift timing");


  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
