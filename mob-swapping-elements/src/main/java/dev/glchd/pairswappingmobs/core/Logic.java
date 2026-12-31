package dev.glchd.pairswappingmobs.core;
public final class Logic {

public static int interval(int seconds,int warning,double intensity){
 return Math.max(warning*20+20,(int)Math.round(seconds*20.0/Math.max(.25,intensity)));
}

}
