package com.authmebia.dialog.customscreen;

import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import com.authmebia.cfg.TitleScript;
import com.authmebia.dialog.Dialoglib;
import com.authmebia.dialog.shared.ButtonPosition;
import com.authmebia.dialog.shared.DialogTags;
import com.authmebia.dialog.util.IconSpec;
import com.authmebia.dialog.util.Util;
import com.authmebia.service.ConnectionState;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("UnstableApiUsage")
public record CustomScreen(
        String id,
        boolean enabled,
        Component title,
        Component content,
        boolean allowClose,
        int buttonWidth,
        List<Button> buttons,
        Trigger trigger,
        String soundOnShow,
        String iconName,
        Component checkboxLabel,
        CheckboxAction checkboxAction,
        TitleScript titleScript
) {

    public enum Trigger {
        COMMAND, POSTJOIN, PREJOIN;

        public static Trigger parse(String raw) {
            if (raw == null) return COMMAND;
            return switch (raw.trim().toLowerCase()) {
                case "postjoin" -> POSTJOIN;
                case "prejoin"  -> PREJOIN;
                default         -> COMMAND;
            };
        }
    }
    public enum CheckboxAction {
        CLOSE,
        SHOW;

        public static CheckboxAction parse(String raw) {
            if (raw == null) return SHOW;
            return switch (raw.trim().toLowerCase()) {
                case "close" -> CLOSE;
                default      -> SHOW;
            };
        }
    }

    public record Button(Component label, Action action, String value, int width, String sound,
                         ButtonPosition position) {
        public enum Action {
            CLOSE, OPEN_URL, COPY,
            COMMAND,
            CONSOLE,
            /** Opens another {@code custom_screens} entry, referenced by id in {@link #value}. */
            OPEN_SCREEN,
            /** Opens a registered {@code custom_menus} entry, referenced by id in {@link #value}. */
            OPEN_MENU;

            public static Action parse(String raw) {
                if (raw == null) return CLOSE;
                String value = raw.trim();
                if (isTag(value, SCREEN_TAG)) return OPEN_SCREEN;
                if (isTag(value, MENU_TAG)) return OPEN_MENU;
                return switch (value.toLowerCase(java.util.Locale.ROOT)) {
                    case "open_url" -> OPEN_URL;
                    case "copy"     -> COPY;
                    case "command"  -> COMMAND;
                    case "console"  -> CONSOLE;
                    // Same as writing the tag in `action`, for admins who prefer
                    // action+value symmetry: action: open_screen, value: rules.
                    case "open_screen", "screen" -> OPEN_SCREEN;
                    case "open_menu", "menu"     -> OPEN_MENU;
                    default         -> CLOSE;
                };
            }
        }

        /** The tag target, i.e. the referenced id, or an empty string. */
        public String target() {
            return targetOf(value, action);
        }
    }

    /** Tag prefixes accepted in a button's {@code action}, e.g. {@code <custom_screen:rules_page>}. */
    public static final String SCREEN_TAG = "<custom_screen:";
    public static final String MENU_TAG = "<custom_menu:";

    /**
     * Resolves the id a tag-style action points at, for callers that only have
     * the raw {@code action}/{@code value} strings (the startup reference
     * check for {@code custom_menus} buttons, which are never parsed into a
     * {@link Button} before click time).
     */
    public static String targetOf(String value, Button.Action action) {
        String raw = value == null ? "" : value.trim();
        if (raw.isBlank()) return "";
        if (action == Button.Action.OPEN_SCREEN) {
            String tagged = tagTarget(raw, SCREEN_TAG);
            return tagged.isEmpty() ? raw : tagged;
        }
        if (action == Button.Action.OPEN_MENU) {
            String tagged = tagTarget(raw, MENU_TAG);
            return tagged.isEmpty() ? raw : tagged;
        }
        return raw;
    }

    /**
     * How many dialogs a single button click may chain through. Only relevant to
     * the pre-join flow, where every level is awaited on the same blocking step;
     * in game each click is a fresh call and the player can always walk back.
     */
    public static final int MAX_NESTED_DEPTH = 8;

    /** A tag button the player clicked, resolved by the caller. */
    private record NestedRequest(String id, boolean menu) {}

    private static boolean isTag(String value, String prefix) {
        return value.regionMatches(true, 0, prefix, 0, prefix.length())
                && value.endsWith(">");
    }

    /**
     * Extracts the id out of {@code <custom_screen:id>} / {@code <custom_menu:id>}.
     *
     * @return the trimmed id, or an empty string when the tag is malformed
     */
    public static String tagTarget(String raw, String prefix) {
        if (raw == null) return "";
        String value = raw.trim();
        if (!isTag(value, prefix)) return "";
        return value.substring(prefix.length(), value.length() - 1).trim();
    }

    public static boolean isAutoDismissedFor(com.authmebia.dialog.customscreen.CustomScreen screen, UUID uuid) {
        return screen.checkboxAction() == CheckboxAction.CLOSE
                && AuthMeBia.get().screenDismissStore().isDismissed(uuid, screen.id());
    }

    public static void showCustomScreen(Player player, com.authmebia.dialog.customscreen.CustomScreen screen, String playerName) {
        showCustomScreen(player, screen, playerName, null);
    }

    /**
     * Shows a screen in game. A button tagged with another screen replaces this
     * one; the checkbox's "do not show again" flag is not consulted for that,
     * because that flag only suppresses an unprompted auto-show and an explicit
     * click is not one.
     */
    public static void showCustomScreen(Player player, com.authmebia.dialog.customscreen.CustomScreen screen,
                                        String playerName, Runnable afterDismiss) {
        if (!screen.enabled() || player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        try {
            if (screen.soundOnShow() != null) {
                Dialoglib.playSound(player, screen.soundOnShow());
            }

            NestedSink sink = (id, menu, next) -> openNested(player, id, menu, playerName, next);
            // Never empty: buildCustomButtons always adds a fallback OK button
            // when the screen has no button that ends it.
            List<ActionButton> buttons = buildCustomButtons(screen, uuid, playerName, null, afterDismiss, sink);

            playTitles(player, screen);
            IconTitle iconTitle = resolveIcon(screen, playerName);
            player.showDialog(Dialog.create(d -> d
                    .empty()
                    .base(Dialoglib.buildBase(iconTitle.title(), screen.content(), screen.allowClose(), checkboxInputs(screen),
                            null, iconTitle.leadingBody()))
                    .type(DialogType.multiAction(buttons, null, columnsOf(screen)))
            ));
        } catch (NoClassDefFoundError ignored) {}
    }

    /**
     * Opens a screen or menu referenced by a button tag. Both are shown with a
     * server-side call rather than a {@code show_dialog} click event, so the
     * action works the same for a registered menu and a config screen.
     *
     * <p>{@code afterDismiss} is the continuation the current screen was shown
     * with (the next entry of the post-join sequence). The nested screen takes
     * it over, so a chain of screens still ends where a single screen would,
     * instead of silently dropping the rest of the queue.</p>
     */
    private static void openNested(Player player, String id, boolean menu, String playerName,
                                   Runnable afterDismiss) {
        if (menu) {
            Dialog registered = DialogLink.registeredMenu(id);
            if (registered == null) {
                DialogTags.warnOnce("menu:" + id, DialogLink.missingMenuReason(id));
                return;
            }
            player.showDialog(registered);
            return;
        }
        CustomScreen target = resolveScreen(id, playerName);
        if (target == null) {
            DialogTags.warnOnce("screen:" + id, DialogLink.missingScreenReason(id));
            return;
        }
        showCustomScreen(player, target, playerName, afterDismiss);
    }

    /**
     * Looks a screen up with the player's name in place, so {@code {player}} and
     * PlaceholderAPI resolve inside the target's own title and content.
     */
    public static CustomScreen resolveScreen(String id, String playerName) {
        AuthMeBia plugin = AuthMeBia.get();
        if (plugin == null || id == null || id.isBlank()) return null;
        CustomScreen[] holder = new CustomScreen[1];
        Cfg.withPlayerContext(playerName, () -> holder[0] = plugin.cfg().customScreen(id));
        if (holder[0] == null || !holder[0].enabled()) return null;
        return holder[0];
    }
    public static void showCustomScreenBlocking(
            PlayerConfigurationConnection conn,
            com.authmebia.dialog.customscreen.CustomScreen screen, String playerName) {
        CustomScreen current = screen;
        // A screen opened from another screen must be awaited in this same
        // blocking step, so the sequential pre-join queue cannot advance while
        // a nested dialog is on screen. It is a loop, not a nested call: the
        // click that asks for the next screen runs on the thread that has to
        // deliver the following click, so awaiting there would stall it.
        for (int step = 0; step < MAX_NESTED_DEPTH; step++) {
            NestedRequest request = showBlockingStep(conn, current, playerName);
            if (request == null) return;
            if (request.menu()) {
                // buildCustomButton already drops menu tags on this path.
                return;
            }
            CustomScreen next = resolveScreen(request.id(), playerName);
            if (next == null) {
                DialogTags.warnOnce("screen:" + request.id(), DialogLink.missingScreenReason(request.id()));
                return;
            }
            current = next;
        }
        DialogTags.warnOnce("prejoin-depth", "Pre-join custom_screens chain stopped after "
                + MAX_NESTED_DEPTH + " dialogs for " + playerName + "; check for screens that"
                + " open each other in a loop.");
    }

    /**
     * @return the nested screen the player asked for, or {@code null} when this
     *         dialog was answered/closed/timed out
     */
    private static NestedRequest showBlockingStep(
            PlayerConfigurationConnection conn,
            com.authmebia.dialog.customscreen.CustomScreen screen, String playerName) {
        if (!screen.enabled()) return null;
        if (!ConnectionState.isConnected(conn)) return null;
        UUID uuid = conn.getProfile().getId();
        try {
            final NestedRequest[] requested = new NestedRequest[1];
            CountDownLatch latch = new CountDownLatch(1);
            NestedSink sink = (id, menu, next) -> requested[0] = new NestedRequest(id, menu);
            List<ActionButton> buttons = buildCustomButtons(screen, uuid, playerName, latch, null, sink);

            IconTitle iconTitle = resolveIcon(screen, playerName);
            conn.getAudience().showDialog(Dialog.create(d -> d
                    .empty()
                    .base(Dialoglib.buildBase(iconTitle.title(), screen.content(), screen.allowClose(), checkboxInputs(screen),
                            null, iconTitle.leadingBody()))
                    .type(DialogType.multiAction(buttons, null, columnsOf(screen)))
            ));
            Dialoglib.await(latch);
            return requested[0];
        } catch (NoClassDefFoundError ignored) {
            return null;
        }
    }

    private static void playTitles(Player player, CustomScreen screen) {
        TitleScript script = screen.titleScript();
        if (script == null || script.isEmpty() || !player.isOnline()) return;
        AuthMeBia plugin = AuthMeBia.get();
        if (plugin == null) return;
        com.authmebia.AuthMe auth = plugin.authMeListener();
        if (auth == null || !auth.isAuthenticated(player)) return;
        java.util.Set<String> triggers = new java.util.HashSet<>();
        triggers.add("is_login");
        if (auth.isFirstJoinSession(player.getUniqueId())) {
            triggers.add("is_firstjoin");
        } else {
            triggers.add("is_rejoin");
        }
        if (auth.wasRegisteredThisSession(player.getUniqueId())) {
            triggers.add("is_registed");
        }
        plugin.titles().play(player, script, triggers);
    }

    private static final String DISMISS_INPUT_KEY = "dismiss_forever";

    @FunctionalInterface
    private interface CompletionAwareAction {
        void run(DialogResponseView response, Audience audience, Runnable completion);
    }

    /**
     * What a nested screen button does at click time. In game it opens the
     * target immediately; during the pre-join flow it only records the request,
     * because the blocking loop owns the single outstanding await.
     */
    @FunctionalInterface
    private interface NestedSink {
        void open(String id, boolean isMenu, Runnable afterDismiss);
    }

    private static List<DialogInput> checkboxInputs(com.authmebia.dialog.customscreen.CustomScreen screen) {
        if (screen.checkboxLabel() == null) return List.of();
        return List.of(DialogInput.bool(DISMISS_INPUT_KEY, screen.checkboxLabel())
                .initial(false)
                .build());
    }

    private static DialogActionCallback dismissAwareCallback(
            com.authmebia.dialog.customscreen.CustomScreen screen, UUID uuid,
            CompletionAwareAction action, CountDownLatch latchOrNull, Runnable afterDismiss) {
        return (DialogResponseView r, Audience a) -> {
            AtomicBoolean completed = new AtomicBoolean();
            Runnable completion = () -> {
                if (!completed.compareAndSet(false, true)) return;
                if (latchOrNull != null) latchOrNull.countDown();
                runAfterDismiss(afterDismiss);
            };
            try {
                if (screen.checkboxAction() == CheckboxAction.CLOSE && screen.checkboxLabel() != null) {
                    Boolean checked = r.getBoolean(DISMISS_INPUT_KEY);
                    if (Boolean.TRUE.equals(checked)) {
                        AuthMeBia plugin = AuthMeBia.get();
                        if (plugin != null) plugin.screenDismissStore().markDismissed(uuid, screen.id());
                    }
                }
                if (action == null) {
                    completion.run();
                } else {
                    action.run(r, a, completion);
                }
            } catch (Throwable t) {
                completion.run();
                throw t;
            }
        };
    }

    private static void runAfterDismiss(Runnable afterDismiss) {
        if (afterDismiss == null) return;
        try {
            afterDismiss.run();
        } catch (Throwable t) {
            AuthMeBia plugin = AuthMeBia.get();
            if (plugin != null) {
                plugin.getLogger().warning("Custom screen sequence failed: " + t.getMessage());
            }
        }
    }

    private record IconTitle(Component title, DialogBody leadingBody) {}

    private static IconTitle resolveIcon(com.authmebia.dialog.customscreen.CustomScreen screen, String playerName) {
        Component title = screen.title() != null ? screen.title() : Component.text("Notice");
        IconSpec icon = AuthMeBia.get().cfg().icon(screen.iconName());
        if (icon == null) return new IconTitle(title, null);

        Component inline = icon.toInlineComponent(playerName);
        if (inline != null) {
            return new IconTitle(inline.appendSpace().append(title), null);
        }
        return new IconTitle(title, icon.toItemBody());
    }

    private static int columnsOf(com.authmebia.dialog.customscreen.CustomScreen screen) {
        List<ButtonPosition> positions = new ArrayList<>();
        for (com.authmebia.dialog.customscreen.CustomScreen.Button btn : screen.buttons()) {
            positions.add(btn.position());
        }
        return ButtonPosition.columnsFor(positions, 1);
    }

    private static List<ActionButton> buildCustomButtons(com.authmebia.dialog.customscreen.CustomScreen screen,
                                                         UUID uuid, String playerName, CountDownLatch latchOrNull,
                                                         Runnable afterDismiss, NestedSink sink) {
        List<ActionButton> buttons = new ArrayList<>();
        List<ButtonPosition> positions = new ArrayList<>();
        boolean hasAdvancingButton = false;
        for (com.authmebia.dialog.customscreen.CustomScreen.Button btn : screen.buttons()) {
            String value = btn.value() == null ? "" : btn.value().replace("{player}", playerName);
            ActionButton built = buildCustomButton(screen, btn, value, uuid, playerName, latchOrNull, afterDismiss, sink);
            if (built == null) continue;
            if (btn.action() == Button.Action.CLOSE || btn.action() == Button.Action.COMMAND
                    || btn.action() == Button.Action.CONSOLE) {
                hasAdvancingButton = true;
            }
            buttons.add(built);
            positions.add(btn.position());
        }
        buttons = ButtonPosition.merge(List.of(), buttons, positions, columnsOf(screen));
        if (!hasAdvancingButton) {
            // Also the way out of a screen whose only buttons lead elsewhere.
            buttons.add(ActionButton.builder(Component.text("OK"))
                    .width(screen.buttonWidth())
                    .action(DialogAction.customClick(
                            dismissAwareCallback(screen, uuid, null, latchOrNull, afterDismiss),
                            ClickCallback.Options.builder().build()))
                    .build());
        }
        return buttons;
    }

    /**
     * @return the button, or {@code null} when it had to be dropped: a tag
     *         pointing at a missing screen/menu is logged and removed here, when
     *         the dialog is built, so clicking can never fail.
     */
    private static ActionButton buildCustomButton(com.authmebia.dialog.customscreen.CustomScreen screen,
                                                  Button btn, String value, UUID uuid, String playerName,
                                                  CountDownLatch latchOrNull,
                                                  Runnable afterDismiss, NestedSink sink) {
        if (btn.action() == Button.Action.OPEN_SCREEN || btn.action() == Button.Action.OPEN_MENU) {
            boolean menu = btn.action() == Button.Action.OPEN_MENU;
            String target = btn.target();
            String where = "custom_screens entry '" + screen.id() + "'";
            if (target.isEmpty()) {
                DialogTags.warnOnce("empty:" + screen.id() + ":" + value,
                        where + " has a button with an empty " + (menu ? MENU_TAG : SCREEN_TAG)
                                + "...> target; that button was dropped.");
                return null;
            }
            if (target.equalsIgnoreCase(screen.id())) {
                DialogTags.warnOnce("self:" + screen.id(),
                        where + " has a button that opens itself (" + target + "); that button was dropped.");
                return null;
            }
            if (menu) {
                Dialog registered = DialogLink.registeredMenu(target);
                if (registered == null) {
                    DialogTags.warnOnce("menu:" + target, where + ": "
                            + DialogLink.missingMenuReason(target) + " That button was dropped.");
                    return null;
                }
                if (latchOrNull != null) {
                    // A registry dialog reports no dismissal back to us, so
                    // nothing would ever count the pre-join latch down and the
                    // player would be stuck on it until the safety timeout.
                    DialogTags.warnOnce("menu-prejoin:" + target, where + ": "
                            + MENU_TAG + target + "> cannot be opened during the pre-join flow because"
                            + " a custom_menus dialog does not report when it is closed; that button was"
                            + " dropped. Use a custom_screens entry for pre-join content.");
                    return null;
                }
                if (afterDismiss != null) {
                    // Same reason: this screen is one step of a sequence, and a
                    // registry dialog reports no dismissal, so the rest of the
                    // sequence would never run.
                    DialogTags.warnOnce("menu-sequence:" + target, where + ": "
                            + MENU_TAG + target + "> cannot be opened from a screen that is part of a"
                            + " multi-screen sequence; that button was dropped. Put it on a screen that"
                            + " is shown on its own, or use a custom_screens entry.");
                    return null;
                }
            } else if (resolveScreen(target, playerName) == null) {
                DialogTags.warnOnce("screen:" + target, where + ": "
                        + DialogLink.missingScreenReason(target) + " That button was dropped.");
                return null;
            }
            return ActionButton.builder(btn.label())
                    .width(btn.width())
                    .action(DialogAction.customClick(
                            // The continuation is handed to the nested screen, not
                            // run here: running both would advance the post-join
                            // queue twice.
                            dismissAwareCallback(screen, uuid, (r, a, completion) -> {
                                try {
                                    if (btn.sound() != null && a instanceof Player p) Dialoglib.playSound(p, btn.sound());
                                    sink.open(target, menu, afterDismiss);
                                } finally {
                                    completion.run();
                                }
                            }, latchOrNull, null),
                            ClickCallback.Options.builder().build()))
                    .build();
        }
        return switch (btn.action()) {
            case OPEN_URL -> ActionButton.builder(btn.label())
                    .width(btn.width())
                    .action(DialogAction.staticAction(
                            net.kyori.adventure.text.event.ClickEvent.openUrl(value)))
                    .build();
            case COPY -> ActionButton.builder(btn.label())
                    .width(btn.width())
                    .action(DialogAction.staticAction(
                            net.kyori.adventure.text.event.ClickEvent.copyToClipboard(value)))
                    .build();
            case COMMAND -> ActionButton.builder(btn.label())
                    .width(btn.width())
                    .action(DialogAction.customClick(
                            dismissAwareCallback(screen, uuid, (r, a, completion) -> {
                                if (btn.sound() != null && a instanceof Player p) Dialoglib.playSound(p, btn.sound());
                                if (!(a instanceof Player p) || value.isBlank()) {
                                    completion.run();
                                    return;
                                }
                                String command = value.startsWith("/") ? value.substring(1) : value;
                                boolean scheduled = Util.runOnMain(p, () -> {
                                    try {
                                        if (p.isOnline()) p.performCommand(command);
                                    } finally {
                                        completion.run();
                                    }
                                });
                                if (!scheduled) completion.run();
                            }, latchOrNull, afterDismiss),
                            ClickCallback.Options.builder().build()))
                    .build();
            case CONSOLE -> ActionButton.builder(btn.label())
                    .width(btn.width())
                    .action(DialogAction.customClick(
                            dismissAwareCallback(screen, uuid, (r, a, completion) -> {
                                if (btn.sound() != null && a instanceof Player p) Dialoglib.playSound(p, btn.sound());
                                if (value.isBlank()) {
                                    completion.run();
                                    return;
                                }
                                String command = value.startsWith("/") ? value.substring(1) : value;
                                boolean scheduled = Util.runGlobal(() -> {
                                    try {
                                        AuthMeBia plugin = AuthMeBia.get();
                                        if (plugin != null) plugin.getServer().dispatchCommand(
                                                plugin.getServer().getConsoleSender(), command);
                                    } finally {
                                        completion.run();
                                    }
                                });
                                if (!scheduled) completion.run();
                            }, latchOrNull, afterDismiss),
                            ClickCallback.Options.builder().build()))
                    .build();
            case CLOSE -> ActionButton.builder(btn.label())
                    .width(btn.width())
                    .action(DialogAction.customClick(
                            dismissAwareCallback(screen, uuid, (r, a, completion) -> {
                                try {
                                    if (btn.sound() != null && a instanceof Player p) Dialoglib.playSound(p, btn.sound());
                                } finally {
                                    completion.run();
                                }
                            }, latchOrNull, afterDismiss),
                            ClickCallback.Options.builder().build()))
                    .build();
            case OPEN_SCREEN, OPEN_MENU -> null;
        };
    }
}
