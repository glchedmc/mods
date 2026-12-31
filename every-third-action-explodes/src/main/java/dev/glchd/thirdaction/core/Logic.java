package dev.glchd.thirdaction.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static boolean third(int n){return n>0&&n%3==0;}
public static int until(int n){return 3-Math.floorMod(n,3);}

}
