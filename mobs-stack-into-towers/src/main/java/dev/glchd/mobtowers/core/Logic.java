package dev.glchd.mobtowers.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double fallDamage(double base,int level){return base*(1+.25*Math.max(0,level-1));}

}
