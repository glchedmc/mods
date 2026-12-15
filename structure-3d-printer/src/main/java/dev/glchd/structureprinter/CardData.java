package dev.glchd.structureprinter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipProvider;

/**
 * What is written on a Schematic SD Card. The block data itself lives in the world folder
 * (structure_printer/<id>.<ext>), so the card stays tiny; {@code file} lets a card find its schematic again by name.
 */
public record CardData(String id, String name, String file, int sx, int sy, int sz, int blocks) implements TooltipProvider {
	public static final Codec<CardData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(CardData::id),
			Codec.STRING.fieldOf("name").forGetter(CardData::name),
			Codec.STRING.optionalFieldOf("file", "").forGetter(CardData::file),
			Codec.INT.fieldOf("sx").forGetter(CardData::sx),
			Codec.INT.fieldOf("sy").forGetter(CardData::sy),
			Codec.INT.fieldOf("sz").forGetter(CardData::sz),
			Codec.INT.fieldOf("blocks").forGetter(CardData::blocks)
	).apply(i, CardData::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, CardData> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), CardData::id,
			ByteBufCodecs.stringUtf8(256), CardData::name,
			ByteBufCodecs.stringUtf8(512), CardData::file,
			ByteBufCodecs.VAR_INT, CardData::sx,
			ByteBufCodecs.VAR_INT, CardData::sy,
			ByteBufCodecs.VAR_INT, CardData::sz,
			ByteBufCodecs.VAR_INT, CardData::blocks,
			CardData::new);

	@Override
	public void addToTooltip(Item.TooltipContext context, Consumer<Component> consumer, TooltipFlag flag, DataComponentGetter components) {
		consumer.accept(Component.literal("Schematic: ").withStyle(ChatFormatting.GRAY).append(Component.literal(name).withStyle(ChatFormatting.AQUA)));
		consumer.accept(Component.literal(sx + " × " + sy + " × " + sz + "  ·  " + String.format(Locale.ROOT, "%,d", blocks) + " blocks").withStyle(ChatFormatting.GRAY));
		if (flag.isAdvanced() && !file.isEmpty()) {
			consumer.accept(Component.literal(file).withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
