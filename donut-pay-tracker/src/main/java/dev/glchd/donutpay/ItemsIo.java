package dev.glchd.donutpay;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** JSON encode/decode for the auction showcase item. */
public final class ItemsIo {
	private ItemsIo() {
	}

	public static String encode(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "";
		}
		HolderLookup.Provider regs = registries();
		if (regs == null) {
			return "{\"id\":\"" + BuiltInRegistries.ITEM.getKey(stack.getItem()) + "\",\"count\":" + stack.getCount() + "}";
		}
		try {
			return ItemStack.OPTIONAL_CODEC
				.encodeStart(RegistryOps.create(JsonOps.INSTANCE, regs), stack)
				.result()
				.map(JsonElement::toString)
				.orElse("");
		} catch (Exception e) {
			DonutPayMod.LOGGER.warn("Could not encode auction item: {}", e.toString());
			return "";
		}
	}

	public static ItemStack decode(String json) {
		if (json == null || json.isBlank() || json.equals("null") || json.equals("{}")) {
			return ItemStack.EMPTY;
		}
		try {
			JsonElement el = JsonParser.parseString(json);
			HolderLookup.Provider regs = registries();
			if (regs != null) {
				var decoded = ItemStack.OPTIONAL_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, regs), el).result();
				if (decoded.isPresent()) {
					return decoded.get();
				}
			}
			if (el.isJsonObject() && el.getAsJsonObject().has("id")) {
				Identifier id = Identifier.parse(el.getAsJsonObject().get("id").getAsString());
				Item item = BuiltInRegistries.ITEM.getValue(id);
				int count = el.getAsJsonObject().has("count") ? el.getAsJsonObject().get("count").getAsInt() : 1;
				return new ItemStack(item, Math.max(1, count));
			}
		} catch (Exception e) {
			DonutPayMod.LOGGER.warn("Could not decode auction item: {}", e.toString());
		}
		return ItemStack.EMPTY;
	}

	private static HolderLookup.@Nullable Provider registries() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			return mc.level.registryAccess();
		}
		if (mc.getConnection() != null) {
			return mc.getConnection().registryAccess();
		}
		return null;
	}
}
