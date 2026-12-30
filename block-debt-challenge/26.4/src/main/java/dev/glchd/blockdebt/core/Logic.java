package dev.glchd.blockdebt.core;
public final class Logic {

public static int limit(int base,double intensity){return Math.max(1,(int)Math.ceil(base/Math.sqrt(Math.max(.25,intensity))));}

}
