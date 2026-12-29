package dev.glchd.mobstealingxp.core;
public final class Logic {

public static int level(int xp,int per,int max){return Math.min(max,Math.max(0,xp)/Math.max(1,per));}
public static int needed(int level){
 if(level>=30)return 112+(level-30)*9;
 if(level>=15)return 37+(level-15)*5;
 return 7+level*2;
}
public static int total(int level,float progress){
 int sum=0;for(int i=0;i<level;i++)sum+=needed(i);
 return sum+Math.round(Math.max(0,Math.min(1,progress))*needed(level));
}

}
