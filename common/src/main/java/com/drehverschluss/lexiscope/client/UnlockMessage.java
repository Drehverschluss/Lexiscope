package com.drehverschluss.lexiscope.client;

import com.drehverschluss.lexiscope.network.Unlocked;
import com.drehverschluss.lexiscope.platform.ClientServices;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** A short line above the hotbar when a kill or a scanner has shown something new. Every player can switch it off. */
public final class UnlockMessage {
    private UnlockMessage() {}

    public static void show(Unlocked unlocked) {
        if (!ClientServices.CLIENT.unlockMessages()) return;
        ClientCodex.lines().stream().filter(line -> line.key() == unlocked.entry()).findFirst().ifPresent(line -> Minecraft.getInstance().gui.setOverlayMessage(
                Component.translatable(unlocked.more() == 0 ? "lexiscope.unlocked" : unlocked.more() == 1 ? "lexiscope.unlocked.two" : "lexiscope.unlocked.more", ScreenTexts.name(line), unlocked.more()).withStyle(ChatFormatting.GOLD), false));
    }
}
