package dev.glchd.mobblockswitch.core;
public final class Logic {

public static int charge(int current,int amount,int max){return Math.min(max,Math.max(0,current+amount));}
public static int countdown(int seconds,double intensity){return (int)Math.max(10,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}

}
