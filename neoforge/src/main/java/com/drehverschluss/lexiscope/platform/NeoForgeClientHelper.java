package com.drehverschluss.lexiscope.platform;

import com.drehverschluss.lexiscope.LexiscopeClientConfig;
import com.drehverschluss.lexiscope.platform.services.IClientHelper;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.ClientHooks;

public class NeoForgeClientHelper implements IClientHelper {
    @Override
    public boolean autoScale() {
        return LexiscopeClientConfig.AUTO_SCALE.get();
    }

    @Override
    public void setAutoScale(boolean on) {
        LexiscopeClientConfig.AUTO_SCALE.set(on);
    }

    @Override
    public boolean inventoryButton() {
        return LexiscopeClientConfig.SHOW_BUTTON.get();
    }

    @Override
    public void setInventoryButton(boolean on) {
        LexiscopeClientConfig.SHOW_BUTTON.set(on);
    }

    @Override
    public int buttonX(boolean creative) {
        return (creative ? LexiscopeClientConfig.CREATIVE_X : LexiscopeClientConfig.BUTTON_X).get();
    }

    @Override
    public int buttonY(boolean creative) {
        return (creative ? LexiscopeClientConfig.CREATIVE_Y : LexiscopeClientConfig.BUTTON_Y).get();
    }

    @Override
    public void setButton(boolean creative, int x, int y) {
        (creative ? LexiscopeClientConfig.CREATIVE_X : LexiscopeClientConfig.BUTTON_X).set(x);
        (creative ? LexiscopeClientConfig.CREATIVE_Y : LexiscopeClientConfig.BUTTON_Y).set(y);
    }

    @Override
    public void saveConfig() {
        LexiscopeClientConfig.SPEC.save();
    }

    @Override
    public void resizeLayers(Minecraft minecraft, int width, int height) {
        ClientHooks.resizeGuiLayers(minecraft, width, height);
    }
}
