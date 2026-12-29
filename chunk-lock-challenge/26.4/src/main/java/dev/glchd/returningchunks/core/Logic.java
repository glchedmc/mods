package dev.glchd.returningchunks.core;
public final class Logic {

public static long duration(int seconds,double intensity){return Math.max(200,Math.round(seconds*20.0/Math.sqrt(intensity)));}
public static int stage(long overdue,int seconds,double intensity){
 int step=Math.max(20,(int)Math.round(seconds*20.0/Math.sqrt(intensity)));
 return 1+(int)(Math.max(0,overdue-1)/step);
}

}
