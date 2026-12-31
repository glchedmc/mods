package dev.glchd.foodweather.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int foodCloud(String id){
 if(id.contains("cod")||id.contains("salmon")||id.contains("fish")||id.contains("pufferfish"))return 0;
 if(id.contains("apple")||id.contains("berries")||id.contains("melon")||id.contains("carrot")||id.contains("chorus"))return 1;
 if(id.contains("beef")||id.contains("pork")||id.contains("chicken")||id.contains("mutton")||id.contains("rabbit")||id.contains("flesh"))return 2;
 return 3;
}

}
