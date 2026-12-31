package dev.glchd.wallbounce.core;
public final class Logic {

public static double force(double base,int combo,double intensity){return Math.min(2.2,base*(1+.15*Math.max(0,combo-1))*Math.sqrt(Math.max(.25,intensity)));}
public static double damage(double base,int combo){return base*(1+.25*Math.max(0,combo-1));}

}
