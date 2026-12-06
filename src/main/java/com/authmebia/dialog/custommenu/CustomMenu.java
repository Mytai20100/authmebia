package com.authmebia.dialog.custommenu;

import com.authmebia.dialog.customscreen.CustomScreen;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * One entry of {@code custom_menus}. Unlike {@link CustomScreen}, a menu is a
 * dialog registered in the dialog registry during the bootstrap phase, so the
 * client itself can open it from the pause screen or with the Quick Actions
 * key. Its title and content are therefore fixed at startup (no {@code
 * {player}}, no PlaceholderAPI), but its buttons may still carry a
 * {@code customClick} callback that opens another screen or menu when clicked.
 */
public record CustomMenu(
        String id,
        boolean enabled,
        Target target,
        Component title,
        Component externalTitle,
        Component content,
        boolean allowClose,
        int buttonWidth,
        List<CustomScreen.Button> buttons
) {

    public enum Target {
        PAUSE, QUICK_ACTIONS, BOTH;

        public static Target parse(String raw) {
            if (raw == null) return PAUSE;
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "quick_actions", "quick", "quickactions" -> QUICK_ACTIONS;
                case "both" -> BOTH;
                default -> PAUSE;
            };
        }

        public boolean pause() {
            return this == PAUSE || this == BOTH;
        }

        public boolean quickActions() {
            return this == QUICK_ACTIONS || this == BOTH;
        }
    }

    /**
     * Dialog ids become registry keys, so they must be lowercase and only use
     * the characters a namespaced key accepts.
     */
    public static String normalizeId(String raw) {
        if (raw == null) return "";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
                out.append(c);
            } else {
                out.append('_');
            }
        }
        return out.toString();
    }

    /**
     * Builds a menu from its {@code custom_menus} map entry.
     *
     * @param parser turns a config string into a component; the caller decides
     *               whether PlaceholderAPI and {@code {player}} are available
     */
    public static CustomMenu fromMap(Map<?, ?> map, Function<String, Component> parser,
                                     int defaultButtonWidth) {
        if (map == null || map.isEmpty()) return null;
        String id = normalizeId(string(map, "id", ""));
        if (id.isBlank()) return null;

        boolean enabled = bool(map, "enabled", true);
        Target target = Target.parse(string(map, "target", "pause"));

        Component title = parser.apply(string(map, "title", "Menu"));
        if (title == null) title = Component.text("Menu");
        Component externalTitle = parser.apply(string(map, "external_title", ""));
        Component content = parser.apply(string(map, "content", ""));

        boolean allowClose = bool(map, "allow_close", true);
        int buttonWidth = clampWidth(number(map, "button_width", defaultButtonWidth));

        List<CustomScreen.Button> buttons = new ArrayList<>();
        Object rawButtons = map.get("buttons");
        if (rawButtons instanceof List<?> list) {
            for (Object entry : list) {
                if (!(entry instanceof Map<?, ?> buttonMap)) continue;
                Component label = parser.apply(string(buttonMap, "label", "OK"));
                if (label == null) label = Component.text("OK");
                String rawAction = string(buttonMap, "action", "close");
                CustomScreen.Button.Action action = CustomScreen.Button.Action.parse(rawAction);
                String value = string(buttonMap, "value", "");
                if (value.isBlank() && rawAction.trim().startsWith("<")) {
                    value = rawAction;
                }
                int width = clampWidth(number(buttonMap, "width", buttonWidth));
                com.authmebia.dialog.shared.ButtonPosition position =
                        com.authmebia.dialog.shared.ButtonPosition.parse(string(buttonMap, "position", null));
                buttons.add(new CustomScreen.Button(label, action, value, width, null, position));
            }
        }

        return new CustomMenu(id, enabled, target, title, externalTitle, content, allowClose,
                buttonWidth, buttons);
    }

    private static int clampWidth(int width) {
        if (width < 1) return 1;
        if (width > 1024) return 1024;
        return width;
    }

    private static String string(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value != null ? value.toString() : fallback;
    }

    private static boolean bool(Map<?, ?> map, String key, boolean fallback) {
        Object value = map.get(key);
        if (value instanceof Boolean b) return b;
        if (value != null) return Boolean.parseBoolean(value.toString());
        return fallback;
    }

    private static int number(Map<?, ?> map, String key, int fallback) {
        Object value = map.get(key);
        if (value instanceof Number n) return n.intValue();
        if (value != null) {
            try {
                return Integer.parseInt(value.toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }
}
