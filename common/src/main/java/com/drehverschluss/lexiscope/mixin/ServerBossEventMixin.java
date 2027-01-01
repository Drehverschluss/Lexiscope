package com.drehverschluss.lexiscope.mixin;

import com.drehverschluss.lexiscope.learn.BossBarWatch;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Neither the game nor NeoForge tells anybody that a boss bar appears, and there is no list of them. Only listens, changes nothing. */
@Mixin(ServerBossEvent.class)
public abstract class ServerBossEventMixin {
    @Inject(method = "addPlayer", at = @At("TAIL"))
    private void lexiscope$shown(ServerPlayer player, CallbackInfo callback) {
        BossBarWatch.shown((ServerBossEvent) (Object) this);
    }
}
