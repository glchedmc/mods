package dev.glchd.damagetransfer.core;
public final class Logic {

public static double stored(double damage,int percent,double capacity){return Math.max(0,Math.min(Math.max(0,capacity),damage*percent/100.0));}
public static int duration(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}

}
