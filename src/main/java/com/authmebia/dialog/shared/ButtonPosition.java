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
 * {@code row:col} (also {@code row,col} or {@code r2c1}) addresses a cell of the
 * button grid, both 1-based. The dialog's column count is the widest column any
 * button asks for, so {@code 2:1} and {@code 2:2} put two buttons side by side
 * on the second row. {@code footer} (also {@code separate} or {@code exit}) asks
 * for the dialog's separate footer row, the same slot Logout uses with
 * {@code links.position: separated}. A dialog has one such slot, so only the first
 * footer button gets it and the rest fall back to {@code bottom}. A cell past the end of the list lands in the last slot,
 * because a dialog grid cannot have gaps.
 * A button without a position keeps the existing layout behaviour, so nothing
 * changes for configs that do not use this key.</p>
 *
 * <p>This is a cosmetic option: an unparsable value is ignored and the button
 * keeps its default position instead of failing the whole dialog.</p>
 */
public record ButtonPosition(Kind kind, int index, int column) {

    public enum Kind { TOP, BOTTOM, INDEX, GRID, FOOTER }

    public ButtonPosition(Kind kind, int index) {
        this(kind, index, 0);
    }

    private static final java.util.regex.Pattern GRID_PATTERN =
            java.util.regex.Pattern.compile("^(?:r)?(\\d+)\\s*(?:[:,xc])\\s*(?:c)?(\\d+)$");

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
            case "footer":
            case "separate":
            case "exit":
                return new ButtonPosition(Kind.FOOTER, 0);
            default:
                break;
        }
        java.util.regex.Matcher grid = GRID_PATTERN.matcher(value.toLowerCase(Locale.ROOT));
        if (grid.matches()) {
            try {
                int row = Integer.parseInt(grid.group(1));
                int column = Integer.parseInt(grid.group(2));
                if (row < 1 || column < 1) return null;
                return new ButtonPosition(Kind.GRID, row, column);
            } catch (NumberFormatException e) {
                return null;
            }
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
        return merge(main, extras, positions, columnsFor(positions, 1));
    }

    /**
     * The column count a dialog needs so every {@code row:col} position fits:
     * the widest requested column, or {@code fallback} when none is a grid cell.
     */
    public static int columnsFor(List<ButtonPosition> positions, int fallback) {
        int columns = 0;
        for (ButtonPosition position : positions) {
            if (position != null && position.kind() == Kind.GRID) {
                columns = Math.max(columns, position.column());
            }
        }
        return columns > 0 ? columns : fallback;
    }

    public static <T> List<T> merge(List<T> main, List<T> extras, List<ButtonPosition> positions, int columns) {
        List<T> result = new ArrayList<>(main.size() + extras.size());
        result.addAll(main);
        List<T> tail = new ArrayList<>();
        List<T> bottom = new ArrayList<>();
        for (int i = 0; i < extras.size(); i++) {
            T extra = extras.get(i);
            ButtonPosition position = i < positions.size() ? positions.get(i) : null;
            if (position == null) {
                tail.add(extra);
            } else if (position.kind() == Kind.BOTTOM || position.kind() == Kind.FOOTER) {
                bottom.add(extra);
            } else {
                result.add(position.targetIndex(result.size(), columns), extra);
            }
        }
        result.addAll(tail);
        result.addAll(bottom);
        return result;
    }

    private int targetIndex(int size, int columns) {
        return switch (kind) {
            case GRID -> Math.max(0, Math.min((index - 1) * Math.max(1, columns) + (column - 1), size));
            case TOP -> 0;
            case BOTTOM, FOOTER -> size;
            case INDEX -> Math.max(0, Math.min(index - 1, size));
        };
    }
}
