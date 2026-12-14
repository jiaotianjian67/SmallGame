package io.github.jiaotianjian67.smallgame.storage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.NoSuchFileException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 每个世界、每层快照使用独立目录。后台执行阻塞 IO，调用方需等 prepare 成功再改玩家。
 * 同一玩家仅允许一个未结束事务。恢复时按原值替换，验证玩家存档落盘后再 complete。
 */
public final class SnapshotStore {
    private static final int MAGIC = 0x53475001;
    private static final int HEADER = Integer.BYTES + 3 * 16;
    private static final int HASH = 32;
    private static final int MAX_DATA = 16 * 1024 * 1024;
    private static final String PENDING = ".pending";
    private static final Object LOCAL_LOCK = new Object();

    private final Path directory;
    private final UUID scope;

    /** 外部不可修改已经读取的快照。 */
    public record Snapshot(UUID transaction, byte[] data) {
        public Snapshot {
            Objects.requireNonNull(transaction);
            data = data.clone();
        }

        @Override
        public byte[] data() {
            return data.clone();
        }
    }

    /** 目录应位于目标世界的私有数据目录，禁止在运行时跨世界复制整个目录。 */
    public SnapshotStore(Path directory) throws IOException {
        this.directory = Files.createDirectories(directory).toRealPath();
        scope = withDirectoryLock(() -> {
            Path file = this.directory.resolve("scope.id");
            if (!exists(file)) {
                try (var entries = Files.list(this.directory)) {
                    if (entries.anyMatch(path -> !path.getFileName().toString().equals("store.lock"))) {
                        throw new IOException("Missing snapshot scope in non-empty directory");
                    }
                }
                writeAtomic(file, putId(ByteBuffer.allocate(16), UUID.randomUUID()).array());
            }
            return readId(ByteBuffer.wrap(read(file, 16, 16)));
        });
    }

    /** 同事务同内容重试返回 false。任何其他冲突均拒绝写入。 */
    public boolean prepare(UUID player, UUID transaction, byte[] data) throws IOException {
        if (data.length == 0 || data.length > MAX_DATA) throw new IOException("Invalid snapshot size");
        byte[] frozen = data.clone();
        return locked(() -> {
            Path target = active(player);
            if (exists(closed(player, transaction))) throw new IOException("Transaction already closed");
            if (exists(target)) {
                verify(target, player, transaction, frozen);
                return false;
            }
            ByteBuffer body = ByteBuffer.allocate(HEADER + frozen.length + HASH);
            body.putInt(MAGIC);
            putId(body, scope);
            putId(body, player);
            putId(body, transaction);
            body.put(frozen);
            body.put(digest(body.array()));
            writeAtomic(target, body.array());
            verify(target, player, transaction, frozen);
            return true;
        });
    }

    /** 读取失败不得视为无待办。 */
    public Optional<Snapshot> pending(UUID player) throws IOException {
        return locked(() -> {
            Path target = active(player);
            if (!exists(target)) return Optional.empty();
            Snapshot snapshot = decode(target, player);
            if (exists(closed(player, snapshot.transaction()))) {
                throw new IOException("Snapshot has conflicting completion record");
            }
            return Optional.of(snapshot);
        });
    }

    /** 仅扫描索引，损坏的文件也必须保持隔离。 */
    public Set<UUID> pendingPlayers() throws IOException {
        return locked(() -> {
            Set<UUID> players = new HashSet<>();
            try (var entries = Files.newDirectoryStream(directory, "*" + PENDING)) {
                for (Path file : entries) {
                    String name = file.getFileName().toString();
                    try {
                        UUID player = UUID.fromString(name.substring(0, name.length() - PENDING.length()));
                        if (!name.equals(player + PENDING)) throw new IOException("Noncanonical snapshot name");
                        players.add(player);
                    } catch (IllegalArgumentException badName) {
                        throw new IOException("Invalid pending snapshot name", badName);
                    }
                }
            }
            return Set.copyOf(players);
        });
    }

