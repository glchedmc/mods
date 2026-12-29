package dev.glchd.gravitytides.core;
public final class Logic {
public static double gravity(int phase,int low,int high,double intensity){
 double k=Math.min(1.5,Math.sqrt(intensity));
 if(phase==1)return -Math.min(.85,low/100.0*k);
 if(phase==3)return Math.min(2.0,high/100.0*k);
 return 0;}
}
