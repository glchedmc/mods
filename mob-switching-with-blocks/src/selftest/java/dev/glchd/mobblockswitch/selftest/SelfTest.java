package dev.glchd.mobblockswitch.selftest;
import dev.glchd.mobblockswitch.core.*;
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

check(Logic.charge(2,1,3)==3&&Logic.charge(3,1,3)==3,"charges are capped");
check(Logic.countdown(3,1)==60,"normal countdown");
check(Logic.countdown(1,3)>=10&&Logic.countdown(3,2)<60,"intensity shortens countdown safely");


  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
