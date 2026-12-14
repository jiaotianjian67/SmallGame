package io.github.jiaotianjian67.smallgame.platform.fabric;

import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.jiaotianjian67.smallgame.core.Room;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** 仅开发启动参数开启隔离房间。不传送、不换装、不写世界或战绩。 */
public final class RoomCommands {
    private final Map<String, Room> rooms = new LinkedHashMap<>();
    private final Room.Seats seats = new Room.Seats();
    private long tick;

    private RoomCommands() {}

    public static void register() {
        Map<MinecraftServer, RoomCommands> sessions = new java.util.IdentityHashMap<>();
        ServerLifecycleEvents.SERVER_STARTED.register(s -> sessions.put(s, new RoomCommands()));
        ServerLifecycleEvents.SERVER_STOPPED.register(sessions::remove);
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            var commands = sessions.get(s);
            if (commands != null) commands.advance(s);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            for (String alias : new String[]{"sg", "smallgame"}) {
                var root = literal(alias);
                root.then(literal("list").executes(ctx -> {
                    var source = ctx.getSource();
                    var service = sessions.get(source.getServer());
                    if (service == null) return 0;
                    reply(source, "SmallGame rooms=" + service.rooms.size());
                    service.rooms.values().forEach(room -> reply(source, room.id() + " " + room.state()
                            + " " + room.players().size() + " 人 " + room.remainingTicks() + " ticks"));
                    return 1;
                }));
                if (Boolean.getBoolean("smallgame.testRooms")) {
                    var test = literal("test");
                    for (String action : new String[]{"create", "join", "spectate", "leave", "stop", "start"}) {
                        test.then(literal(action).then(argument("room", StringArgumentType.word()).executes(ctx -> {
                            var source = ctx.getSource();
                            var service = sessions.get(source.getServer());
                            return service == null ? 0 : service.execute(source, action,
                                    StringArgumentType.getString(ctx, "room"));
                        })));
                    }
                    root.then(test);
                }
                dispatcher.register(root);
            }
        });
    }

    private static boolean admin(MinecraftServer server, UUID id) {
        var player = server.getPlayerList().getPlayer(id);
        if (player == null) return false;
        var profile = new NameAndId(player.getGameProfile());
        return server.isSingleplayerOwner(profile) || server.getPlayerList().getOps().get(profile) != null;
    }

    private static void reply(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false);
    }

    private int execute(CommandSourceStack source, String action, String id) {
        var server = source.getServer();
        var player = source.getPlayer();
        if (player == null || !id.matches("[a-z0-9_]{1,32}")) {
            source.sendFailure(Component.literal("需要玩家身份及合法房间 ID"));
            return 0;
        }
        var uid = player.getUUID();
        var room = rooms.get(id);
        if (action.equals("create") && room == null && admin(server, uid)) {
            room = new Room(id, uid, 1, 16, false, who -> admin(server, who), seats);
            if (!room.publish(uid)) return 0;
            rooms.put(id, room);
        } else {
            if (room != null && action.equals("start")) room.tick(tick, online(server));
            boolean accepted = room != null && switch (action) {
                case "join" -> room.join(uid);
                case "spectate" -> room.spectate(uid);
                case "leave" -> room.leave(uid);
                case "stop" -> room.stop(uid);
                case "start" -> room.start(uid);
                default -> false;
            };
            if (!accepted) {
                source.sendFailure(Component.literal("操作被拒绝，请检查身份、房间状态及已有席位"));
                return 0;
            }
        }
        reply(source, "隔离测试 " + id + " " + room.state());
        return 1;
    }

    private static java.util.List<UUID> online(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream().map(p -> p.getUUID()).toList();
    }

    private void advance(MinecraftServer server) {
        tick++;
        if (rooms.isEmpty()) return;
        var online = online(server);
        for (var room : rooms.values()) {
            room.tick(tick, online);
            var match = room.matchId();
            // 测试房只运行排队和身份核验，到准备阶段取消，不产生比赛和结算。
            if (room.state() == Room.State.PREPARING) {
                for (var id : room.players()) {
                    var player = server.getPlayerList().getPlayer(id);
                    if (player != null) player.sendSystemMessage(Component.literal("排队测试结束，未开始游戏"));
                }
                room.abort(match);
            }
            if (room.state() == Room.State.RESTORING) {
                room.verified(match, room.players().stream().allMatch(seats::occupied)
                        && room.spectators().stream().allMatch(seats::occupied));
            }
        }
    }
}
