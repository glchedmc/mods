package dev.glchd.weathermobs.core;
public final class Logic {

public static int dimensionPhase(long ticks){int phase=(int)((Math.max(0,ticks)/1200)%3);return phase==0?0:phase==1?4:2;}

}
