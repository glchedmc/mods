package dev.glchd.mobleaders.core;
public final class Logic {

public static int interval(int seconds,double intensity){return (int)Math.max(20,Math.round(seconds*20.0/Math.sqrt(Math.max(.25,intensity))));}
public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

public static int leaderSlow(int followers){return followers<=0?0:followers<3?1:followers<6?2:3;}

}
