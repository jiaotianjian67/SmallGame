package io.github.jiaotianjian67.smallgame;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** 公共入口仅绑定服务端生命周期，兼容集成服务器。 */
public final class SmallGame implements ModInitializer {
    @Override
    public void onInitialize() {
        io.github.jiaotianjian67.smallgame.platform.fabric.RoomCommands.register();
        var loader = FabricLoader.getInstance();
        var version = loader.getModContainer("smallgame").orElseThrow()
                .getMetadata().getVersion().getFriendlyString();
        var log = LoggerFactory.getLogger("smallgame");
        log.info("SmallGame {} initialized ({})", version, loader.getEnvironmentType());
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
                log.info("SmallGame {} server ready, slots={}", version, server.getPlayerList().getMaxPlayers()));
    }
}

