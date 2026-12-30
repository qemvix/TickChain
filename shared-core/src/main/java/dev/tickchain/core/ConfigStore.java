package dev.tickchain.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Persists TickChainConfig as a small, human-readable properties file. Java-8 compatible so the
 * same store is used by modern Fabric builds and the independent 1.8.9 Forge build.
 */
public final class ConfigStore {
    public static final String FILE_NAME = "tickchain.properties";
    public static final int FORMAT_VERSION = 1;

    private final Path file;
    private String lastError;

    public ConfigStore(Path file) {
        if (file == null) {
            throw new IllegalArgumentException("file");
        }
        this.file = file;
    }

    public Path file() {
        return file;
    }

    public String lastError() {
        return lastError;
    }

    /** Loads the file or returns defaults when missing/unreadable. Invalid values are clamped. */
    public TickChainConfig load() {
        lastError = null;
        TickChainConfig config = new TickChainConfig();
        if (!Files.isRegularFile(file)) {
            config.normalize();
            return config;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
            config.enabled = readBoolean(properties, "enabled", config.enabled);
            config.leftEnabled = readBoolean(properties, "left.enabled", config.leftEnabled);
            config.rightEnabled = readBoolean(properties, "right.enabled", config.rightEnabled);
            config.axeHistoryMs = readInt(properties, "axe.history.ms", config.axeHistoryMs);
            config.activationMs = readInt(properties, "activation.ms", config.activationMs);
            readDelay(properties, "left", config.left);
            readDelay(properties, "right", config.right);
            config.hudEnabled = readBoolean(properties, "hud.enabled", config.hudEnabled);
            config.hudShowActivation = readBoolean(properties, "hud.show_activation", config.hudShowActivation);
            config.hudShowRemaining = readBoolean(properties, "hud.show_remaining", config.hudShowRemaining);
            config.hudShowDelay = readBoolean(properties, "hud.show_delay", config.hudShowDelay);
            config.hudPosition = HudPosition.fromId(properties.getProperty("hud.position", config.hudPosition.id()));
            config.normalize();
        } catch (IOException | RuntimeException exception) {
            lastError = "Could not read " + file + ": " + exception.getMessage();
            return TickChainConfig.defaults();
        }
        return config;
    }

    /**
     * Writes the normalized configuration atomically when the filesystem supports it. Returns
     * false and records lastError when saving failed; callers may surface that in the GUI/log.
     */
    public boolean save(TickChainConfig config) {
        lastError = null;
        config.normalize();
        Properties properties = toProperties(config);
        Path parent = file.toAbsolutePath().getParent();
        Path temp = file.resolveSibling(file.getFileName().toString() + ".tmp");
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                properties.store(writer, "TickChain configuration - client-side input timing utility");
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            lastError = "Could not save " + file + ": " + exception.getMessage();
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // Best-effort cleanup only; the original save error remains recorded.
            }
            return false;
        }
    }

    private static Properties toProperties(TickChainConfig config) {
        Properties properties = new Properties();
        properties.setProperty("config_version", Integer.toString(FORMAT_VERSION));
        properties.setProperty("enabled", Boolean.toString(config.enabled));
        properties.setProperty("left.enabled", Boolean.toString(config.leftEnabled));
        properties.setProperty("right.enabled", Boolean.toString(config.rightEnabled));
        properties.setProperty("axe.history.ms", Integer.toString(config.axeHistoryMs));
        properties.setProperty("activation.ms", Integer.toString(config.activationMs));
        writeDelay(properties, "left", config.left);
        writeDelay(properties, "right", config.right);
        properties.setProperty("hud.enabled", Boolean.toString(config.hudEnabled));
        properties.setProperty("hud.show_activation", Boolean.toString(config.hudShowActivation));
        properties.setProperty("hud.show_remaining", Boolean.toString(config.hudShowRemaining));
        properties.setProperty("hud.show_delay", Boolean.toString(config.hudShowDelay));
        properties.setProperty("hud.position", config.hudPosition.id());
        return properties;
    }

    private static void readDelay(Properties properties, String prefix, TickChainConfig.DelaySettings delay) {
        delay.randomized = readBoolean(properties, prefix + ".randomized", delay.randomized);
        delay.minDelayMs = readInt(properties, prefix + ".min_delay.ms", delay.minDelayMs);
        delay.maxDelayMs = readInt(properties, prefix + ".max_delay.ms", delay.maxDelayMs);
        delay.fixedMode = readBoolean(properties, prefix + ".fixed_mode", delay.fixedMode);
        delay.fixedDelayMs = readInt(properties, prefix + ".fixed_delay.ms", delay.fixedDelayMs);
    }

    private static void writeDelay(Properties properties, String prefix, TickChainConfig.DelaySettings delay) {
        properties.setProperty(prefix + ".randomized", Boolean.toString(delay.randomized));
        properties.setProperty(prefix + ".min_delay.ms", Integer.toString(delay.minDelayMs));
        properties.setProperty(prefix + ".max_delay.ms", Integer.toString(delay.maxDelayMs));
        properties.setProperty(prefix + ".fixed_mode", Boolean.toString(delay.fixedMode));
        properties.setProperty(prefix + ".fixed_delay.ms", Integer.toString(delay.fixedDelayMs));
    }

    private static boolean readBoolean(Properties properties, String key, boolean fallback) {
        String value = properties.getProperty(key);
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        return fallback;
    }

    private static int readInt(Properties properties, String key, int fallback) {
        String value = properties.getProperty(key);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }
}
