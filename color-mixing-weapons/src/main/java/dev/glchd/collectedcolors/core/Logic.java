package dev.glchd.collectedcolors.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int classify(String id,int rgb){
 if(id.contains("red_")||id.contains("nether")||id.contains("lava")||id.contains("magma")||id.contains("terracotta"))return 1;
 if(id.contains("grass")||id.contains("leaves")||id.contains("moss")||id.contains("flower")||id.contains("plant"))return 2;
 int r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255;
 if(r>g+25&&r>b+15)return 1;
 if(g>r+15&&g>=b-10)return 2;
 if(b>r+15&&b>g+5)return 4;
 if(r>g&&g>b&&r-b>25)return 1;
 int sum=r+g+b;
 // Neutral blocks cycle by material so every common block contributes a predictable color.
 return switch(Math.floorMod(id.hashCode(),3)){case 0->1;case 1->2;default->4;};
}
public static double power(int count){return .7+.3*Math.min(4,count);}

}
