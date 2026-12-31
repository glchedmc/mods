package dev.glchd.mobblockrace.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double share(int you,int mobs){return you+mobs==0?0:(double)you/(you+mobs);}

}
