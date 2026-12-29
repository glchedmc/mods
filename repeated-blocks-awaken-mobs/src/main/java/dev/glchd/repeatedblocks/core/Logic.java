package dev.glchd.repeatedblocks.core;
public final class Logic {
public static int limit(int base,double intensity){return Math.max(2,(int)Math.round(base/Math.sqrt(intensity)));}
}
