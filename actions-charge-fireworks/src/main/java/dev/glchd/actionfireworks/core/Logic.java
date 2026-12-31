package dev.glchd.actionfireworks.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int charge(int value,boolean repeated,boolean penalty,int max){
 int next=value+(repeated?(penalty?-1:0):1);return Math.max(0,Math.min(max,next));
}

}
