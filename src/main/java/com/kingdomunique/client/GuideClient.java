package com.kingdomunique.client;

import com.kingdomunique.network.GuideProgressPayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

@Environment(EnvType.CLIENT)
public final class GuideClient {
    private static GuideProgressPayload latest;
    private GuideClient() {}

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(GuideProgressPayload.ID,
                (payload, context) -> latest = payload);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> latest = null);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> latest = null);
    }

    /** Null means unknown, never a fabricated empty kingdom or completed milestone. */
    public static GuideProgressPayload latest() { return latest; }
}
