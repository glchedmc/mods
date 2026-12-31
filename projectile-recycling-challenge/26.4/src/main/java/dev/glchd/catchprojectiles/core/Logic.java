package dev.glchd.catchprojectiles.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int addCaught(int caught,int max){return Math.min(max,caught+1);}

}
