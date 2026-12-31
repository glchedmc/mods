package dev.glchd.walkingshapes.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

// Fixed cyclic order; every pattern appears before the sequence repeats.
public static int nextPattern(int previous,int count){return (previous+5)%count;}

}
