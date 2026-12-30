package dev.glchd.jumpplatforms.core;
public final class Logic {

public static int duration(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double hunger(double base,double intensity){return Math.max(0,base*Math.min(3,intensity));}

}
