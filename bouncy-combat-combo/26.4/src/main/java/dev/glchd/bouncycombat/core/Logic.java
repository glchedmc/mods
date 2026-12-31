package dev.glchd.bouncycombat.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int next(int combo,boolean airborne,long since,int max){
 if(combo>0&&airborne&&since<=60)return Math.min(max,combo+1);return 1;
}
public static double bonus(int combo,double per){return Math.max(0,combo-1)*per;}

}
