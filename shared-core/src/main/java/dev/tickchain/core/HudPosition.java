package dev.tickchain.core;

/** Preset HUD anchor positions. Kept free of Minecraft types so every version shares it. */
public enum HudPosition {
    TOP_LEFT("top_left", "Top Left"),
    TOP_RIGHT("top_right", "Top Right"),
    BOTTOM_LEFT("bottom_left", "Bottom Left"),
    BOTTOM_RIGHT("bottom_right", "Bottom Right");

    private final String id;
    private final String displayName;

    HudPosition(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public HudPosition next() {
        HudPosition[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static HudPosition fromId(String id) {
        if (id != null) {
            for (HudPosition position : values()) {
                if (position.id.equalsIgnoreCase(id.trim())) {
                    return position;
                }
            }
        }
        return TOP_LEFT;
    }
}
