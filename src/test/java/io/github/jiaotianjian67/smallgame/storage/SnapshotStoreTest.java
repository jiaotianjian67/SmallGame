package io.github.jiaotianjian67.smallgame.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

/** 独立文件测试，仅在临时目录中操作。 */
public final class SnapshotStoreTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private interface Action {
        void run() throws IOException;
    }

    private static void rejected(Action action) {
        try {
            action.run();
            throw new AssertionError("expected IOException");
        } catch (IOException expected) {
            // 冲突必须拒绝，不允许覆盖。
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("sg-snapshot-");
        try {
            run(dir);
            System.out.println("SnapshotStoreTest passed");
        } finally {
            try (var files = Files.walk(dir)) {
                for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static void run(Path dir) throws Exception {
        var first = new SnapshotStore(dir);
        UUID p = UUID.randomUUID(), other = UUID.randomUUID();
        UUID tx = UUID.randomUUID(), next = UUID.randomUUID();
        byte[] data = {1, 2, 3};
        Path scope = dir.resolve("scope.id");
        byte[] originalScope = Files.readAllBytes(scope);
        Files.delete(scope);
        rejected(() -> first.prepare(p, tx, data));
        byte[] wrongScope = originalScope.clone();
        wrongScope[0] ^= 1;
        Files.write(scope, wrongScope);
        rejected(() -> first.prepare(p, tx, data));
        rejected(first::pendingPlayers);
        Files.write(scope, originalScope);
        check(first.prepare(p, tx, data));
        check(!first.prepare(p, tx, data));
        rejected(() -> first.prepare(p, tx, new byte[]{9}));
        rejected(() -> first.prepare(p, next, data));
        rejected(() -> first.complete(p, next));

        var restart = new SnapshotStore(dir);
        check(restart.pendingPlayers().equals(Set.of(p)));
        var loaded = restart.pending(p).orElseThrow();
        check(loaded.transaction().equals(tx));
        loaded.data()[0] = 9;
        check(Arrays.equals(data, loaded.data()));
        check(restart.complete(p, tx));
        var second = new SnapshotStore(dir);
        check(!second.complete(p, tx));
        rejected(() -> second.prepare(p, tx, data));
        check(second.pending(p).isEmpty() && second.pendingPlayers().isEmpty());
        Path active = dir.resolve(p + ".pending");
        Files.copy(dir.resolve(p + "." + tx + ".closed"), active);
        rejected(() -> second.pending(p));
        rejected(() -> second.complete(p, tx));
        Files.delete(active);

        try (var workers = Executors.newFixedThreadPool(2)) {
            var a = workers.submit(() -> first.prepare(p, next, data));
            var b = workers.submit(() -> second.prepare(p, next, data));
            check(a.get() != b.get());
        }
        check(!first.complete(p, tx));
        Path swapped = dir.resolve(other + ".pending");
        Files.copy(active, swapped);
        rejected(() -> second.pending(other));

        Path foreign = Files.createDirectory(dir.resolve("foreign"));
        var foreignStore = new SnapshotStore(foreign);
        Files.copy(active, foreign.resolve(active.getFileName()));
        rejected(() -> foreignStore.pending(p));

        byte[] corrupt = Files.readAllBytes(active);
        corrupt[corrupt.length - 1] ^= 1;
        Files.write(active, corrupt);
        rejected(() -> first.pending(p));
        rejected(() -> first.complete(p, next));
        rejected(() -> first.prepare(p, UUID.randomUUID(), data));
        check(first.pendingPlayers().equals(Set.of(p, other)));
        Files.write(active, new byte[]{1});
        rejected(() -> second.pending(p));
    }
}
