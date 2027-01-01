package com.drehverschluss.lexiscope.platform;

import com.drehverschluss.lexiscope.LexiscopeServerConfig;
import com.drehverschluss.lexiscope.Names;
import com.drehverschluss.lexiscope.platform.services.IPlatformHelper;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

public class NeoForgePlatformHelper implements IPlatformHelper {
    @Override
    public String getPlatformName() {
        return "NeoForge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public String modName(String namespace, Class<?> mob) {
        return ModList.get().getModContainerById(namespace).map(ModContainer::getModInfo).map(IModInfo::getDisplayName).orElseGet(() -> {
            // Every mod file is a Java module of its own. A mod can also use a mob class of the game or of another mod, so the files of the namespace come first.
            List<IModFileInfo> files = ModList.get().getModFiles();
            List<IModFileInfo> owners = files.stream().filter(file -> Files.exists(file.getFile().findResource("assets", namespace))).toList();
            if (owners.size() != 1) owners = files.stream().filter(file -> file.moduleName().equals(mob.getModule().getName()) && !file.getMods().getFirst().getModId().equals("minecraft")).toList();
            return owners.isEmpty() ? Names.readable(namespace) : owners.getFirst().getMods().getFirst().getDisplayName();
        });
    }

    @Override
    public ServerPlayer nobody(ServerLevel level) {
        return FakePlayerFactory.getMinecraft(level);
    }

    @Override
    public CompoundTag persistentData(Entity entity) {
        return entity.getPersistentData();
    }

    @Override
    public boolean mobsByKills() {
        return LexiscopeServerConfig.MOBS.get() == LexiscopeServerConfig.Unlocking.KILLS;
    }

    @Override
    public void setMobsByKills(boolean on) {
        LexiscopeServerConfig.MOBS.set(on ? LexiscopeServerConfig.Unlocking.KILLS : LexiscopeServerConfig.Unlocking.OPEN);
        LexiscopeServerConfig.SPEC.save();
    }

    @Override
    public List<String> modVersions() {
        return ModList.get().getMods().stream().map(mod -> mod.getModId() + "=" + mod.getVersion()).toList();
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.isProduction();
    }
}
