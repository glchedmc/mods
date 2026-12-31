package dev.glchd.healingplants.core;
public final class Logic {

public static int[] grow(double accumulated,double healed,int perHeart,double intensity){
 double total=(accumulated+healed)*perHeart/2.0*Math.min(3,Math.max(.25,intensity));
 return new int[]{(int)Math.floor(total+1e-8)};
}
public static double remainder(double total,int perHeart,double intensity){
 double v=total*perHeart/2.0*Math.min(3,Math.max(.25,intensity));
 double frac=v-Math.floor(v+1e-8);
 return Math.max(0,frac)*2.0/(perHeart*Math.min(3,Math.max(.25,intensity)));
}
public static double boost(int percent,double intensity){return Math.min(2.5,percent/100.0*intensity);}

}
