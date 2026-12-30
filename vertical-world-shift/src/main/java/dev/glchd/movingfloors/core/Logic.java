package dev.glchd.movingfloors.core;
public final class Logic {

public static int interval(int seconds,double intensity){return Math.max(80,(int)Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static int direction(int x,int z,int wave){return Math.floorMod(x+z,2)==0?wave:-wave;}

}
