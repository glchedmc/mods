package dev.glchd.healthground.core;
public final class Logic {

public static int stage(double health,double full,double low){
 low=Math.min(low,full-.01);
 if(health>=full)return 0;
 if(health<=low)return 2;
 return 1;
}
public static double movement(int stage,double intensity){
 if(stage==0)return .25;
 if(stage==1)return -Math.min(.35,.12*intensity);
 return -Math.min(.65,.3*intensity);
}

}
