package dev.glchd.echoingattacks.core;
public final class Logic {

public static long delay(double seconds,double intensity){return Math.max(10,Math.round(seconds*20/Math.sqrt(Math.max(.25,intensity))));}
public static float damage(float original,int percent,int repeat){return Math.max(.5f,Math.min(20,original*percent/100f/(repeat>1?1.5f:1f)));}

}
