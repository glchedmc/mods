package dev.glchd.jumptraces.core;
public final class Logic {

public static int lifetime(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0*Math.sqrt(Math.max(.25,intensity))));}
public static double strength(double base,double intensity){return Math.min(1.8,.85*base*Math.pow(Math.max(.25,intensity),.25));}

}
