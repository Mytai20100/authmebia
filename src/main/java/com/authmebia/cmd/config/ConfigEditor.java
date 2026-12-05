package com.authmebia.cmd.config;

import com.authmebia.AuthMeBia;
import com.authmebia.cmd.reload.Reload;
import com.authmebia.dialog.Dialoglib;
import com.authmebia.dialog.util.IconSpec;
import com.authmebia.dialog.util.Util;
import com.authmebia.service.ConfigFile;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ConfigEditor {

    private static final ClickCallback.Options OPTIONS = ClickCallback.Options.builder()
            .lifetime(Duration.ofMinutes(10)).build();
    private static final int TEXT_INPUT_WIDTH = 500;
    private static final int TEXT_INPUT_HEIGHT = 100;
    private static final String[] COMMAND_SECTIONS = {"custom_screens", "custom_menus"};

    /**
     * Buttons per page. The picker lays buttons out in two columns, so eight
     * entries make four rows; the navigation row is added on top of that.
     */
    private static final int PAGE_SIZE = 8;

    /**
     * A section with more direct children than this is drilled into instead of
     * being shown as one text box on first open. Small sections (a handful of
     * keys) are faster to read whole, so they are not split. The child picker
     * always offers "Edit whole section", so drilling costs nothing.
     */
    private static final int DRILL_THRESHOLD = 6;

    private ConfigEditor() {}

    public static void execute(CommandSender sender, AuthMeBia plugin) {
        try {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(plugin.lang().component("command.player_only",
                        "This command must be run by a player.", Map.of()));
                return;
            }
            if (!player.hasPermission("authmebia.config")) {
                sender.sendMessage(plugin.lang().component("command.no_permission",
                        "You do not have permission to do that.", Map.of()));
                return;
            }
            ConfigFile configFile = new ConfigFile(plugin);
            runAsync(plugin, () -> {
                try {
                    ConfigFile.Snapshot snapshot = configFile.read();
                    ConfigFile.Validation validation = configFile.validate(snapshot.text());
                    Component error = validation.valid() ? null : error(plugin, validation);
                    Util.runOnMain(player, () -> {
                        try {
                            openEditor(plugin, player, configFile, snapshot, error);
                        } catch (Throwable t) {
                            plugin.getLogger().warning("Config editor open failed: " + t.getMessage());
                        }
                    });
                } catch (Throwable t) {
                    plugin.getLogger().warning("Config editor read failed: " + t.getMessage());
                    fail(plugin, player, "config_editor.read_failed",
                            "Could not read config.yml.", Map.of());
                }
            });
        } catch (Throwable t) {
            plugin.getLogger().warning("Config editor command failed: " + t.getMessage());
        }
    }

    private static void openEditor(AuthMeBia plugin, Player player, ConfigFile configFile,
                                   ConfigFile.Snapshot snapshot, Component error) {
        if (ConfigFile.estimatePayload(snapshot.text()) > ConfigFile.SAFE_PAYLOAD_BYTES) {
            openPicker(plugin, player, configFile, snapshot, 0, error);
        } else {
            openFull(plugin, player, configFile, snapshot, error);
        }
    }

    private static void openFull(AuthMeBia plugin, Player player, ConfigFile configFile,
                                 ConfigFile.Snapshot snapshot, Component error) {
        int maxLength = maxLength(snapshot.text());
        Component body = body(plugin, "config_editor.full_instructions",
                "Edit config.yml below. Save and exit validates the whole file.", error);
        Component label = plugin.lang().component("config_editor.input_label", "config.yml", Map.of());
        DialogInput input = DialogInput.text("content", TEXT_INPUT_WIDTH, label, true, snapshot.text(),
                maxLength, TextDialogInput.MultilineOptions.create(null, TEXT_INPUT_HEIGHT));

        DialogActionCallback saveAction = (DialogResponseView response, Audience audience) -> {
            try {
                if (!(audience instanceof Player p) || !p.isOnline()) return;
                if (!p.hasPermission("authmebia.config")) {
                    p.sendMessage(plugin.lang().component("command.no_permission",
                            "You do not have permission to do that.", Map.of()));
                    return;
                }
                String edited = response.getText("content");
                if (edited == null) {
                    openFull(plugin, p, configFile, snapshot,
                            plugin.lang().component("config_editor.invalid_input",
                                    "The editor returned no text.", Map.of()));
                    return;
                }
                if (ConfigFile.estimatePayload(edited) > ConfigFile.SAFE_PAYLOAD_BYTES) {
                    openPicker(plugin, p, configFile,
                            new ConfigFile.Snapshot(edited, snapshot.eol(), snapshot.hash()),
                            0,
                            plugin.lang().component("config_editor.too_large",
                                    "The file is too large for one dialog. Choose a section to edit.",
                                    Map.of()));
                    return;
                }
                ConfigFile.Validation validation = configFile.validate(edited);
                if (!validation.valid()) {
                    openFull(plugin, p, configFile,
                            new ConfigFile.Snapshot(edited, snapshot.eol(), snapshot.hash()),
                            error(plugin, validation));
                    return;
                }
                save(plugin, p, configFile, snapshot, edited, List.of());
            } catch (Throwable t) {
                plugin.getLogger().warning("Config editor save callback failed: " + t.getMessage());
            }
        };

        showEditor(plugin, player, body, input, saveAction);
    }

    /**
     * Shows one page of the top-level sections of the file, with previous/next
     * buttons. Paging keeps the button list bounded no matter how many sections
     * the file has.
     */
    private static void openPicker(AuthMeBia plugin, Player player, ConfigFile configFile,
                                   ConfigFile.Snapshot snapshot, int page, Component error) {
        String container = snapshot.text();
        List<ConfigFile.Block> blocks = configFile.blocks(container);
        int pages = Math.max(1, (blocks.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int current = Math.max(0, Math.min(page, pages - 1));
        int from = current * PAGE_SIZE;
        int to = Math.min(blocks.size(), from + PAGE_SIZE);

        List<ActionButton> buttons = new ArrayList<>();
        for (ConfigFile.Block block : blocks.subList(from, to)) {
            Component label = withIcon(plugin, "config_section",
                    plugin.lang().component("config_editor.section_button",
                            "{key}", Map.of("key", block.key())));
            buttons.add(ActionButton.builder(label).width(200)
                    .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                        try {
                            if (!(audience instanceof Player p) || !p.isOnline()) return;
                            if (!p.hasPermission("authmebia.config")) {
                                p.sendMessage(plugin.lang().component("command.no_permission",
                                        "You do not have permission to do that.", Map.of()));
                                return;
                            }
                            openBlock(plugin, p, configFile, snapshot,
                                    append(List.of(), block, container), 0, null);
                        } catch (Throwable t) {
                            plugin.getLogger().warning("Config section open failed: " + t.getMessage());
                        }
                    }, OPTIONS)).build());
        }
        if (current > 0) {
            buttons.add(navButton(plugin, null, "config_editor.prev_page", "<- Prev",
                    (p, a) -> openPicker(plugin, p, configFile, snapshot, current - 1, null)));
        }
        if (current + 1 < pages) {
            buttons.add(navButton(plugin, null, "config_editor.next_page", "Next ->",
                    (p, a) -> openPicker(plugin, p, configFile, snapshot, current + 1, null)));
        }
        buttons.add(ActionButton.builder(withIcon(plugin, "ui_exit",
                        plugin.lang().component("config_editor.exit", "Exit", Map.of()))).width(200)
                .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                }, OPTIONS)).build());

        Component title = plugin.lang().component("config_editor.section_title",
                "bia config - choose a section", Map.of());
        Component body = body(plugin, "config_editor.section_instructions",
                "Choose a section to edit.", error).append(Component.newline())
                .append(plugin.lang().component("config_editor.page_label",
                        "Page {page}/{pages}", Map.of("page", Integer.toString(current + 1),
                                "pages", Integer.toString(pages))));
        Component finalBody = body;
        player.showDialog(Dialog.create(d -> d.empty()
                .base(Dialoglib.buildBase(title, finalBody, true, List.of()))
                .type(DialogType.multiAction(buttons, null, 2))));
    }

    /**
     * Opens one section: a whole text box when it is small, or its own list of
     * children when it is large or holds many keys (that is what makes
     * {@code dialog -> register / login} reachable).
     */
    private static void openBlock(AuthMeBia plugin, Player player, ConfigFile configFile,
                                  ConfigFile.Snapshot snapshot, List<Crumb> chain, int page,
                                  Component error) {
        ConfigFile.Block block = chain.get(chain.size() - 1).block();
        String sectionText = block.text();
        List<ConfigFile.Block> children = configFile.childBlocks(sectionText);
        boolean tooLarge = ConfigFile.estimatePayload(sectionText) > ConfigFile.SAFE_PAYLOAD_BYTES;
        if (!children.isEmpty() && (tooLarge || children.size() > DRILL_THRESHOLD)) {
            openChildPicker(plugin, player, configFile, snapshot, chain, page, error);
            return;
        }
        if (tooLarge) {
            // A single key cannot be split any further, so report on the level
            // above instead of opening an editor that cannot accept the text.
            Component tooLargeMessage = plugin.lang().component("config_editor.too_large",
                    "The section is too large for one dialog. Choose a smaller section.",
                    Map.of());
            List<Crumb> parent = chain.subList(0, chain.size() - 1);
            if (parent.isEmpty()) {
                openPicker(plugin, player, configFile, snapshot, 0, tooLargeMessage);
            } else {
                openChildPicker(plugin, player, configFile, snapshot, parent, 0, tooLargeMessage);
            }
            return;
        }
        openSection(plugin, player, configFile, snapshot, chain, sectionText, error);
    }

    private static void openChildPicker(AuthMeBia plugin, Player player, ConfigFile configFile,
                                        ConfigFile.Snapshot snapshot, List<Crumb> chain, int page,
                                        Component error) {
        String sectionText = containerText(snapshot, chain);
        List<ConfigFile.Block> children = configFile.childBlocks(sectionText);
        int pages = Math.max(1, (children.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int current = Math.max(0, Math.min(page, pages - 1));
        int from = current * PAGE_SIZE;
        int to = Math.min(children.size(), from + PAGE_SIZE);

        List<ActionButton> buttons = new ArrayList<>();
        for (ConfigFile.Block child : children.subList(from, to)) {
            Component label = withIcon(plugin, "config_section",
                    plugin.lang().component("config_editor.key_button",
                            "{key}", Map.of("key", child.key())));
            buttons.add(ActionButton.builder(label).width(200)
                    .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                        try {
                            if (!(audience instanceof Player p) || !p.isOnline()) return;
                            if (!p.hasPermission("authmebia.config")) {
                                p.sendMessage(plugin.lang().component("command.no_permission",
                                        "You do not have permission to do that.", Map.of()));
                                return;
                            }
                            openBlock(plugin, p, configFile, snapshot,
                                    append(chain, child, sectionText), 0, null);
                        } catch (Throwable t) {
                            plugin.getLogger().warning("Config key open failed: " + t.getMessage());
                        }
                    }, OPTIONS)).build());
        }
        if (current > 0) {
            buttons.add(navButton(plugin, null, "config_editor.prev_page", "<- Prev",
                    (p, a) -> openChildPicker(plugin, p, configFile, snapshot, chain, current - 1, null)));
        }
        if (current + 1 < pages) {
            buttons.add(navButton(plugin, null, "config_editor.next_page", "Next ->",
                    (p, a) -> openChildPicker(plugin, p, configFile, snapshot, chain, current + 1, null)));
        }
        buttons.add(navButton(plugin, "ui_back", "config_editor.up", "Up",
                (p, a) -> {
                    List<Crumb> parent = chain.subList(0, chain.size() - 1);
                    if (parent.isEmpty()) {
                        // Back to the page the section came from, not page one.
                        int topPage = 0;
                        List<ConfigFile.Block> top = configFile.blocks(snapshot.text());
                        for (int i = 0; i < top.size(); i++) {
                            if (top.get(i).key().equals(chain.get(0).block().key())) {
                                topPage = i / PAGE_SIZE;
                                break;
                            }
                        }
                        openPicker(plugin, p, configFile, snapshot, topPage, null);
                    } else {
                        // Go back through openBlock so a small parent opens as a
                        // text box again instead of a key list it never had.
                        openBlock(plugin, p, configFile, snapshot, parent, 0, null);
                    }
                }));
        if (ConfigFile.estimatePayload(sectionText) <= ConfigFile.SAFE_PAYLOAD_BYTES) {
            buttons.add(ActionButton.builder(withIcon(plugin, "ui_save",
                            plugin.lang().component("config_editor.edit_whole", "Edit whole section", Map.of())))
                    .width(200)
                    .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                        try {
                            if (!(audience instanceof Player p) || !p.isOnline()) return;
                            if (!p.hasPermission("authmebia.config")) return;
                            openSection(plugin, p, configFile, snapshot, chain, sectionText, null);
                        } catch (Throwable t) {
                            plugin.getLogger().warning("Config section open failed: " + t.getMessage());
                        }
                    }, OPTIONS)).build());
        }
        buttons.add(ActionButton.builder(withIcon(plugin, "ui_exit",
                        plugin.lang().component("config_editor.exit", "Exit", Map.of()))).width(200)
                .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                }, OPTIONS)).build());

        Component title = plugin.lang().component("config_editor.section_title",
                "bia config - choose a section", Map.of());
        Component body = body(plugin, "config_editor.child_instructions",
                "Choose a key to edit, or edit the whole section.", error)
                .append(Component.newline())
                .append(plugin.lang().component("config_editor.path_label",
                        "Editing: {path}", Map.of("path", pathOf(chain))))
                .append(Component.newline())
                .append(plugin.lang().component("config_editor.page_label",
                        "Page {page}/{pages}", Map.of("page", Integer.toString(current + 1),
                                "pages", Integer.toString(pages))));
        Component finalBody = body;
        player.showDialog(Dialog.create(d -> d.empty()
                .base(Dialoglib.buildBase(title, finalBody, true, List.of()))
                .type(DialogType.multiAction(buttons, null, 2))));
    }

    private static void openSection(AuthMeBia plugin, Player player, ConfigFile configFile,
                                    ConfigFile.Snapshot snapshot, List<Crumb> chain,
                                    String sectionText, Component error) {
        int maxLength = maxLength(sectionText);
        Component body = body(plugin, "config_editor.section_instructions",
                "Edit this section below. Save and exit validates the whole file.", error);
        Component label = plugin.lang().component("config_editor.section_label",
                "{key}", Map.of("key", pathOf(chain)));
        DialogInput input = DialogInput.text("content", TEXT_INPUT_WIDTH, label, true, sectionText,
                maxLength, TextDialogInput.MultilineOptions.create(null, TEXT_INPUT_HEIGHT));

        DialogActionCallback saveAction = (DialogResponseView response, Audience audience) -> {
            try {
                if (!(audience instanceof Player p) || !p.isOnline()) return;
                if (!p.hasPermission("authmebia.config")) {
                    p.sendMessage(plugin.lang().component("command.no_permission",
                            "You do not have permission to do that.", Map.of()));
                    return;
                }
                String edited = response.getText("content");
                if (edited == null) {
                    openSection(plugin, p, configFile, snapshot, chain, sectionText,
                            plugin.lang().component("config_editor.invalid_input",
                                    "The editor returned no text.", Map.of()));
                    return;
                }
                if (ConfigFile.estimatePayload(edited) > ConfigFile.SAFE_PAYLOAD_BYTES) {
                    openBlock(plugin, p, configFile, snapshot, chain, 0,
                            plugin.lang().component("config_editor.too_large",
                                    "The section is too large for one dialog.", Map.of()));
                    return;
                }
                String full = rebuild(configFile, chain, edited);
                ConfigFile.Validation validation = configFile.validate(full);
                if (!validation.valid()) {
                    // The edited text is only validated inside the whole file, so
                    // report the error against the edited block to keep the line
                    // number meaningful for the text the player just typed.
                    openSection(plugin, p, configFile, snapshot, chain, edited,
                            error(plugin, localize(validation, chain, edited)));
                    return;
                }
                save(plugin, p, configFile, snapshot, full, chain);
            } catch (Throwable t) {
                plugin.getLogger().warning("Config section save callback failed: " + t.getMessage());
            }
        };

        showEditor(plugin, player, body, input, saveAction);
    }

    /**
     * Rewrites a validation error whose line number is absolute (relative to
     * the whole file) so it is relative to the text box the player is editing.
     * A parser error reports the line where it gave up, which for an unclosed
     * construct is the line after the edited text, so the result is clamped to
     * the last line that is actually in the box.
     */
    private static ConfigFile.Validation localize(ConfigFile.Validation validation, List<Crumb> chain,
                                                  String editedText) {
        if (chain.isEmpty() || validation.line() <= 0) return validation;
        int start = chain.get(chain.size() - 1).absoluteStart();
        int lines = editedText.split("\n", -1).length;
        int relative = Math.max(1, Math.min(lines,
                validation.line() - start + 1));
        return new ConfigFile.Validation(false, validation.reason(), relative, validation.snippet());
    }

    private static void save(AuthMeBia plugin, Player player, ConfigFile configFile,
                             ConfigFile.Snapshot snapshot, String text, List<Crumb> chain) {
        if (!mayEditCommandSections(player, snapshot.text(), text)) {
            Util.runOnMain(player, () -> {
                if (!player.isOnline()) return;
                player.sendMessage(plugin.lang().component("config_editor.command_section_denied",
                        "<red>Changing custom_screens or custom_menus requires the "
                                + "authmebia.config.commands permission.</red>", Map.of()));
                reopen(plugin, player, configFile, snapshot, chain, null);
            });
            return;
        }
        runAsync(plugin, () -> {
            try {
                configFile.writeAtomic(text, snapshot.hash());
                Util.runOnMain(player, () -> {
                    try {
                        boolean reloaded = true;
                        try {
                            Reload.reload(plugin);
                        } catch (Throwable t) {
                            reloaded = false;
                            plugin.getLogger().warning(
                                    "Reload after config save failed: " + t.getMessage());
                        }
                        if (player.isOnline()) {
                            String messageKey = reloaded
                                    ? "config_editor.saved_reloaded"
                                    : "config_editor.saved_reload_failed";
                            String fallback = reloaded
                                    ? "config.yml saved and reloaded."
                                    : "config.yml saved, but the reload failed. Check the console.";
                            player.sendMessage(plugin.lang().component(messageKey, fallback, Map.of()));
                        }
                    } catch (Throwable t) {
                        plugin.getLogger().warning("Config editor confirmation failed: " + t.getMessage());
                    }
                });
            } catch (ConfigFile.ConfigException e) {
                Util.runOnMain(player, () -> {
                    try {
                        if (!player.isOnline()) return;
                        if (ConfigFile.KIND_CHANGED.equals(e.kind())) {
                            player.sendMessage(plugin.lang().component("config_editor.changed_on_disk",
                                    "config.yml changed on disk. Reopen /bia config.", Map.of()));
                        } else {
                            Component detail = error(plugin, new ConfigFile.Validation(false,
                                    e.getMessage(), e.line(), e.snippet()));
                            reopen(plugin, player, configFile, snapshot, chain, detail);
                        }
                    } catch (Throwable t) {
                        plugin.getLogger().warning("Config editor error reply failed: " + t.getMessage());
                    }
                });
            } catch (Throwable t) {
                plugin.getLogger().warning("Config editor write failed: " + t.getMessage());
                fail(plugin, player, "config_editor.write_failed",
                        "Could not save config.yml.", Map.of());
            }
        });
    }

    /**
     * Rebuilds the whole file from an edited block by replacing it inside each
     * of its parents, outermost last.
     */
    private static String rebuild(ConfigFile configFile, List<Crumb> chain, String edited) {
        String text = edited;
        for (int i = chain.size() - 1; i >= 0; i--) {
            Crumb crumb = chain.get(i);
            text = configFile.reassemble(crumb.parentText(), crumb.block(), text);
        }
        return text;
    }

    /**
     * Reopens the editor where the player was before saving, showing an error
     * if one was reported: the whole file when the edit was made there, the key
     * list when the section was drilled into, or the text box otherwise.
     */
    private static void reopen(AuthMeBia plugin, Player player, ConfigFile configFile,
                               ConfigFile.Snapshot snapshot, List<Crumb> chain, Component error) {
        if (!chain.isEmpty()) {
            openBlock(plugin, player, configFile, snapshot, chain, 0, error);
            return;
        }
        if (ConfigFile.estimatePayload(snapshot.text()) > ConfigFile.SAFE_PAYLOAD_BYTES) {
            openPicker(plugin, player, configFile, snapshot, 0, error);
        } else {
            openFull(plugin, player, configFile, snapshot, error);
        }
    }

    private static String containerText(ConfigFile.Snapshot snapshot, List<Crumb> chain) {
        if (chain.isEmpty()) return snapshot.text();
        return chain.get(chain.size() - 1).block().text();
    }

    private static List<Crumb> append(List<Crumb> chain, ConfigFile.Block block, String parentText) {
        int parentStart = chain.isEmpty() ? 1 : chain.get(chain.size() - 1).absoluteStart();
        int absoluteStart = parentStart + block.startLine() - 1;
        List<Crumb> result = new ArrayList<>(chain);
        result.add(new Crumb(block, parentText, absoluteStart));
        return result;
    }

    private static String pathOf(List<Crumb> chain) {
        StringBuilder builder = new StringBuilder();
        for (Crumb crumb : chain) {
            if (builder.length() > 0) builder.append('.');
            builder.append(crumb.block().key());
        }
        return builder.toString();
    }

    private interface Nav {

        void run(Player player, Audience audience);
    }

    private static ActionButton navButton(AuthMeBia plugin, String icon, String key, String fallback,
                                          Nav nav) {
        Component label = withIcon(plugin, icon,
                plugin.lang().component(key, fallback, Map.of()));
        return ActionButton.builder(label).width(200)
                .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                    try {
                        if (!(audience instanceof Player p) || !p.isOnline()) return;
                        if (!p.hasPermission("authmebia.config")) return;
                        nav.run(p, audience);
                    } catch (Throwable t) {
                        plugin.getLogger().warning("Config navigation failed: " + t.getMessage());
                    }
                }, OPTIONS)).build();
    }

    /**
     * {@code custom_screens} and {@code custom_menus} can carry buttons that
     * run commands. Letting {@code authmebia.config} change them would turn a
     * "config editor" into console access, so the change is refused unless the
     * player also holds the dedicated permission.
     */
    private static boolean mayEditCommandSections(Player player, String before, String after) {
        if (player.hasPermission("authmebia.config.commands")) return true;
        for (String key : COMMAND_SECTIONS) {
            if (!sectionText(before, key).equals(sectionText(after, key))) return false;
        }
        return true;
    }

    private static String sectionText(String text, String key) {
        try {
            org.bukkit.configuration.file.YamlConfiguration yaml =
                    new org.bukkit.configuration.file.YamlConfiguration();
            yaml.loadFromString(text.replace("\r\n", "\n").replace('\r', '\n'));
            Object value = yaml.get(key);
            return value == null ? "" : value.toString();
        } catch (Throwable t) {
            // Unreadable YAML is rejected by validation before saving; treat it
            // as changed so this check never waves an edit through.
            return "\u0000unreadable";
        }
    }

    private static void showEditor(AuthMeBia plugin, Player player, Component body,
                                   DialogInput input, DialogActionCallback saveAction) {
        Component title = plugin.lang().component("config_editor.title", "bia config", Map.of());
        Component saveLabel = withIcon(plugin, "ui_save",
                plugin.lang().component("config_editor.save_exit", "Save & exit", Map.of()));
        Component exitLabel = withIcon(plugin, "ui_exit",
                plugin.lang().component("config_editor.exit", "Exit", Map.of()));
        ActionButton save = ActionButton.builder(saveLabel).width(200)
                .action(DialogAction.customClick(saveAction, OPTIONS)).build();
        ActionButton exit = ActionButton.builder(exitLabel).width(200)
                .action(DialogAction.customClick((DialogResponseView response, Audience audience) -> {
                }, OPTIONS)).build();
        player.showDialog(Dialog.create(d -> d.empty()
                .base(Dialoglib.buildBase(title, body, true, List.of(input)))
                .type(DialogType.multiAction(List.of(save, exit), null, 2))));
    }

    private static Component withIcon(AuthMeBia plugin, String iconName, Component label) {
        try {
            IconSpec spec = plugin.cfg().icon(iconName);
            if (spec == null) return label;
            Component icon = spec.toInlineComponent(null);
            if (icon == null) return label;
            return icon.append(Component.space()).append(label);
        } catch (Throwable t) {
            return label;
        }
    }

    private static Component body(AuthMeBia plugin, String key, String fallback, Component error) {
        Component body = plugin.lang().component(key, fallback, Map.of());
        if (error != null) {
            body = body.append(Component.newline()).append(error);
        }
        return body;
    }

    private static Component error(AuthMeBia plugin, ConfigFile.Validation validation) {
        String line = validation.line() > 0
                ? Integer.toString(validation.line())
                : plugin.lang().plain("config_editor.unknown_line", "unknown", Map.of());
        String reason = validation.reason() == null || validation.reason().isBlank()
                ? plugin.lang().plain("config_editor.unknown_reason", "invalid YAML", Map.of())
                : validation.reason();
        return plugin.lang().component("config_editor.validation_error",
                "<red>Line {line}: {reason}</red>", Map.of("line", line, "reason", reason));
    }

    private static int maxLength(String text) {
        long desired = (long) text.length() + 1024L;
        return (int) Math.min(ConfigFile.SAFE_PAYLOAD_BYTES, Math.max(2048L, desired));
    }

    private static void fail(AuthMeBia plugin, Player player, String key, String fallback,
                             Map<String, String> values) {
        Util.runOnMain(player, () -> {
            try {
                if (player.isOnline()) {
                    player.sendMessage(plugin.lang().component(key, fallback, values));
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("Config editor reply failed: " + t.getMessage());
            }
        });
    }

    private static void runAsync(AuthMeBia plugin, Runnable task) {
        plugin.scheduler().runAsync(task);
    }

    /**
     * One step of the drill-down path: the block being opened, the text it
     * lives in, and its absolute (whole-file) start line.
     */
    private record Crumb(ConfigFile.Block block, String parentText, int absoluteStart) {}
}
