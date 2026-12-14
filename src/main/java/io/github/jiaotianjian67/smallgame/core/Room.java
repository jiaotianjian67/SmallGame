package io.github.jiaotianjian67.smallgame.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 单个已分配场地的房间。所有调用串行运行在服务端线程。
 * 外层检查区域、入场策略、持久化及离线恢复标记，状态转换返回是否被接受。
 */
public final class Room {
    public enum State {
        DRAFT, VALIDATED, WAITING, COUNTDOWN, PREPARING, RUNNING,
        SETTLING, RESTORING, QUARANTINED, VERIFIED
    }

    /** 同一服务器共享；只允许持有该玩家的房间释放席位。 */
    public static final class Seats {
        private final Map<UUID, Room> claims = new HashMap<>();

        public boolean occupied(UUID player) {
            return claims.containsKey(player);
        }
    }

    private final String id;
    private final int min;
    private final int max;
    private final boolean unattended;
    private final Predicate<UUID> onlineOp;
    private final Seats seats;
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Set<UUID> spectators = new LinkedHashSet<>();
    private final Set<UUID> restoring = new HashSet<>();
    private final Set<UUID> returned = new HashSet<>();
    private final Map<UUID, Long> offlineSince = new HashMap<>();
    private UUID host;
    private UUID match;
    private State state = State.DRAFT;
    private long now = -1;
    private long deadline;
    private int attempt;

    /** onlineOp 只认可实时在线 OP 和集成服主人，离线 UUID 必须返回 false。 */
    public Room(String id, UUID host, int min, int max, boolean unattended,
                Predicate<UUID> onlineOp, Seats seats) {
        if (id.isBlank() || min < 1 || max < min) throw new IllegalArgumentException("房间参数无效");
        this.id = id;
        this.min = min;
        this.max = max;
        this.unattended = unattended;
        this.onlineOp = Objects.requireNonNull(onlineOp);
        this.seats = Objects.requireNonNull(seats);
        if (!admin(host)) throw new IllegalArgumentException("房主必须是在线管理员");
        this.host = host;
    }

    public String id() { return id; }
    public State state() { return state; }
    public UUID host() { return admin(host) ? host : null; }
    public UUID matchId() { return match; }
    public Set<UUID> players() { return Set.copyOf(players); }
    public Set<UUID> spectators() { return Set.copyOf(spectators); }
    public Set<UUID> restoring() { return Set.copyOf(restoring); }
    public long remainingTicks() { return state == State.COUNTDOWN ? deadline - now : 0; }

    private boolean admin(UUID player) {
        return player != null && onlineOp.test(player);
    }

    private boolean waiting() {
        return state == State.WAITING || state == State.COUNTDOWN;
    }

    /** 由场地检查完成回调提交，只有通过验证的房间才能接受玩家。 */
    public boolean validate(UUID op) {
        if (!admin(op) || state != State.DRAFT) return false;
        state = State.VALIDATED;
        return true;
    }

    /** 外部检查通过后发布，也支持已单独验证的房间。 */
    public boolean publish(UUID op) {
        if (state == State.DRAFT && !validate(op)) return false;
        if (!admin(op) || state != State.VALIDATED) return false;
        state = State.WAITING;
        return true;
    }

    public boolean transfer(UUID op, UUID target) {
        if (!admin(op) || !admin(target)) return false;
        host = target;
        return true;
    }

    private boolean claim(UUID player, Set<UUID> members) {
        if (player == null || returned.contains(player) || seats.claims.putIfAbsent(player, this) != null) return false;
        members.add(player);
        return true;
    }

    public boolean join(UUID player) {
        return waiting() && players.size() < max && claim(player, players);
    }

    public boolean spectate(UUID player) {
        return (waiting() || state == State.RUNNING) && claim(player, spectators);
    }

    /** 等待区不替换玩家状态。入局后提前退出仍持锁到个人或整局恢复已核验。 */
    public boolean leave(UUID player) {
        if (!waiting() && state != State.RUNNING) return false;
        if (!players.remove(player) && !spectators.remove(player)) return false;
        offlineSince.remove(player);
        if (waiting()) {
            seats.claims.remove(player, this);
            if (active() < min) state = State.WAITING;
        } else {
            restoring.add(player);
        }
        return true;
    }

