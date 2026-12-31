package dev.glchd.mobseeds.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double progress(long now,long start,long end){return clamp((now-start)/(double)Math.max(1,end-start),0,1);}

}
