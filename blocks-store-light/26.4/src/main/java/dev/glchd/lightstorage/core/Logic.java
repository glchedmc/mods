package dev.glchd.lightstorage.core;
public final class Logic {

public static int kind(int light,int bright,int dark){
 if(light>=bright)return 1;
 if(light<=dark)return -1;
 return 0;
}

}
