package com.authmebia.dialog.shared;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Where a configured button sits in the rendered button list.
 *
 * <p>{@code top} and {@code bottom} are relative to the dialog's own button
 * cluster (Login/Register/Logout on the auth dialogs, the configured buttons on
 * a custom screen), and a plain number is a 1-based index into the final list.
 * A button without a position keeps the existing layout behaviour, so nothing
 * changes for configs that do not use this key.</p>
 *
 * <p>This is a cosmetic option: an unparsable value is ignored and the button
 * keeps its default position instead of failing the whole dialog.</p>
 */
public record ButtonPosition(Kind kind, int index) {

    public enum Kind { TOP, BOTTOM, INDEX }

    /**
     * @return the parsed position, or {@code null} when the key is absent or
     *         not one of the accepted forms
     */
    public static ButtonPosition parse(String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;
        switch (value.toLowerCase(Locale.ROOT)) {
            case "top":
                return new ButtonPosition(Kind.TOP, 0);
            case "bottom":
                return new ButtonPosition(Kind.BOTTOM, 0);
            default:
                break;
        }
        try {
            int ordinal = Integer.parseInt(value);
            if (ordinal < 1) return null;
            return new ButtonPosition(Kind.INDEX, ordinal);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Places {@code extras} into {@code main}, one at a time in config order.
     *
     * <p>An extra without a position is appended after the main cluster, which
     * is what every config without the new key expects. Moving one entry at a
     * time means the result does not depend on which key was written first.
     * {@code bottom} really is the last slot, after those unpositioned entries,
     * so mixing the two never puts a "bottom" button above an appended one.</p>
     */
    public static <T> List<T> merge(List<T> main, List<T> extras, List<ButtonPosition> positions) {
        List<T> result = new ArrayList<>(main.size() + extras.size());
        result.addAll(main);
        List<T> tail = new ArrayList<>();
        List<T> bottom = new ArrayList<>();
        for (int i = 0; i < extras.size(); i++) {
            T extra = extras.get(i);
            ButtonPosition position = i < positions.size() ? positions.get(i) : null;
            if (position == null) {
                tail.add(extra);
            } else if (position.kind() == Kind.BOTTOM) {
                bottom.add(extra);
            } else {
                result.add(position.targetIndex(result.size()), extra);
            }
        }
        result.addAll(tail);
        result.addAll(bottom);
        return result;
    }

    private int targetIndex(int size) {
        return switch (kind) {
            case TOP -> 0;
            case BOTTOM -> size;
            case INDEX -> Math.max(0, Math.min(index - 1, size));
        };
    }
}
