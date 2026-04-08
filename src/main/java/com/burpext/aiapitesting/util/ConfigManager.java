package com.burpext.aiapitesting.util;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.file.*;
import java.util.logging.Logger;

/**
 * ConfigManager — reads/writes the system-level config file.
 *
 * Config file location (system-wide, not per Burp project):
 *  Windows : %APPDATA%\ai-api-testing\config.json
 *  Linux   : ~/.config/ai-api-testing/config.json
 *  macOS   : ~/.config/ai-api-testing/config.json
 *
 * Stores: OpenAI API key and preferences.
 * On first run, creates directory and empty config.
 */
public class ConfigManager {

    private static final Logger log = Logger.getLogger(ConfigManager.class.getName());
    private static final String APP_DIR_NAME = "ai-api-testing";
    private static final String CONFIG_FILE = "config.json";

    private final Path configDir;
    private final Path configFile;
    private final ObjectMapper mapper = new ObjectMapper();

    private Config config;

    public ConfigManager() {
        this.configDir = resolveConfigDir();
        this.configFile = configDir.resolve(CONFIG_FILE);
        ensureDirectoryExists();
        load();
    }

    private Path resolveConfigDir() {
        // Windows: %APPDATA%\ai-api-testing
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Paths.get(appData, APP_DIR_NAME);
        }
        // Linux/macOS: ~/.config/ai-api-testing
        String userHome = System.getProperty("user.home");
        return Paths.get(userHome, ".config", APP_DIR_NAME);
    }

    private void ensureDirectoryExists() {
        try {
            Files.createDirectories(configDir);
        } catch (IOException e) {
            log.warning("Could not create config directory: " + configDir + " — " + e.getMessage());
        }
    }

    /** Load config from disk. Creates default if missing. */
    public void load() {
        if (Files.exists(configFile)) {
            try {
                config = mapper.readValue(configFile.toFile(), Config.class);
                log.info("Config loaded from: " + configFile);
                return;
            } catch (IOException e) {
                log.warning("Failed to parse config file, using defaults: " + e.getMessage());
            }
        }
        // Default config
        config = new Config();
        save();
    }

    /** Save current config to disk atomically. */
    public void save() {
        try {
            Path tmp = configFile.resolveSibling(CONFIG_FILE + ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), config);
            Files.move(tmp, configFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.warning("Failed to save config: " + e.getMessage());
        }
    }

    // ── API key ───────────────────────────────────────────────────────────────

    public String getApiKey() {
        return config.openaiApiKey != null ? config.openaiApiKey : "";
    }

    public void setApiKey(String key) {
        config.openaiApiKey = (key != null) ? key.trim() : "";
        save();
    }

    public boolean hasApiKey() {
        return config.openaiApiKey != null && !config.openaiApiKey.isBlank();
    }

    // ── Preferences ───────────────────────────────────────────────────────────

    public String getModel() {
        return config.model != null ? config.model : "gpt-4o";
    }

    public void setModel(String model) {
        config.model = model;
        save();
    }

    public int getMaxTokens() {
        return config.maxTokens > 0 ? config.maxTokens : 4096;
    }

    /** Full path of the config directory (for MemoryManager) */
    public Path getConfigDir() {
        return configDir;
    }

    /** For display in UI */
    public String getConfigFilePath() {
        return configFile.toString();
    }

    // ── Config model ─────────────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Config {
        public String openaiApiKey = "";
        public String model = "gpt-4o";
        public int maxTokens = 4096;
        public double temperature = 0.2;
        public String openaiBaseUrl = "https://api.openai.com/v1/chat/completions";
    }
}
