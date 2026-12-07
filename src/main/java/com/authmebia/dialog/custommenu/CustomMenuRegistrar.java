package com.authmebia.dialog.custommenu;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.event.RegistryEvents;
import io.papermc.paper.registry.keys.DialogKeys;
import io.papermc.paper.registry.keys.tags.DialogTagKeys;
import io.papermc.paper.registry.tag.TagKey;
import io.papermc.paper.tag.TagEntry;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers {@code custom_menus} entries into the dialog registry during the
 * bootstrap phase, and puts each of them into
 * {@code minecraft:pause_screen_additions} and/or {@code minecraft:quick_actions}.
 *
 * <p>This class is only ever loaded on a server that has the dialog registry
 * (Paper 1.21.7+). The bootstrapper guards the call, so an older server
 * simply skips it and logs a single warning instead of failing to start.</p>
 */
@SuppressWarnings("UnstableApiUsage")
public final class CustomMenuRegistrar {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    /**
     * A menu lives in the pause screen for the whole uptime and its buttons can
     * be clicked any number of times, so the callback must never expire.
     * {@code UNLIMITED_USES} is -1 and a lifetime of {@code Long.MAX_VALUE}
     * nanos never trips the expiry check.
     */
    private static final ClickCallback.Options MENU_CLICK = ClickCallback.Options.builder()
            .uses(ClickCallback.UNLIMITED_USES)
            .lifetime(Duration.ofNanos(Long.MAX_VALUE))
            .build();

    private CustomMenuRegistrar() {}

    /**
     * @return the number of entries that could not be registered
     */
    public static int register(BootstrapContext context, List<CustomMenu> menus, String namespace) {
        Map<TypedKey<Dialog>, CustomMenu> pause = new LinkedHashMap<>();
        Map<TypedKey<Dialog>, CustomMenu> quick = new LinkedHashMap<>();
        Map<TypedKey<Dialog>, DialogBase> bases = new LinkedHashMap<>();
        Map<TypedKey<Dialog>, DialogType> types = new LinkedHashMap<>();
        int skipped = 0;

        for (CustomMenu menu : menus) {
            if (!menu.enabled()) continue;
            Key key;
            try {
                key = Key.key(namespace, menu.id());
            } catch (Throwable t) {
                context.getLogger().warn("custom_menus entry '" + menu.id()
                        + "' is not a valid dialog id and was skipped.");
                skipped++;
                continue;
            }
            TypedKey<Dialog> typedKey = DialogKeys.create(key);
            DialogBase base;
            DialogType type;
            try {
                // Build both before touching the maps: putting the base first
                // and then failing on the type left an entry in `bases` with no
                // matching `types` entry, which made the compose handler
                // register a null dialog type.
                base = buildBase(menu);
                type = buildType(context, menu);
            } catch (Throwable t) {
                context.getLogger().warn("Could not build custom_menus entry '" + menu.id() + "': " + t);
                skipped++;
                continue;
            }
            bases.put(typedKey, base);
            types.put(typedKey, type);
            if (menu.target().pause()) pause.put(typedKey, menu);
            if (menu.target().quickActions()) quick.put(typedKey, menu);
        }

        if (!bases.isEmpty()) {
            // One handler for every menu, and a try/catch inside it: a broken
            // entry must never abort server startup.
            context.getLifecycleManager().registerEventHandler(RegistryEvents.DIALOG.compose(),
                    event -> {
                        for (Map.Entry<TypedKey<Dialog>, DialogBase> entry : bases.entrySet()) {
                            DialogType type = types.get(entry.getKey());
                            if (type == null) {
                                context.getLogger().warn("Skipped custom_menus dialog '"
                                        + entry.getKey().key().asString() + "': no dialog type was built.");
                                continue;
                            }
                            try {
                                event.registry().register(entry.getKey(),
                                        builder -> builder.base(entry.getValue()).type(type));
                            } catch (Throwable t) {
                                context.getLogger().warn("Could not register custom_menus dialog '"
                                        + entry.getKey().key().asString() + "': " + t);
                            }
                        }
                    });
        }

        addToTag(context, DialogTagKeys.PAUSE_SCREEN_ADDITIONS, pause.keySet());
        addToTag(context, DialogTagKeys.QUICK_ACTIONS, quick.keySet());

        return skipped;
    }