    /** 原子改名同时保留可核验的备份和去重凭证。 */
    public boolean complete(UUID player, UUID transaction) throws IOException {
        return locked(() -> {
            Path archive = closed(player, transaction);
            Path current = active(player);
            if (exists(archive)) {
                verify(archive, player, transaction, null);
                if (exists(current) && decode(current, player).transaction.equals(transaction)) {
                    throw new IOException("Snapshot has conflicting completion record");
                }
                return false;
            }
            verify(current, player, transaction, null);
            Files.move(current, archive, StandardCopyOption.ATOMIC_MOVE);
            return true;
        });
    }

    private Path active(UUID player) {
        return directory.resolve(Objects.requireNonNull(player) + PENDING);
    }

    private Path closed(UUID player, UUID transaction) {
        return directory.resolve(Objects.requireNonNull(player) + "." + Objects.requireNonNull(transaction) + ".closed");
    }

    private void verify(Path file, UUID player, UUID transaction, byte[] expected) throws IOException {
        Snapshot snapshot = decode(file, player);
        if (!snapshot.transaction.equals(transaction)
                || (expected != null && !Arrays.equals(expected, snapshot.data))) {
            throw new IOException("Snapshot transaction or content conflict");
        }
    }

    private Snapshot decode(Path file, UUID player) throws IOException {
        byte[] bytes = read(file, HEADER + 1 + HASH, HEADER + MAX_DATA + HASH);
        int end = bytes.length - HASH;
        if (!MessageDigest.isEqual(digest(bytes), Arrays.copyOfRange(bytes, end, bytes.length))) {
            throw new IOException("Snapshot checksum mismatch");
        }
        ByteBuffer body = ByteBuffer.wrap(bytes);
        if (body.getInt() != MAGIC || !scope.equals(readId(body)) || !player.equals(readId(body))) {
            throw new IOException("Snapshot version, scope or player mismatch");
        }
        return new Snapshot(readId(body), Arrays.copyOfRange(bytes, HEADER, end));
    }

    private static byte[] digest(byte[] bytes) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(bytes, 0, bytes.length - HASH);
            return sha.digest();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static ByteBuffer putId(ByteBuffer buffer, UUID id) {
        return buffer.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
    }

    private static UUID readId(ByteBuffer buffer) {
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static boolean exists(Path file) throws IOException {
        try {
            var attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attrs.isRegularFile()) throw new IOException("Invalid snapshot path");
            return true;
        } catch (NoSuchFileException missing) {
            return false;
        }
    }

    private static byte[] read(Path file, int min, int max) throws IOException {
        if (!exists(file)) throw new IOException("Missing snapshot");
        try (var channel = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long size = channel.size();
            if (size < min || size > max) throw new IOException("Invalid snapshot length");
            ByteBuffer result = ByteBuffer.allocate((int) size);
            while (result.hasRemaining()) {
                if (channel.read(result) < 0) throw new IOException("Truncated snapshot");
            }
            return result.array();
        }
    }

    private void writeAtomic(Path target, byte[] bytes) throws IOException {
        Path temp = Files.createTempFile(directory, "write-", ".tmp");
        try {
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer source = ByteBuffer.wrap(bytes);
                while (source.hasRemaining()) channel.write(source);
                channel.force(true);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private interface Operation<T> {
        T run() throws IOException;
    }

    private <T> T locked(Operation<T> operation) throws IOException {
        return withDirectoryLock(() -> {
            UUID actual = readId(ByteBuffer.wrap(read(directory.resolve("scope.id"), 16, 16)));
            if (!scope.equals(actual)) throw new IOException("Snapshot directory scope changed");
            return operation.run();
        });
    }

    // JVM 内避免重叠文件锁异常，跨进程通过同一目录锁序列化检查和提交。
    private <T> T withDirectoryLock(Operation<T> operation) throws IOException {
        synchronized (LOCAL_LOCK) {
            try (var channel = FileChannel.open(directory.resolve("store.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 var lock = channel.lock()) {
                if (!lock.isValid()) throw new IOException("Snapshot store lock lost");
                return operation.run();
            }
        }
    }
}
