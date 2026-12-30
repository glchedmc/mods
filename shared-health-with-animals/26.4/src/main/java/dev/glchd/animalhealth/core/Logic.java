package dev.glchd.animalhealth.core;
public final class Logic {

public static float shared(float damage,int percent,double intensity){return (float)Math.max(0,Math.min(40,damage*percent/100.0*intensity));}

}
