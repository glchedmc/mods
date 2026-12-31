package dev.glchd.animaltrain.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double angle(double ax,double az,double bx,double bz){
 double d=Math.max(-1,Math.min(1,(ax*bx+az*bz)/Math.max(1e-9,Math.sqrt((ax*ax+az*az)*(bx*bx+bz*bz)))));
 return Math.toDegrees(Math.acos(d));
}
public static double speed(int n){return Math.min(.4,.05*n);}
public static int breakCount(int n){return Math.max(1,(n+1)/2);}

}
