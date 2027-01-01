package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.client.screen.CodexScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class Keys {
    /** N is free in the game itself, and it is the same letter on every keyboard layout. */
    public static final KeyMapping OPEN = new KeyMapping("key.lexiscope.open", InputConstants.Type.KEYSYM, InputConstants.KEY_N, "key.categories.lexiscope");

    private Keys() {}

    /** Every tick. */
    public static void tick(Minecraft minecraft) {
        while (OPEN.consumeClick()) if (minecraft.screen == null && minecraft.player != null) minecraft.setScreen(new CodexScreen());
    }
}
