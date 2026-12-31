package dev.glchd.timebank.core;
public final class Logic {

public static double change(double current,double delta,double capacity){return Math.max(0,Math.min(capacity,current+delta));}
public static double penalty(double intensity){return -Math.min(.7,.35+.1*intensity);}

}
