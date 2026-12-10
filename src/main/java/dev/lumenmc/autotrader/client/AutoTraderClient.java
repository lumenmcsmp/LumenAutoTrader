package dev.lumenmc.autotrader.client;

import dev.lumenmc.autotrader.net.PanelPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Optional client half. Without LumenUI nothing is registered, so the server knows this client cannot show the panel and
 * falls back to the action bar. The panel classes are only touched after the check, so the mod works without LumenUI.
 */
public final class AutoTraderClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (!FabricLoader.getInstance().isModLoaded("lumenui")) return;
        ClientPlayNetworking.registerGlobalReceiver(PanelPayload.TYPE, (payload, ctx) -> ctx.client().execute(() -> PanelScreen.show(payload)));
    }
}
