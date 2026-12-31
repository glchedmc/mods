package dev.glchd.craftingwaves.core;
public final class Logic {

public static double material(String id){
 String s=id.substring(id.indexOf(':')+1);
 if(s.contains("netherite")||s.contains("diamond")||s.contains("emerald")||s.contains("blaze"))return 4;
 if(s.contains("iron")||s.contains("gold")||s.contains("redstone")||s.contains("copper")||s.contains("quartz"))return 2;
 if(s.contains("flint")||s.contains("string")||s.contains("leather")||s.contains("bone"))return 1.5;
 return 1;
}
public static int kind(String id){
 String s=id.substring(id.indexOf(':')+1);
 if(s.endsWith("_pickaxe")||s.endsWith("_axe")||s.endsWith("_shovel")||s.endsWith("_hoe")||s.equals("shears"))return 1;
 if(s.endsWith("_helmet")||s.endsWith("_chestplate")||s.endsWith("_leggings")||s.endsWith("_boots")||s.equals("shield"))return 2;
 if(s.endsWith("_sword")||s.endsWith("_spear")||s.equals("bow")||s.equals("crossbow")||s.equals("arrow")||s.equals("mace"))return 3;
 if(s.equals("boat")||s.endsWith("_boat")||s.contains("rail")||s.equals("minecart")||s.endsWith("_bed"))return 4;
 if(s.equals("bread")||s.equals("golden_apple")||s.equals("golden_carrot")||s.equals("cake")||s.equals("cookie")||s.equals("pumpkin_pie")||s.equals("mushroom_stew"))return 5;
 return 0;
}
public static double energy(double ingredients,int crafted,double intensity){
 return Math.min(100,ingredients*(1+Math.log(Math.max(1,crafted))/Math.log(4)*.5))*Math.min(3,Math.max(.25,intensity));
}
public static double noise(double energy,int kind){return energy*(kind==0?1:.4);}

}
