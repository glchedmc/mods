package dev.glchd.growingmobs.core;
public final class Logic {
public static double growth(int count,int percent,double intensity){return Math.min(3.0,count*percent/100.0*intensity);}
}
