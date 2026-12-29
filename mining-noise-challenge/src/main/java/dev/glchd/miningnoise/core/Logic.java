package dev.glchd.miningnoise.core;
public final class Logic {
public static double noise(double amount,double intensity,boolean sneak,int percent){
 return amount*intensity*(sneak?percent/100.0:1.0);}
public static double range(double noise,double max){return max*Math.min(1,.35+.65*noise/100.0);}
}
