package io.github.jiaotianjian67.smallgame.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 可选客户端启动检查，不注册服务端游戏逻辑。 */
public final class SmallGameClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("smallgame/client");
    private static final String LANGUAGE = "assets/smallgame/lang/zh_cn.json";

    @Override
    public void onInitializeClient() {
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> checkTranslation());
    }

    // 启动事件可能早于首轮资源重载完成，直接检查模组内置翻译，不依赖玩家所选语言。
    private static void checkTranslation() {
        var path = FabricLoader.getInstance().getModContainer("smallgame")
                .flatMap(mod -> mod.findPath(LANGUAGE));
        if (path.isEmpty()) {
            LOGGER.warn("SmallGame 缺少内置语言文件 {}", LANGUAGE);
            return;
        }
        try (var reader = Files.newBufferedReader(path.get())) {
            JsonElement entry = JsonParser.parseReader(reader).getAsJsonObject().get("smallgame.client.ready");
            if (entry == null || !entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()
                    || entry.getAsString().isBlank()) {
                LOGGER.warn("{} 缺少有效翻译 smallgame.client.ready", LANGUAGE);
                return;
            }
            LOGGER.info("SmallGame [zh_cn] {}", entry.getAsString());
        } catch (IOException | JsonParseException | IllegalStateException error) {
            LOGGER.warn("SmallGame 无法读取 " + LANGUAGE, error);
        }
    }
}
