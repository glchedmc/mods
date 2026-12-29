package dev.glchd.mobdeathground.core;
public final class Logic {

public static final String[] NAMES={"Moss","Ice","Slime","Magma","Soul soil","Honey"};
public static final String[] DESC={
 "Heals you and slows hostile mobs",
 "Speeds up you and hostile mobs",
 "Makes you jump higher and slows hostile mobs",
 "Burns both you and hostile mobs",
 "Slows you and weakens hostile mobs",
 "Protects you and weakens hostile mobs"
};
public static int type(String id){
 if(id.contains("zombie")||id.contains("husk")||id.contains("drowned"))return 0;
 if(id.contains("skeleton")||id.contains("stray")||id.contains("bogged"))return 1;
 if(id.contains("spider")||id.contains("slime"))return 2;
 if(id.contains("blaze")||id.contains("magma")||id.contains("ghast")||id.contains("creeper"))return 3;
 if(id.contains("enderman")||id.contains("endermite")||id.contains("shulker")||id.contains("phantom"))return 4;
 return 5;
}

}
