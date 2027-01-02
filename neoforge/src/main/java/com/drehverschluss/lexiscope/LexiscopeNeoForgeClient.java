package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.DimensionIcons;
import com.drehverschluss.lexiscope.client.GuiScaleOverride;
import com.drehverschluss.lexiscope.client.InventoryButton;
import com.drehverschluss.lexiscope.client.ItemNames;
import com.drehverschluss.lexiscope.client.Keys;
import com.drehverschluss.lexiscope.client.UnlockMessage;
import com.drehverschluss.lexiscope.client.screen.CodexScreen;
import com.drehverschluss.lexiscope.client.screen.OptionsScreen;
import com.drehverschluss.lexiscope.client.screen.StyleScreen;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.compat.Connections;
import com.drehverschluss.lexiscope.network.MobRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge client entry point. This class is never loaded on a dedicated server. */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public class LexiscopeNeoForgeClient {
    public LexiscopeNeoForgeClient(IEventBus modEventBus, ModContainer modContainer) {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            ClientPacketListener server = event.getPlayer().connection;
            ClientCodex.joined(server.hasChannel(MobRequest.TYPE) ? server::send : null);
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            ClientCodex.left();
            ItemNames.forget(); // the items know the registries of the server
            GuiScaleOverride.restore(Minecraft.getInstance());
        });
        modContainer.registerConfig(ModConfig.Type.CLIENT, LexiscopeClientConfig.SPEC);
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> Styles.canChoose() ? new StyleScreen(parent) : new OptionsScreen(parent));
        modEventBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            Keys.OPEN.setKeyConflictContext(KeyConflictContext.IN_GAME);
            event.register(Keys.OPEN);
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            Minecraft minecraft = Minecraft.getInstance();
            GuiScaleOverride.check(minecraft, minecraft.screen instanceof CodexScreen);
            Keys.tick(minecraft);
        });
        inventoryButton();
        ClientCodex.onUnlocked(UnlockMessage::show);
        Connections.connectClient();
        modEventBus.addListener(RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            Styles.load(resources);
            DimensionIcons.load(resources);
            CodexScreen.resourcesChanged();
        }));
    }

    private static void inventoryButton() {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, event -> {
            InventoryButton button = InventoryButton.of(event.getScreen());
            if (button != null) event.addListener(button);
        });
        // The window moves when the recipe book opens, without a new Init
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Pre.class, event -> {
            if (event.getScreen() instanceof AbstractContainerScreen<?> screen) screen.children().forEach(child -> {
                if (child instanceof InventoryButton button) button.update(screen.getGuiLeft(), screen.getGuiTop());
            });
        });
    }
}