    private static void addToTag(BootstrapContext context, TagKey<Dialog> tag,
                                 java.util.Collection<TypedKey<Dialog>> keys) {
        if (keys.isEmpty()) return;
        List<TagEntry<Dialog>> values = new ArrayList<>(keys.size());
        for (TypedKey<Dialog> key : keys) {
            // Not required: a tag entry that cannot be resolved must never stop
            // the server from starting.
            values.add(TagEntry.valueEntry(key, false));
        }
        context.getLifecycleManager().registerEventHandler(
                LifecycleEvents.TAGS.preFlatten(RegistryKey.DIALOG),
                event -> event.registrar().addToTag(tag, values));
    }

    private static DialogBase buildBase(CustomMenu menu) {
        Component title = menu.title() != null ? menu.title() : Component.text("Menu");
        Component external = menu.externalTitle() != null ? menu.externalTitle() : title;
        DialogBase.Builder builder = DialogBase.builder(title)
                .externalTitle(external)
                .canCloseWithEscape(menu.allowClose())
                // Pausing only matters in singleplayer; a server menu should
                // never pause, so it is always off here.
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.CLOSE)
                .inputs(List.of());
        if (menu.content() != null) {
            builder.body(List.of(DialogBody.plainMessage(menu.content())));
        }
        return builder.build();
    }

    private static DialogType buildType(BootstrapContext context, CustomMenu menu) {
        List<ActionButton> buttons = new ArrayList<>();
        List<com.authmebia.dialog.shared.ButtonPosition> positions = new ArrayList<>();
        for (com.authmebia.dialog.customscreen.CustomScreen.Button button : menu.buttons()) {
            int width = button.width() > 0 ? button.width() : menu.buttonWidth();
            Component label = button.label() != null ? button.label() : Component.text("OK");
            boolean tagAction = button.action() == com.authmebia.dialog.customscreen.CustomScreen.Button.Action.OPEN_SCREEN
                    || button.action() == com.authmebia.dialog.customscreen.CustomScreen.Button.Action.OPEN_MENU;
            if (tagAction && blank(button.target())) {
                com.authmebia.dialog.shared.DialogTags.warnOnce("menu-empty:" + menu.id(),
                        "custom_menus entry '" + menu.id() + "': a button has an empty dialog tag"
                                + " target; that button was dropped.");
                continue;
            }
            DialogAction action = switch (button.action()) {
                case OPEN_URL -> blank(button.value()) ? null
                        : DialogAction.staticAction(ClickEvent.openUrl(button.value().trim()));
                case COPY -> blank(button.value()) ? null
                        : DialogAction.staticAction(ClickEvent.copyToClipboard(button.value()));
                // `run_command` is a client-side action, so it runs as the
                // player. `commandTemplate` is NOT usable here: it requires at
                // least one `$(variable)` and throws "No variables in macro"
                // for a plain command. `run_command` must not carry the leading
                // slash.
                case COMMAND -> blank(button.value()) ? null
                        : DialogAction.staticAction(ClickEvent.runCommand(command(button.value())));
                case CONSOLE -> {
                    // Deliberately not supported: a pause-screen button is one
                    // click away for every player, so letting it dispatch
                    // console commands turns any menu edit into console access.
                    context.getLogger().warn("custom_menus entry '" + menu.id()
                            + "': the 'console' button action is not supported in a pause/quick"
                            + " actions menu and that button will do nothing."
                            + " Use 'command' (runs as the player) instead.");
                    yield null;
                }
                // The dialog to open cannot be looked up while this menu is
                // being built: the registry is not populated yet, and a screen
                // needs the clicking player's name for {player}/PlaceholderAPI.
                // A custom click callback runs at click time, so both are
                // available there.
                case OPEN_SCREEN -> DialogAction.customClick(
                        (response, audience) -> openScreen(button.target(), audience, menu), MENU_CLICK);
                case OPEN_MENU -> DialogAction.customClick(
                        (response, audience) -> openMenu(button.target(), audience, menu), MENU_CLICK);
                case CLOSE -> null;
            };
            buttons.add(ActionButton.builder(label).width(width).action(action).build());
            positions.add(button.position());
        }
        if (buttons.isEmpty()) {
            buttons.add(ActionButton.builder(Component.text("OK")).width(menu.buttonWidth())
                    .action(null).build());
        }
        int columns = com.authmebia.dialog.shared.ButtonPosition.columnsFor(positions, 1);
        return DialogType.multiAction(
                com.authmebia.dialog.shared.ButtonPosition.merge(List.of(), buttons, positions, columns), null, columns);
    }

    private static void openScreen(String id, net.kyori.adventure.audience.Audience audience, CustomMenu menu) {
        if (!(audience instanceof Player player) || !player.isOnline()) return;
        // Resolved at click time, so config.yml is re-read and /bia reload
        // applies without rebuilding the registered menu.
        com.authmebia.dialog.customscreen.CustomScreen target =
                com.authmebia.dialog.customscreen.CustomScreen.resolveScreen(id, player.getName());
        if (target == null) {
            com.authmebia.dialog.shared.DialogTags.warnOnce("menu-screen:" + menu.id() + ":" + id,
                    "custom_menus entry '" + menu.id() + "': "
                            + com.authmebia.dialog.customscreen.DialogLink.missingScreenReason(id)
                            + " That button does nothing.");
            return;
        }
        com.authmebia.dialog.customscreen.CustomScreen.showCustomScreen(player, target, player.getName());
    }

    private static void openMenu(String id, net.kyori.adventure.audience.Audience audience, CustomMenu menu) {
        if (!(audience instanceof Player player) || !player.isOnline()) return;
        Dialog registered = com.authmebia.dialog.customscreen.DialogLink.registeredMenu(id);
        if (registered == null) {
            com.authmebia.dialog.shared.DialogTags.warnOnce("menu-menu:" + menu.id() + ":" + id,
                    "custom_menus entry '" + menu.id() + "': "
                            + com.authmebia.dialog.customscreen.DialogLink.missingMenuReason(id)
                            + " That button does nothing.");
            return;
        }
        player.showDialog(registered);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String command(String value) {
        String command = value.trim();
        while (command.startsWith("/")) {
            command = command.substring(1);
        }
        return command;
    }

    /**
     * Reads {@code custom_menus} straight from config.yml, because the plugin
     * itself does not exist yet during the bootstrap phase. PlaceholderAPI and
     * {@code {player}} are therefore not available in a menu's title/content:
     * the dialog is built once at startup, before any player is known.
     */
    public static List<CustomMenu> readMenus(BootstrapContext context, int defaultButtonWidth) {
        YamlConfiguration yaml;
        try {
            File file = new File(context.getDataDirectory().toFile(), "config.yml");
            if (file.exists()) {
                yaml = YamlConfiguration.loadConfiguration(file);
            } else {
                // First start: the plugin writes its default config.yml only
                // after the bootstrap phase, so read the bundled copy instead.
                yaml = bundledConfig(context);
                if (yaml == null) return List.of();
            }
        } catch (Throwable t) {
            context.getLogger().warn("Could not read config.yml for custom_menus: " + t);
            return List.of();
        }

        List<CustomMenu> menus = new ArrayList<>();
        for (Map<?, ?> map : yaml.getMapList("custom_menus")) {
            try {
                CustomMenu menu = CustomMenu.fromMap(map, CustomMenuRegistrar::parse, defaultButtonWidth);
                if (menu != null) menus.add(menu);
            } catch (Throwable t) {
                context.getLogger().warn("Skipping malformed custom_menus entry: " + t);
            }
        }
        return menus;
    }

    /**
     * Reads the config.yml shipped inside the plugin jar. Used on the very
     * first start, before the plugin has written its data folder.
     */
    private static YamlConfiguration bundledConfig(BootstrapContext context) {
        try (java.util.jar.JarFile jar = new java.util.jar.JarFile(context.getPluginSource().toFile())) {
            java.util.jar.JarEntry entry = jar.getJarEntry("config.yml");
            if (entry == null) return null;
            try (java.io.InputStream in = jar.getInputStream(entry)) {
                return YamlConfiguration.loadConfiguration(
                        new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Throwable t) {
            context.getLogger().warn("Could not read the bundled config.yml for custom_menus: " + t);
            return null;
        }
    }

    private static Component parse(String input) {
        if (input == null || input.isBlank()) return null;
        try {
            return MM.deserialize(input);
        } catch (Throwable t) {
            return Component.text(input);
        }
    }
}
