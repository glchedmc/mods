package dev.glchd.fadinghotbar.core;
public final class Logic {
public static double remaining(double age,double limit){return Math.max(0,1-age/Math.max(1,limit));}
}
