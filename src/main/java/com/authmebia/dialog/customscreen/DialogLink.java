package com.authmebia.dialog.customscreen;

import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import com.authmebia.dialog.shared.DialogTags;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;

import java.util.List;
import java.util.Map;

/**
 * Resolves the dialogs that a {@code <custom_screen:id>} / {@code
 * <custom_menu:id>} button tag can point at.
 *
 * <p>Screens are re-read from config.yml every time they are shown, so they
 * always reflect {@code /bia reload}. Menus live in the dialog registry, which
 * is populated once during startup, so a menu added later can never be opened
 * until the server restarts; the warnings say so instead of leaving a button
 * that silently does nothing.</p>
 */
@SuppressWarnings("UnstableApiUsage")
public final class DialogLink {

    /**
     * custom_menus are registered by {@code CustomMenuRegistrar} under this
     * namespace; keep the two in sync.
     */
    private static final String MENU_NAMESPACE = "authmebia";

    private DialogLink() {}

    /**
     * @return the registered menu dialog, or {@code null} when it is missing
     *         (disabled, failed to register, or added after the last restart)
     */
    public static Dialog registeredMenu(String id) {
        if (id == null || id.isBlank()) return null;
        try {
            Key key = Key.key(MENU_NAMESPACE, com.authmebia.dialog.custommenu.CustomMenu.normalizeId(id));
            return RegistryAccess.registryAccess()
                    .getRegistry(RegistryKey.DIALOG)
                    .get(key);
        } catch (Throwable t) {
            return null;
        }
    }

    public static String missingScreenReason(String id) {
        Cfg cfg = cfg();
        if (cfg != null && cfg.screenConfigured(id)) {
            return "custom_screens entry '" + id + "' exists but is disabled, so it cannot be opened.";
        }
        return "there is no custom_screens entry with id '" + id + "'.";
    }

    public static String missingMenuReason(String id) {
        Cfg cfg = cfg();
        if (cfg != null && cfg.menuConfigured(id)) {
            return "custom_menus entry '" + id + "' exists in config.yml but is not in this server's"
                    + " dialog registry. Either it is disabled, or it was added/changed after the"
                    + " server started: menus are registered once at startup, so /bia reload cannot"
                    + " add one — restart the server.";
        }
        return "there is no custom_menus entry with id '" + id + "'.";
    }

    private static Cfg cfg() {
        AuthMeBia plugin = AuthMeBia.get();
        return plugin == null ? null : plugin.cfg();
    }

