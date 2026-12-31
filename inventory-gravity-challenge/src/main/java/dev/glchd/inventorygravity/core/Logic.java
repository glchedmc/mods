package dev.glchd.inventorygravity.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(40,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static boolean locked(int slot,int favorites,int selected){return slot>=0&&slot<9&&(slot<favorites||slot==selected);}

}
