package com.drehverschluss.gearscope.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Only the outside of the class with this name in Gearscope, to compile against. */
public record OpenGearscopePayload() implements CustomPacketPayload {
    @Override
    public Type<OpenGearscopePayload> type() {
        throw new UnsupportedOperationException();
    }
}
