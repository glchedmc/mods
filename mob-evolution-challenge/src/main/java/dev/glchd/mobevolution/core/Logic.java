package dev.glchd.mobevolution.core;
public final class Logic {

public static int stage(int kills,int per,int max){return Math.max(0,Math.min(max,kills/Math.max(1,per)));}
public static long cooldown(int seconds,double intensity){return Math.max(30,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}

}
