package com.friendsystemmod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("friendsystemmod.json");

    public enum ThemePreset {
        OBSIDIAN_CYAN("Obsidian Cyan", 0xFF00F0FF, 0xFF3B82F6, 0x0B101B, 0x131B2E),
        NEON_VIOLET("Neon Violet", 0xFFD946EF, 0xFF8B5CF6, 0x110B1E, 0x1D1333),
        EMERALD_GHOST("Emerald Ghost", 0xFF10B981, 0xFF34D399, 0x091714, 0x102620),
        CRIMSON_OPS("Crimson Ops", 0xFFF43F5E, 0xFFFB923C, 0x1A0B10, 0x29121A),
        ARCTIC_FROST("Arctic Frost", 0xFF38BDF8, 0xFFE0F2FE, 0x0E1726, 0x18263D);

        public final String label;
        public final int accentPrimary;
        public final int accentSecondary;
        public final int panelBaseRgb;
        public final int cardBaseRgb;

        ThemePreset(String label, int accentPrimary, int accentSecondary, int panelBaseRgb, int cardBaseRgb) {
            this.label = label;
            this.accentPrimary = accentPrimary;
            this.accentSecondary = accentSecondary;
            this.panelBaseRgb = panelBaseRgb;
            this.cardBaseRgb = cardBaseRgb;
        }
    }

    public List<String> friends = new ArrayList<>();

    // HUD & Visuals
    public boolean showSquadHud = true;
    public boolean showCompass = true;
    public boolean showTracers = false;
    public boolean showWorldMarkers = true;
    public boolean showPingBeams = true;
    public boolean showOffscreenIndicators = true;
    public boolean showToasts = true;
    public boolean soundNotifications = true;
    public boolean middleClickAddFriend = true;

    // Scales & Positions
    public float menuScale = 0.85f;
    public float hudScale = 0.90f;
    public float hudOpacity = 0.88f;
    public int squadHudX = 10;
    public int squadHudY = 38;

    // Pings & Navigation
    public double maxMarkerDistance = 300.0;
    public int pingLifetimeSeconds = 25;
    public float lowHpThreshold = 6.0f;

    // Colors & Themes
    public ThemePreset themePreset = ThemePreset.OBSIDIAN_CYAN;
    public boolean customAccentEnabled = false;
    public int customAccentColor = 0xFF00F0FF;

    public int getAccentColor() {
        return customAccentEnabled ? (0xFF000000 | (customAccentColor & 0x00FFFFFF)) : themePreset.accentPrimary;
    }

    public int getSecondaryColor() {
        return themePreset.accentSecondary;
    }

    public int getPanelBackgroundColor() {
        int alpha = Math.max(95, Math.min(248, Math.round(hudOpacity * 235f)));
        return (alpha << 24) | (themePreset.panelBaseRgb & 0x00FFFFFF);
    }

    public int getCardBackgroundColor() {
        int alpha = Math.max(105, Math.min(250, Math.round(hudOpacity * 240f)));
        return (alpha << 24) | (themePreset.cardBaseRgb & 0x00FFFFFF);
    }

    public static ModConfig load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                String json = Files.readString(CONFIG_PATH);
                ModConfig loaded = GSON.fromJson(json, ModConfig.class);
                if (loaded != null) {
                    if (loaded.friends == null) loaded.friends = new ArrayList<>();
                    if (loaded.themePreset == null) loaded.themePreset = ThemePreset.OBSIDIAN_CYAN;
                    if (loaded.menuScale < 0.55f || loaded.menuScale > 1.5f) loaded.menuScale = 0.85f;
                    return loaded;
                }
            } catch (IOException ignored) {
            }
        }
        ModConfig cfg = new ModConfig();
        cfg.save();
        return cfg;
    }

    public void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(this));
        } catch (IOException ignored) {
        }
    }
}
