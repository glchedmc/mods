package dev.glchd.landingshockwaves.core;
public final class Logic {
public static double power(double fall){return Math.sqrt(Math.max(0,fall));}
public static double force(double fall,double strength,double intensity){
 return Math.min(2.5,(.22+.32*power(fall))*strength*Math.sqrt(intensity));}
}
