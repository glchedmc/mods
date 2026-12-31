package dev.glchd.depthpressure.core;
public final class Logic {

public static double rate(double depth){
 if(depth<=0)return -8.0;
 return 1.0+Math.min(120,depth)/20.0;
}
public static double slow(double pressure){return Math.max(0,Math.min(100,pressure))/100.0*.55;}

}
