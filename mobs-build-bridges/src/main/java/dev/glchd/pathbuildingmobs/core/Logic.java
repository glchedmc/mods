package dev.glchd.pathbuildingmobs.core;
public final class Logic {

public static int cooldown(double intensity){return (int)Math.max(20,Math.round(80/Math.max(.25,intensity)));}

}
