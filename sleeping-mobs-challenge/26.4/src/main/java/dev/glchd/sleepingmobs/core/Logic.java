package dev.glchd.sleepingmobs.core;
public final class Logic {
public static double noiseRadius(double radius,double intensity,boolean sneak,int reduction){
 return radius*Math.min(1.6,Math.sqrt(intensity))*(sneak?1-reduction/100.0:1);}
}
