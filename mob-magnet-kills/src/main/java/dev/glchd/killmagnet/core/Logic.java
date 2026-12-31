package dev.glchd.killmagnet.core;
public final class Logic {

public static double radius(double base,int chain){return Math.min(32,base*(1+.1*Math.max(0,chain-1)));}
public static float chainDamage(float base,int chain){return Math.min(12,base*Math.max(0,chain-1));}

}
