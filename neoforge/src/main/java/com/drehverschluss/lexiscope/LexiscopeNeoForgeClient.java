package com.drehverschluss.lexiscope;

import com.drehverschluss.lexiscope.client.ClientCodex;
import com.drehverschluss.lexiscope.client.DimensionIcons;
import com.drehverschluss.lexiscope.client.GuiScaleOverride;
import com.drehverschluss.lexiscope.client.ItemNames;
import com.drehverschluss.lexiscope.client.Keys;
import com.drehverschluss.lexiscope.client.LexiscopeSettings;
import com.drehverschluss.lexiscope.client.Partner;
import com.drehverschluss.lexiscope.client.UnlockMessage;
import com.drehverschluss.lexiscope.client.screen.CodexScreen;
import com.drehverschluss.lexiscope.client.style.Styles;
import com.drehverschluss.lexiscope.client.ui.InventoryBookmark;
import com.drehverschluss.lexiscope.compat.Connections;
import com.drehverschluss.lexiscope.network.MobRequest;
import com.drehverschluss.lexiscope.platform.ClientServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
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
    /** Name, icon and color of Lexiscope, also for the preview in the settings. */
    public static final InventoryBookmark.Look BOOKMARK = new InventoryBookmark.Look(Component.translatable("lexiscope.bookmark"), ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/gui/bookmark.png"), 0x8E2F31);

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
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, (container, parent) -> new LexiscopeSettings(parent));
        modEventBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            Keys.OPEN.setKeyConflictContext(KeyConflictContext.IN_GAME);
            event.register(Keys.OPEN);
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            Minecraft minecraft = Minecraft.getInstance();
            GuiScaleOverride.check(minecraft, minecraft.screen instanceof CodexScreen);
            Keys.tick(minecraft);
        });
        bookmark();
        ClientCodex.onUnlocked(UnlockMessage::show);
        Connections.connectClient();
        modEventBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(Connections::connectWindows));
        modEventBus.addListener(RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            Styles.load(resources);
            DimensionIcons.load(resources);
            CodexScreen.resourcesChanged();
        }));
    }

    /** For players without Gearscope, in the window of the survival and of the creative inventory. */
    private static void bookmark() {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, event -> {
            if (!(event.getScreen() instanceof InventoryScreen) && !(event.getScreen() instanceof CreativeModeInventoryScreen)) return;
            event.addListener(new InventoryBookmark(event.getScreen(), BOOKMARK, () -> ClientServices.CLIENT.bookmark() && !Partner.isThere(), ClientServices.CLIENT::bookmarkHeight, CodexScreen::openFromInventory));
            updateBookmark(event.getScreen());
        });
        // The window moves when the recipe book opens, without a new Init
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Pre.class, event -> updateBookmark(event.getScreen()));
        NeoForge.EVENT_BUS.addListener(ScreenEvent.MouseButtonReleased.Pre.class, event -> {
            InventoryBookmark bookmark = InventoryBookmark.on(event.getScreen());
            if (bookmark != null && bookmark.swallows(event.getButton())) event.setCanceled(true);
        });
    }

    private static void updateBookmark(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> inventory)) return;
        InventoryBookmark bookmark = InventoryBookmark.on(screen);
        if (bookmark != null) bookmark.update(new ScreenRectangle(inventory.getGuiLeft(), inventory.getGuiTop(), inventory.getXSize(), inventory.getYSize()));
    }
}
