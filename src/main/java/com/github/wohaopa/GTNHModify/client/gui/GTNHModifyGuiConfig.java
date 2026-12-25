package com.github.wohaopa.GTNHModify.client.gui;

import cn.elytra.gtnh.cutcorners.config.RuntimeConfig;
import com.github.wohaopa.GTNHModify.GTNHModifyMod;
import com.gtnewhorizon.gtnhlib.config.ConfigException;
import com.gtnewhorizon.gtnhlib.config.ConfigurationManager;
import cpw.mods.fml.client.config.GuiConfig;
import cpw.mods.fml.client.config.IConfigElement;
import net.minecraft.client.gui.GuiScreen;

import java.util.List;

public class GTNHModifyGuiConfig extends GuiConfig {

    @SuppressWarnings("rawtypes")
    private static List<IConfigElement> buildConfigElements() {
        RuntimeConfig.init();
        try {
            return ConfigurationManager.getConfigElements(RuntimeConfig.class);
        } catch (ConfigException e) {
            throw new IllegalStateException("Failed to build CutCorners config GUI elements", e);
        }
    }

    private static String configPath() {
        RuntimeConfig.init();
        return GuiConfig.getAbridgedConfigPath(ConfigurationManager.getConfig(RuntimeConfig.class).toString());
    }

    public GTNHModifyGuiConfig(GuiScreen guiScreen) {
        super(
            guiScreen,
            buildConfigElements(),
            GTNHModifyMod.MOD_ID,
            false,
            false,
            configPath());
    }
}
