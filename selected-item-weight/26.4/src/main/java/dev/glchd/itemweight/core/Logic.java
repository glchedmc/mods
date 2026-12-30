package dev.glchd.itemweight.core;
public final class Logic {

public static int weight(String full){
 if(full==null||full.isEmpty())return -1;
 String s=full.substring(full.indexOf(':')+1);
 if(s.contains("anvil")||s.contains("netherite_block")||s.equals("obsidian")||s.equals("crying_obsidian")||s.equals("enchanting_table"))return 3;
 if(s.endsWith("_block")||s.contains("netherite")||s.equals("mace")||s.equals("diamond_chestplate"))return 2;
 if(s.contains("iron")||s.contains("gold")||s.contains("diamond")||s.contains("copper")||s.contains("deepslate")
   ||s.equals("stone")||s.equals("cobblestone")||s.endsWith("_ore")||s.contains("bucket")||s.equals("shield"))return 1;
 if(s.equals("feather")||s.equals("string")||s.equals("paper")||s.equals("arrow")||s.equals("stick")
   ||s.contains("wool")||s.contains("leaves")||s.equals("phantom_membrane")||s.equals("wind_charge")
   ||s.equals("elytra")||s.contains("torch")||s.equals("snowball")||s.equals("carrot")||s.equals("wheat"))return -1;
 return 0;
}
public static double penalty(int percent,int weight,double intensity){
 return Math.min(.85,percent/100.0*(.5+.25*weight)*Math.sqrt(Math.max(.25,intensity)));
}

}
