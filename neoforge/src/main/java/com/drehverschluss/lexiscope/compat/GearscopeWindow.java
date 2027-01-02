package com.drehverschluss.lexiscope.compat;

import com.drehverschluss.gearscope.client.GearscopeClientConfig;
import com.drehverschluss.gearscope.client.GearscopeModButtons;
import com.drehverschluss.gearscope.client.GearscopeScreen;
import com.drehverschluss.gearscope.client.style.GearscopeStyles;
import com.drehverschluss.gearscope.network.OpenGearscopePayload;
import com.drehverschluss.lexiscope.Constants;
import com.drehverschluss.lexiscope.client.Keys;
import com.drehverschluss.lexiscope.client.Partner;
import com.drehverschluss.lexiscope.client.screen.CodexScreen;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/** Gearscope, tested with 0.7.0: its style and its GUI scale count for both, and Lexiscope has a button in its window. Only on the client. */
final class GearscopeWindow implements Partner.Window {
    private static final String GEARSCOPE = "gearscope";

    /** What the last answer was made of. */
    private ResourceLocation before, style;

    GearscopeWindow() throws NoSuchMethodException {
        // Touches everything that is needed later, so that another version is noticed now. Its config is not loaded yet, so nothing is asked.
        GearscopeScreen.class.getMethod("openChildScreen", Screen.class);
        GearscopeStyles.class.getMethod("active").getReturnType().getMethod("id");
        GearscopeClientConfig.AUTO_SCALE.getDefault();
        new OpenGearscopePayload();
        GearscopeModButtons.register(new Button());
    }

    /** The built-in ones have the same names in both mods. For a style of a resource pack there can be a file with the same id for Lexiscope. */
    @Override
    public ResourceLocation style() {
        ResourceLocation now = GearscopeStyles.active().id();
        if (now != before) {
            before = now;
            style = now.getNamespace().equals(GEARSCOPE) ? ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, now.getPath()) : now;
        }
        return style;
    }

    @Override
    public boolean autoScale() {
        return GearscopeClientConfig.AUTO_SCALE.get();
    }

    @Override
    public boolean openAgain(Screen gone) {
        if (!(gone instanceof GearscopeScreen)) return false;
        PacketDistributor.sendToServer(new OpenGearscopePayload());
        return true;
    }

    private static final class Button implements GearscopeModButtons.ModButton {
        /** The one of the bookmark: with its background the icon of the mod is only a dark square in so few pixels. */
        private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/bookmark.png");

        @Override
        public boolean visible() {
            return true;
        }

        @Override
        public void renderIcon(GuiGraphics graphics, int x, int y, int size) {
            Minecraft.getInstance().getTextureManager().getTexture(ICON).setFilter(false, false);
            RenderSystem.enableBlend();
            graphics.blit(ICON, x, y, size, size, 0, 0, 1, 1, 1, 1);
            RenderSystem.disableBlend();
        }

        @Override
        public Component tooltip() {
            return Keys.OPEN.isUnbound() ? Component.translatable("lexiscope.button.open") : Component.translatable("lexiscope.button.open.key", Keys.OPEN.getTranslatedKeyMessage());
        }

        @Override
        public List<Component> tooltipLines() {
            return List.of(tooltip());
        }

        /** The menu stays open below, so that Esc leads back to the same window. */
        @Override
        public void onClick(GearscopeScreen screen) {
            screen.openChildScreen(new CodexScreen(screen));
        }
    }
}
