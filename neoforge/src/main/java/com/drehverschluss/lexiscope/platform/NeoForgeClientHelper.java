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
        LexiscopeClientConfig.SPEC.save();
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
    public void setStyleButton(boolean on) {
        LexiscopeClientConfig.SHOW_STYLE_BUTTON.set(on);
        LexiscopeClientConfig.SPEC.save();
    }

    @Override
    public boolean unlockMessages() {
        return LexiscopeClientConfig.UNLOCK_MESSAGES.get();
    }

    @Override
    public void setUnlockMessages(boolean on) {
        LexiscopeClientConfig.UNLOCK_MESSAGES.set(on);
        LexiscopeClientConfig.SPEC.save();
    }

    @Override
    public boolean inventoryButton() {
        return LexiscopeClientConfig.SHOW_BUTTON.get();
    }

    @Override
    public void setInventoryButton(boolean on) {
        LexiscopeClientConfig.SHOW_BUTTON.set(on);
        LexiscopeClientConfig.SPEC.save();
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
        LexiscopeClientConfig.SPEC.save();
    }

    @Override
    public void resizeLayers(Minecraft minecraft, int width, int height) {
        ClientHooks.resizeGuiLayers(minecraft, width, height);
    }
}
