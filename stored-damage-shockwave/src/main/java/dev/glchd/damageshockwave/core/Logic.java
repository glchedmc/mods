package dev.glchd.damageshockwave.core;
public final class Logic {
public static float wave(float charge,double intensity){return (float)Math.min(40,charge*1.5*intensity);}
}
