package dev.glchd.movinglight.core;
public final class Logic {

public static double step(double speed,double intensity){return Math.min(6,speed*Math.sqrt(Math.max(.25,intensity)))/20.0;}

}
