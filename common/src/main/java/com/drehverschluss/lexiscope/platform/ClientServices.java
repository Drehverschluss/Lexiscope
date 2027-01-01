package com.drehverschluss.lexiscope.platform;

import com.drehverschluss.lexiscope.platform.services.IClientHelper;

/** Like {@link Services}, but never touched on a dedicated server. */
public final class ClientServices {
    public static final IClientHelper CLIENT = Services.load(IClientHelper.class);

    private ClientServices() {}
}
