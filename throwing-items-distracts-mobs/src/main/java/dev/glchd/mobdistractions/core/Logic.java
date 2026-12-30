package dev.glchd.mobdistractions.core;
public final class Logic {

public static long duration(int seconds,double intensity){return Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}

}
