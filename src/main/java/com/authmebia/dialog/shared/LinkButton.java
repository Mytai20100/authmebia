package com.authmebia.dialog.shared;

import net.kyori.adventure.text.Component;

public final class LinkButton {

    public enum Action {
        OPEN_URL,
        COPY
    }

    public enum Layout {
        GROUPED,
        SEPARATED;

        public static Layout parse(String raw, Layout fallback) {
            if (raw == null) return fallback;
            try {
                return Layout.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return fallback;
            }
        }
    }

    public enum ButtonRowLayout {
        HORIZONTAL,
        VERTICAL;

        public static ButtonRowLayout parse(String raw, ButtonRowLayout fallback) {
            if (raw == null) return fallback;
            try {
                return ButtonRowLayout.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return fallback;
            }
        }
    }

    private final boolean enabled;
    private final Component label;
    private final Action action;
    private final String value;
    private final int width;
    private final ButtonPosition position;

    public LinkButton(boolean enabled, Component label, Action action, String value, int width) {
        this(enabled, label, action, value, width, null);
    }

    public LinkButton(boolean enabled, Component label, Action action, String value, int width,
                      ButtonPosition position) {
        this.enabled = enabled;
        this.label = label;
        this.action = action;
        this.value = value;
        this.width = width;
        this.position = position;
    }

    public ButtonPosition position() {
        return position;
    }

    public boolean enabled() {
        return enabled;
    }

    public Component label() {
        return label;
    }

    public Action action() {
        return action;
    }

    public String value() {
        return value;
    }

    public int width() {
        return width;
    }
}
