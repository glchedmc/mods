package dev.glchd.torchlifespan.core;
public final class Logic {
public static long lifetime(int seconds,double intensity){return Math.max(100,Math.round(seconds*20.0/Math.sqrt(intensity)));}
public static double speed(int percent,double intensity){return Math.min(2,percent/100.0*intensity);}
}
