package dev.glchd.debtcalc.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public final class ModMenuCompat implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> {
			Minecraft mc = Minecraft.getInstance();
			// In a world, only admins get the calculator; from the title screen the settings are harmless.
			if (mc.player != null && !DebtCalcClient.isAdmin(mc)) {
				DebtCalcClient.msg(mc, "Debt Calculator is for server admins only.");
				return parent;
			}
			return new DebtScreen(parent);
		};
	}
}