    /**
     * Checks every {@code custom_screens} button tag once, so a broken reference
     * is reported right after loading/reloading the config instead of only when
     * the affected screen happens to be shown. The rendering code repeats the
     * same checks and drops the button; this is purely the early warning.
     */
    public static void validateReferences(Cfg cfg) {
        if (cfg == null) return;
        List<CustomScreen> screens;
        try {
            screens = cfg.customScreens();
        } catch (Throwable t) {
            // Parsing happens later in the normal flow; a broken MiniMessage tag
            // must not take the startup/reload path down with it.
            return;
        }
        // On a server without the dialog registry the menus can never exist;
        // warnIfCustomMenusUnsupported already says so once, so do not repeat it
        // per button (and never report a menu as "missing" when the whole
        // registry is unavailable).
        boolean menusSupported =
                com.authmebia.dialog.custommenu.MenuRegistryState.dialogApiPresent();
        for (CustomScreen screen : screens) {
            for (CustomScreen.Button button : screen.buttons()) {
                if (button.action() != CustomScreen.Button.Action.OPEN_SCREEN
                        && button.action() != CustomScreen.Button.Action.OPEN_MENU) {
                    continue;
                }
                boolean menu = button.action() == CustomScreen.Button.Action.OPEN_MENU;
                String target = button.target();
                String where = "custom_screens entry '" + screen.id() + "'";
                if (target.isEmpty()) {
                    DialogTags.warnOnce("empty:" + screen.id() + ":" + button.value(),
                            where + " has a button with an empty "
                                    + (menu ? CustomScreen.MENU_TAG : CustomScreen.SCREEN_TAG)
                                    + "...> target; that button was dropped.");
                } else if (target.equalsIgnoreCase(screen.id())) {
                    DialogTags.warnOnce("self:" + screen.id(),
                            where + " has a button that opens itself (" + target + "); that button was dropped.");
                } else if (menu) {
                    if (menusSupported && registeredMenu(target) == null) {
                        DialogTags.warnOnce("menu:" + target,
                                where + ": " + missingMenuReason(target) + " That button was dropped.");
                    } else if (menusSupported && screen.trigger() == CustomScreen.Trigger.PREJOIN) {
                        // Deterministic, unlike the post-join sequence case: a
                        // prejoin screen always needs a server callback to end
                        // its blocking step, and a registry menu has none.
                        DialogTags.warnOnce("menu-prejoin:" + target, where + ": "
                                + CustomScreen.MENU_TAG + target + "> cannot be opened during the"
                                + " pre-join flow because a custom_menus dialog does not report when it"
                                + " is closed; that button was dropped. Use a custom_screens entry for"
                                + " pre-join content.");
                    }
                } else {
                    CustomScreen referenced;
                    try {
                        referenced = cfg.customScreen(target);
                    } catch (Throwable t) {
                        return;
                    }
                    if (referenced == null || !referenced.enabled()) {
                        DialogTags.warnOnce("screen:" + target,
                                where + ": " + missingScreenReason(target) + " That button was dropped.");
                    }
                }
            }
        }
        validateMenuLinks(cfg, menusSupported);
    }

    /**
     * The same early warning for {@code custom_menus} buttons. Their targets
     * are resolved on click, so nothing is dropped here; the click handler
     * repeats the check and a broken reference just does nothing.
     */
    private static void validateMenuLinks(Cfg cfg, boolean menusSupported) {
        List<Map<?, ?>> menus;
        try {
            menus = cfg.customMenuButtons();
        } catch (Throwable t) {
            return;
        }
        for (Map<?, ?> menu : menus) {
            Object rawId = menu.get("id");
            String menuId = rawId == null ? "" : rawId.toString().trim();
            if (menuId.isEmpty()) continue;
            if (!(menu.get("buttons") instanceof List<?> list)) continue;
            for (Object entry : list) {
                if (!(entry instanceof Map<?, ?> button)) continue;
                Object rawAction = button.get("action");
                String action = rawAction == null ? "" : rawAction.toString().trim();
                Object rawValue = button.get("value");
                String value = rawValue == null ? "" : rawValue.toString().trim();
                if (value.isEmpty() && action.startsWith("<")) value = action;
                CustomScreen.Button.Action parsed = CustomScreen.Button.Action.parse(action);
                boolean menuTarget = parsed == CustomScreen.Button.Action.OPEN_MENU;
                if (!menuTarget && parsed != CustomScreen.Button.Action.OPEN_SCREEN) continue;
                String target = CustomScreen.targetOf(value, parsed);
                if (target.isEmpty()) continue;
                String where = "custom_menus entry '" + menuId + "'";
                if (menuTarget) {
                    if (menusSupported && registeredMenu(target) == null) {
                        DialogTags.warnOnce("menu-menu:" + menuId + ":" + target,
                                where + ": " + missingMenuReason(target) + " That button does nothing.");
                    }
                    continue;
                }
                CustomScreen referenced;
                try {
                    referenced = cfg.customScreen(target);
                } catch (Throwable t) {
                    continue;
                }
                if (referenced == null || !referenced.enabled()) {
                    DialogTags.warnOnce("menu-screen:" + menuId + ":" + target,
                            where + ": " + missingScreenReason(target) + " That button does nothing.");
                }
            }
        }
    }
}
