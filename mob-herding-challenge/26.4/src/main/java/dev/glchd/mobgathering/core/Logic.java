package dev.glchd.mobgathering.core;
public final class Logic {

public static boolean workstation(String id){
 return switch(id){
 case "minecraft:crafting_table","minecraft:furnace","minecraft:blast_furnace","minecraft:smoker",
 "minecraft:anvil","minecraft:chipped_anvil","minecraft:damaged_anvil","minecraft:enchanting_table",
 "minecraft:brewing_stand","minecraft:smithing_table","minecraft:stonecutter","minecraft:loom",
 "minecraft:grindstone","minecraft:cartography_table","minecraft:fletching_table","minecraft:barrel" -> true;
 default -> false;
 };
}

}
