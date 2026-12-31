package dev.glchd.traveldirection.core;
public final class Logic {

public static int direction(long n,int pattern){
 if(pattern==1){int[] a={0,2,1,3};return a[(int)Math.floorMod(n,4L)];}
 if(pattern==2){int[] a={0,2,2,0,1,3,3,1};int[] b={0,2,1,3,2,0,3,1};return b[(int)Math.floorMod(n,8L)];}
 return (int)Math.floorMod(n,4L);
}
public static double alignment(double dx,double dz,double wx,double wz){
 double d=Math.hypot(dx,dz);return d<1e-9?0:(dx*wx+dz*wz)/d;
}

}
