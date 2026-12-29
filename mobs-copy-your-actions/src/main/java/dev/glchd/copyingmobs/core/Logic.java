package dev.glchd.copyingmobs.core;
public final class Logic {
public static int amp(double intensity){return Math.max(0,Math.min(3,(int)Math.floor(intensity)-1));}
}
