package dev.glchd.alternatingarmor.core;
public final class Logic {

public static long cycle(int seconds,double intensity){return Math.max(10,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static int slot(long n,int order){int i=(int)Math.floorMod(n,4L);return order==0?i:3-i;}

}
