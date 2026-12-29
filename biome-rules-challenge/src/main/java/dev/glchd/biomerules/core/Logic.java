package dev.glchd.biomerules.core;
public final class Logic {

public static final String[] RULES={
 "Breaking non-wood blocks can entangle you",
 "Dry heat drains your hunger",
 "Standing still for 3 seconds freezes you",
 "Below Y=80, you mine more slowly",
 "Staying out of water drains your hunger",
 "Sprinting slows you in thick vegetation",
 "Standing still empowers nearby hostile mobs",
 "Nearby hostile mobs periodically jump closer",
 "No extra danger in this biome"
};
public static final String[] BENEFITS={
 "Cutting wood or leaves gives haste",
 "Water gives you speed",
 "Sprinting gives you higher jumps",
 "At Y=80 or above, you fall slowly",
 "Swimming makes you faster",
 "A full stomach slowly heals you",
 "Sneaking gives you resistance",
 "You jump higher",
 "Travel is safe"
};
public static int amp(double intensity){return Math.max(0,Math.min(2,(int)intensity-1));}
public static int rule(String b,boolean nether,boolean end){
 if(nether)return 6;if(end)return 7;
 if(b.contains("ocean")||b.contains("river")||b.contains("beach"))return 4;
 if(b.contains("desert")||b.contains("badlands")||b.contains("savanna"))return 1;
 if(b.contains("snow")||b.contains("frozen")||b.contains("ice")||b.contains("cold"))return 2;
 if(b.contains("peak")||b.contains("slope")||b.contains("mountain")||b.contains("windswept")||b.contains("grove")||b.contains("meadow"))return 3;
 if(b.contains("swamp")||b.contains("jungle")||b.contains("mangrove"))return 5;
 if(b.contains("forest")||b.contains("taiga")||b.contains("woodland")||b.contains("birch"))return 0;
 return 8;
}

}
