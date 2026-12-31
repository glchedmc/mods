package dev.glchd.mobstealmovement.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double loss(int stacks,int percent,double intensity){
 return Math.min(.7,Math.max(0,stacks)*percent/100.0*Math.sqrt(Math.max(.25,intensity)));
}

}
