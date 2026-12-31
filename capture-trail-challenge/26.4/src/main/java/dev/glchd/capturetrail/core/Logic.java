package dev.glchd.capturetrail.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static double area(double[] x,double[] z){
 double a=0;for(int i=0,j=x.length-1;i<x.length;j=i++)a+=(x[j]*z[i]-x[i]*z[j]);return a/2;
}
public static boolean inside(double[] x,double[] z,double px,double pz){
 boolean in=false;
 for(int i=0,j=x.length-1;i<x.length;j=i++){
  if(((z[i]>pz)!=(z[j]>pz))&&(px<(x[j]-x[i])*(pz-z[i])/(z[j]-z[i])+x[i]))in=!in;
 }
 return in;
}

}
