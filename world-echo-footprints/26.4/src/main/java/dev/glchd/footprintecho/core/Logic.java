package dev.glchd.footprintecho.core;
public final class Logic {

public static int lifetime(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0*Math.sqrt(Math.max(.25,intensity))));}

}
