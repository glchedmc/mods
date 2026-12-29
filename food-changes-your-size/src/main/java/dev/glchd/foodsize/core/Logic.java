package dev.glchd.foodsize.core;
public final class Logic {

public static final String[] NAMES={"Giant: strong but slow","Tiny: fast but weaker","Sturdy: slightly larger and protected","Bouncy: smaller with higher jumps"};
public static int category(String id){
 String b=id.substring(id.indexOf(':')+1);
 if(b.contains("beef")||b.contains("pork")||b.contains("chicken")||b.contains("mutton")||b.contains("rabbit")&&!b.contains("stew")
   ||b.contains("flesh")||b.contains("cod")||b.contains("salmon")||b.contains("fish"))return 0;
 if(b.contains("apple")||b.contains("berr")||b.contains("melon")||b.contains("carrot")||b.contains("cookie")
   ||b.contains("sweet")||b.contains("chorus"))return 1;
 if(b.contains("bread")||b.contains("potato")||b.contains("stew")||b.contains("soup")||b.contains("pumpkin")||b.contains("beet"))return 2;
 return 3;
}

}
