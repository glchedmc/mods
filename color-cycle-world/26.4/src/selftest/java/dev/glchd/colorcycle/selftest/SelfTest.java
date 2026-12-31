package dev.glchd.colorcycle.selftest;
import dev.glchd.colorcycle.core.*;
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

for(int i=0;i<8;i++)check(Logic.opposite(Logic.opposite(i))==i&&Logic.opposite(i)!=i,"opposite colors pair");
check(Logic.family(0x55C85A)==0,"green blocks");
check(Logic.family(0x448DE0)==1,"blue blocks");
check(Logic.family(0x101010)==7,"dark blocks");
check(Logic.family(0xFFFFFF)==3,"white blocks");
check(Logic.cycle(30,1)==600,"normal color cycle");


  }finally{
   try(var w=Files.walk(dir)){w.sorted(java.util.Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){}});}
  }
 }
}
