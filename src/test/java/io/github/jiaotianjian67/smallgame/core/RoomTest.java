package io.github.jiaotianjian67.smallgame.core;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 纯 Java 服务端时序测试，无 Minecraft、磁盘或网络参与。 */
public final class RoomTest {
    private RoomTest() {}

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), viewer = UUID.randomUUID();
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        var ops = new HashSet<>(Set.of(owner, other));
        var seats = new Room.Seats();
        var first = new Room("a", owner, 2, 3, false, ops::contains, seats);
        var second = new Room("b", other, 1, 1, true, ops::contains, seats);
        check(!first.join(a) && !first.publish(a) && first.publish(owner));
        check(second.publish(other) && first.join(a));
        check(!first.join(a) && !second.join(a) && !first.spectate(a));
        check(first.spectate(viewer) && !second.join(viewer));
        check(!first.start(owner) && first.join(b));
        var online = List.of(a, b, owner, viewer, other);
        first.tick(100, online);
        check(first.state() == Room.State.COUNTDOWN && first.remainingTicks() == 300);
        first.tick(101, List.of(a, owner, viewer, other));
        check(first.state() == Room.State.WAITING && !first.start(owner));
        first.tick(102, online);
        check(first.leave(viewer) && first.join(viewer));
        first.tick(103, online);
        check(first.remainingTicks() == 100 && !first.join(owner));
        check(!first.transfer(a, other) && !first.transfer(owner, a));
        check(first.transfer(owner, other) && other.equals(first.host()));
        ops.remove(other);
        check(!first.start(other));
        first.tick(104, online);
        check(owner.equals(first.host()));
        ops.clear();
        first.tick(204, online);
        check(first.host() == null && first.state() == Room.State.WAITING);
        check(second.join(other));
        second.tick(215, online);
        second.tick(315, online);
        check(second.state() == Room.State.PREPARING && second.host() == null);
        UUID old = second.matchId();
        check(second.prepared(old) && !second.prepared(old));
        check(second.settle(old) && !second.settle(old) && second.restore(old));
        check(second.verified(old, false) && second.state() == Room.State.QUARANTINED);
        check(!second.verified(old, true) && !second.retry(a, old) && !second.join(a));
        ops.add(owner);
        check(second.retry(owner, old) && !second.verified(old, 0, true));
        check(second.verified(old, 1, true) && !second.verified(old, true));
        check(second.join(other) && second.start(owner));
        check(!old.equals(second.matchId()) && !second.prepared(old));
        check(second.stop(owner) && second.state() == Room.State.RESTORING);
        check(!second.verified(old, true) && second.verified(second.matchId(), true));
        first.tick(400, online);
        first.tick(500, online);
        UUID current = first.matchId();
        check(first.prepared(current) && first.leave(a) && !second.join(a));
        check(first.playerRestored(current, a) && !first.playerRestored(current, a));
        check(!first.spectate(a) && first.leave(viewer) && first.restoring().equals(Set.of(viewer)));
        check(second.join(a) && first.stop(owner) && !first.playerRestored(current, viewer));
        check(first.verified(current, true) && !first.join(a));
        check(first.join(b));
        first.tick(600, List.of(owner));
        first.tick(1199, List.of(owner));
        check(first.players().contains(b));
        first.tick(1200, List.of(owner));
        check(first.players().isEmpty());
        System.out.println("RoomTest passed");
    }
}
