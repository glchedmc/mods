package dev.glchd.worldtilt.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int phase(long t,long calm,long warn,long tilt){long x=t%(calm+warn+tilt);return x<calm?0:x<calm+warn?1:2;}

}
