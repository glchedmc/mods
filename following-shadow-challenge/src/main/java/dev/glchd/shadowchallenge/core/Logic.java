package dev.glchd.shadowchallenge.core;
public final class Logic {
public static long delayTicks(int seconds,double intensity){return Math.max(30,Math.round(seconds*20.0/Math.sqrt(intensity)));}
}
