package com.extrarawstyle.ae2us.client.pin;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import appeng.api.stacks.AEItemKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Per-save / per-server-and-player pin store for the AE2 terminal pin grid.
 *
 * <p>State is kept sparsely: only non-negative slot indices that actually hold
 * an item are stored, with no padding for gaps. Entries whose index lies
 * outside the current visible {@link #rows()} are preserved on disk, and a
 * pinned item that no longer resolves (removed mod, unknown item id, broken
 * NBT) is silently dropped instead of failing the whole load.</p>
 *
 * <p>Persistence lives under {@code config/ae2us/pins/} in a gzip-compressed
 * NBT file named after a SHA-256 hash of the save root (singleplayer) or
 * server address (multiplayer) plus the player UUID. Writes go to a temporary
 * file and are moved into place atomically; unreadable files are quarantined
 * with a {@code .corrupt-<timestamp>.bak} suffix before starting fresh.</p>
 */
public final class PinStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Object LOCK = new Object();

    private static final int DEFAULT_ROWS = 1;
    private static final String TAG_ROWS = "rows";
    private static final String TAG_ENTRIES = "entries";
    private static final String TAG_SLOT = "slot";
    private static final String TAG_ITEM = "item";

    private static int rows = DEFAULT_ROWS;
    private static final TreeMap<Integer, AEItemKey> PINS = new TreeMap<>();
    @Nullable
    private static String currentKey;
    private static boolean loaded;

    private PinStore() {
    }

    /**
     * Resolves the active save/server + player configuration and loads its pin
     * file when it differs from the one currently in memory. Safe to call
     * repeatedly (for example on every screen init); a no-op when the config
     * is unchanged. Without a connected player the in-memory view is reset
     * without touching disk.
     */
    public static void open() {
        synchronized (LOCK) {
            String key = currentConfigKey();
            if (key == null) {
                PINS.clear();
                rows = DEFAULT_ROWS;
                currentKey = null;
                loaded = false;
                return;
            }
            if (loaded && key.equals(currentKey)) return;
            PINS.clear();
            rows = DEFAULT_ROWS;
            currentKey = key;
            loaded = true;
            load(resolveFile(key));
        }
    }

    public static int rows() {
        synchronized (LOCK) {
            return rows;
        }
    }

    /**
     * Updates the visible row count. Entries beyond the new row count are
     * kept (they are only hidden, never dropped). Negative values clamp to 0.
     */
    public static void rows(int newRows) {
        synchronized (LOCK) {
            int clamped = Math.max(0, newRows);
            if (clamped == rows) return;
            rows = clamped;
            save();
        }
    }

    @Nullable
    public static AEItemKey get(int index) {
        if (index < 0) return null;
        synchronized (LOCK) {
            return PINS.get(index);
        }
    }

    /**
     * @return the slot index holding an item equivalent to {@code key}, or
     *         {@code -1} when absent (or when {@code key} is null).
     */
    public static int indexOf(@Nullable AEItemKey key) {
        if (key == null) return -1;
        synchronized (LOCK) {
            for (Map.Entry<Integer, AEItemKey> entry : PINS.entrySet()) {
                if (sameKey(entry.getValue(), key)) return entry.getKey();
            }
            return -1;
        }
    }

    /**
     * Pins {@code key} at a sparse non-negative {@code index}; a null or
     * unresolvable key unpins the slot instead. Row count is never padded.
     */
    public static void set(int index, @Nullable AEItemKey key) {
        if (index < 0) {
            throw new IllegalArgumentException("Pin index must be non-negative: " + index);
        }
        synchronized (LOCK) {
            AEItemKey normalized = normalize(key);
            if (normalized == null) {
                if (!PINS.containsKey(index)) return;
                PINS.remove(index);
            } else {
                AEItemKey previous = PINS.put(index, normalized);
                if (Objects.equals(previous, normalized)) return;
            }
            save();
        }
    }

    /** Removes all pins while keeping the current row count. */
    public static void clear() {
        synchronized (LOCK) {
            if (PINS.isEmpty()) return;
            PINS.clear();
            save();
        }
    }

    @Nullable
    private static AEItemKey normalize(@Nullable AEItemKey key) {
        if (key == null) return null;
        ItemStack stack = key.toStack(1);
        if (stack.isEmpty()) return null;
        return AEItemKey.of(stack);
    }

    private static boolean sameKey(@Nullable AEItemKey a, @Nullable AEItemKey b) {
        if (a == null || b == null) return false;
        if (a.equals(b) || b.equals(a)) return true;
        ItemStack stackA = a.toStack(1);
        ItemStack stackB = b.toStack(1);
        if (stackA.isEmpty() || stackB.isEmpty()) return false;
        return ItemStack.isSameItemSameTags(stackA, stackB);
    }

    @Nullable
    private static String currentConfigKey() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null) return null;
        String scope;
        MinecraftServer singleplayer = minecraft.getSingleplayerServer();
        if (singleplayer != null) {
            Path root = singleplayer.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            scope = "sp:" + root;
        } else {
            ServerData server = minecraft.getCurrentServer();
            if (server == null || server.ip == null || server.ip.isEmpty()) return null;
            scope = "mp:" + server.ip;
        }
        return scope + "|" + minecraft.player.getUUID();
    }

    private static Path storageDir() {
        Minecraft minecraft = Minecraft.getInstance();
        Path base = minecraft.gameDirectory.toPath();
        return base.resolve("config").resolve("ae2us").resolve("pins");
    }

    private static Path resolveFile(String key) {
        return storageDir().resolve(sha256Hex(key) + ".nbt");
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                builder.append(Character.forDigit((b >> 4) & 0xF, 16));
                builder.append(Character.forDigit(b & 0xF, 16));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static void load(Path file) {
        if (!Files.isRegularFile(file)) return;
        try {
            CompoundTag root;
            try (InputStream in = Files.newInputStream(file)) {
                root = NbtIo.readCompressed(in);
            }
            if (root == null) {
                quarantine(file);
                PINS.clear();
                rows = DEFAULT_ROWS;
                return;
            }
            parse(root);
        } catch (Exception e) {
            LOGGER.warn("[AE2US] Failed to read pin store {}; backing it up and starting fresh", file, e);
            quarantine(file);
            PINS.clear();
            rows = DEFAULT_ROWS;
        }
    }

    private static void parse(CompoundTag root) {
        int storedRows = root.contains(TAG_ROWS, Tag.TAG_INT) ? root.getInt(TAG_ROWS) : DEFAULT_ROWS;
        rows = Math.max(0, storedRows);
        ListTag entries = root.getList(TAG_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.contains(TAG_SLOT, Tag.TAG_INT)) continue;
            int slot = entry.getInt(TAG_SLOT);
            if (slot < 0) continue;
            if (!entry.contains(TAG_ITEM, Tag.TAG_COMPOUND)) continue;
            ItemStack stack = ItemStack.of(entry.getCompound(TAG_ITEM));
            if (stack.isEmpty()) continue;
            AEItemKey key = AEItemKey.of(stack);
            if (key == null) continue;
            PINS.put(slot, key);
        }
    }

    private static void quarantine(Path file) {
        try {
            if (!Files.exists(file)) return;
            String name = file.getFileName().toString() + ".corrupt-" + System.currentTimeMillis() + ".bak";
            Path backup = file.resolveSibling(name);
            Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.warn("[AE2US] Failed to quarantine corrupt pin store {}", file, e);
        }
    }

    private static void save() {
        if (!loaded || currentKey == null) return;
        Path file = resolveFile(currentKey);
        CompoundTag root = new CompoundTag();
        root.putInt(TAG_ROWS, rows);
        ListTag entries = new ListTag();
        for (Map.Entry<Integer, AEItemKey> mapEntry : PINS.entrySet()) {
            AEItemKey key = mapEntry.getValue();
            if (key == null) continue;
            ItemStack stack = key.toStack(1);
            if (stack.isEmpty()) continue;
            CompoundTag itemTag = stack.save(new CompoundTag());
            if (itemTag.isEmpty()) continue;
            CompoundTag entry = new CompoundTag();
            entry.putInt(TAG_SLOT, mapEntry.getKey());
            entry.put(TAG_ITEM, itemTag);
            entries.add(entry);
        }
        root.put(TAG_ENTRIES, entries);
        try {
            Path dir = file.getParent();
            if (dir != null) Files.createDirectories(dir);
            Path temp = file.resolveSibling(file.getFileName().toString() + ".tmp");
            try (OutputStream out = Files.newOutputStream(temp)) {
                NbtIo.writeCompressed(root, out);
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            LOGGER.warn("[AE2US] Failed to save pin store {}", file, e);
        }
    }
}
