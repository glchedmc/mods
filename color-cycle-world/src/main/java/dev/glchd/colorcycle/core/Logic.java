package dev.glchd.colorcycle.core;
public final class Logic {

public static long cycle(int seconds,double intensity){return Math.max(40,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static int opposite(int color){return Math.floorMod(color+4,8);}
public static int family(int rgb){
 if(rgb<0)return -1;
 int r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255;
 int max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b));
 double delta=max-min,val=max/255.0,sat=max==0?0:delta/max;
 if(val<.28)return 7;
 if(sat<.20)return val>.78?3:2;
 double h;
 if(max==r)h=60*((g-b)/delta);
 else if(max==g)h=60*((b-r)/delta+2);
 else h=60*((r-g)/delta+4);
 if(h<0)h+=360;
 if(h>=12&&h<45&&val<.78)return 6;
 if(h<15||h>=335)return 4;
 if(h<72)return 5;
 if(h<165)return 0;
 if(h<285)return 1;
 return 4;
}

}
