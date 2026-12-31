package dev.glchd.bouncycombat.selftest;
import dev.glchd.bouncycombat.core.*;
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

 check(Logic.interval(10,1)==200,"interval at normal intensity");
 check(Logic.interval(10,3)<Logic.interval(10,1),"higher intensity shortens intervals");
 check(Logic.interval(0,.25)>=20,"minimum interval");
 check(Logic.clamp(5,0,3)==3&&Logic.clamp(-1,0,3)==0,"clamp bounds");

 check(Logic.next(0,false,100,8)==1,"first hit");
 check(Logic.next(2,true,10,8)==3,"air combo");
 check(Logic.next(3,false,10,8)==1,"ground resets");
 check(Logic.next(8,true,10,8)==8&&Logic.bonus(3,1.5)==3,"limits and bonus");

System.out.println("bouncycombat: "+checks+" checks passed");
  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
