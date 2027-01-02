package com.drehverschluss.lexiscope.platform;

import com.drehverschluss.lexiscope.LexiscopeClientConfig;
import com.drehverschluss.lexiscope.client.LexiscopeSettings;
import com.drehverschluss.lexiscope.platform.services.IClientHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.ClientHooks;

public class NeoForgeClientHelper implements IClientHelper {
    @Override
    public boolean autoScale() {
        return LexiscopeClientConfig.AUTO_SCALE.get();
    }

    @Override
    public String style() {
        return LexiscopeClientConfig.STYLE.get();
    }

    @Override
    public void setStyle(String id) {
        LexiscopeClientConfig.STYLE.set(id);
        LexiscopeClientConfig.SPEC.save();
    }

    @Override
    public boolean styleButton() {
        return LexiscopeClientConfig.SHOW_STYLE_BUTTON.get();
    }

    @Override
    public boolean unlockMessages() {
        return LexiscopeClientConfig.UNLOCK_MESSAGES.get();
    }

    @Override
    public boolean bookmark() {
        return LexiscopeClientConfig.SHOW_BOOKMARK.get();
    }

    @Override
    public int bookmarkHeight() {
        return LexiscopeClientConfig.BOOKMARK_HEIGHT.get();
    }

    @Override
    public Screen settings(Screen parent) {
        return new LexiscopeSettings(parent);
    }

    @Override
    public void resizeLayers(Minecraft minecraft, int width, int height) {
        ClientHooks.resizeGuiLayers(minecraft, width, height);
    }
}
