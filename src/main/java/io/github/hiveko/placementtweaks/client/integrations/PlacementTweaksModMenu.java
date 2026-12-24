package io.github.hiveko.placementtweaks.client.integrations;

import io.github.hiveko.placementtweaks.client.gui.ConfigGui;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.client.Minecraft;

public class PlacementTweaksModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return (parent) -> (new ConfigGui()).getConfigScreen(parent, Minecraft.getInstance().level != null);
    }
}
