package dev.glchd.unwatchedmobs.core;
public final class Logic {

public static int charge(int seconds,double intensity){return (int)Math.max(10,Math.round(seconds*20.0/Math.max(.25,intensity)));}

}
