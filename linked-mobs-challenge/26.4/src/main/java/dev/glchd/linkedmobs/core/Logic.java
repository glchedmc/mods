package dev.glchd.linkedmobs.core;
public final class Logic {
public static float share(float amount,int percent,int intensity){return amount*percent/100f*(float)Math.min(2.0,Math.max(.5,intensity/100.0));}
}
