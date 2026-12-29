package dev.glchd.inventorymagnet.core;
public final class Logic {
public static boolean overloaded(int used,int threshold){return used*100>=36*threshold;}
public static long pulseTicks(int seconds,double intensity){return Math.max(30,Math.round(seconds*20.0/Math.sqrt(intensity)));}
}