    public boolean playerRestored(UUID token, UUID player) {
        if (state != State.RUNNING || !match.equals(token) || !restoring.contains(player)) return false;
        if (!seats.claims.remove(player, this)) return false;
        restoring.remove(player);
        // 同局返还后禁止重入，以免迟到的恢复回调误释放第二次入场的席位。
        returned.add(player);
        return true;
    }

    private int active() {
        return players.size() - offlineSince.size();
    }

    /** 每个服务端 tick 传入在线 UUID 全集。掉线保留 30 秒，但不计入开局人数。 */
    public void tick(long tick, Collection<UUID> onlinePlayers) {
        if (tick < 0 || tick < now) throw new IllegalArgumentException("服务器 tick 回退");
        now = tick;
        if (host == null || !onlinePlayers.contains(host) || !admin(host)) {
            host = onlinePlayers.stream().filter(this::admin).min(UUID::compareTo).orElse(null);
        }
        if (!waiting()) return;
        for (UUID player : Set.copyOf(players)) {
            if (onlinePlayers.contains(player)) {
                offlineSince.remove(player);
            } else if (now - offlineSince.computeIfAbsent(player, ignored -> now) >= 600) {
                leave(player);
            }
        }
        for (UUID viewer : Set.copyOf(spectators)) {
            if (!onlinePlayers.contains(viewer)) leave(viewer);
        }
        if (active() < min || (host == null && !unattended)) {
            state = State.WAITING;
            return;
        }
        if (state == State.WAITING) {
            state = State.COUNTDOWN;
            deadline = now + 300;
        }
        if (active() == max) deadline = Math.min(deadline, now + 100);
        if (now >= deadline) prepare();
    }

    /** OP 可跳过倒计时，但不可跳过最低人数和快照检查。 */
    public boolean start(UUID op) {
        if (!waiting() || !admin(op) || active() < min) return false;
        prepare();
        return true;
    }

    private void prepare() {
        for (UUID offline : Set.copyOf(offlineSince.keySet())) leave(offline);
        match = UUID.randomUUID();
        attempt = 0;
        state = State.PREPARING;
    }

    private boolean advance(UUID token, State from, State to) {
        if (state != from || match == null || !match.equals(token)) return false;
        state = to;
        return true;
    }

    /** 快照已落盘且准备完成后才能开始比赛。 */
    public boolean prepared(UUID token) {
        return advance(token, State.PREPARING, State.RUNNING);
    }

    public boolean settle(UUID token) {
        return advance(token, State.RUNNING, State.SETTLING);
    }

    public boolean restore(UUID token) {
        return advance(token, State.SETTLING, State.RESTORING);
    }

    /** 准备或运行失败时不结算，直接进入恢复，拒绝迟到的失败回调。 */
    public boolean abort(UUID token) {
        return advance(token, State.PREPARING, State.RESTORING)
                || advance(token, State.RUNNING, State.RESTORING);
    }

    public boolean stop(UUID op) {
        if (!admin(op)) return false;
        if (!waiting()) return abort(match);
        for (UUID player : Set.copyOf(players)) leave(player);
        for (UUID viewer : Set.copyOf(spectators)) leave(viewer);
        state = State.WAITING;
        return true;
    }

    /** 首次恢复核验完成后提交。失败保留原锁，人工重试必须使用带代次的重载。 */
    public boolean verified(UUID token, boolean ok) {
        return verified(token, 0, ok);
    }

    /** 仅在发起恢复时记录，异步完成时传回同一代次。 */
    public int restoreAttempt() { return attempt; }

    public boolean verified(UUID token, int generation, boolean ok) {
        if (generation != attempt) return false;
        if (!advance(token, State.RESTORING, ok ? State.VERIFIED : State.QUARANTINED)) return false;
        if (ok) {
            for (Set<UUID> members : java.util.List.of(players, spectators, restoring)) {
                for (UUID player : members) seats.claims.remove(player, this);
                members.clear();
            }
            returned.clear();
            match = null;
            state = State.WAITING;
        }
        return true;
    }

    public boolean retry(UUID op, UUID token) {
        if (!admin(op) || !advance(token, State.QUARANTINED, State.RESTORING)) return false;
        attempt++;
        return true;
    }
}
