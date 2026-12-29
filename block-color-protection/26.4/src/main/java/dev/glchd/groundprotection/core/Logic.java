package dev.glchd.groundprotection.core;
public final class Logic {

public static int count(int cycle){return cycle==1?7:6;}
public static int next(int current,int cycle){return Math.floorMod(current+1,count(cycle));}
public static int family(int rgb){
 if(rgb<0)return -1;
 int r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255;
 float[] h=java.awt.Color.RGBtoHSB(r,g,b,null);
 float hue=h[0]*360,sat=h[1],val=h[2];
 if(val<.28f)return 6;
 if(sat<.20f)return val>.78f?5:2;
 if(hue>=12&&hue<45&&val<.78f)return 1;
 if(hue<15||hue>=335)return 3;
 if(hue<72)return 5;
 if(hue<165)return 0;
 if(hue<285)return 4;
 return 3;
}
public static int group(String id,int cycle){
 String s=id.substring(id.indexOf(':')+1);
 if(s.contains("creeper")||s.contains("slime"))return 0;
 if(s.contains("skeleton")||s.contains("stray")||s.contains("bogged")||s.contains("pillager")||s.contains("shulker"))return 2;
 if(s.contains("zombie")||s.contains("husk")||s.contains("phantom")||s.equals("zombified_piglin")||s.equals("zoglin"))return 1;
 if(s.contains("blaze")||s.contains("ghast")||s.contains("piglin")||s.contains("hoglin")||s.contains("magma")||s.contains("wither")||s.contains("breeze"))return 3;
 if(s.contains("enderman")||s.contains("endermite")||s.contains("drowned")||s.contains("guardian")||s.contains("vex"))return 4;
 if(s.contains("spider")||s.contains("silverfish"))return 5;
 return cycle==1?6:1;
}

}
