package dev.glchd.breathgust.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double fill(double breath,int ticks,int seconds){return Math.min(1,breath+ticks/(seconds*20.0));}

}
