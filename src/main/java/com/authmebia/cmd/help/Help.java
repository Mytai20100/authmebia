package com.authmebia.cmd.help;

import net.kyori.adventure.text.minimessage.MiniMessage;

public final class Help {

    private Help() {}

    public static void execute(org.bukkit.command.CommandSender sender) {
        StringBuilder sb = new StringBuilder();
        if (sender.hasPermission("bia.admin.reload")) {
            sb.append(line("/bia reload | /bia rl", "Reload config"));
        }
        sb.append(line("/bia info", "Plugin info"));
        if (sender.isOp() || sender.hasPermission("authmebia.bypass")) {
            sb.append(line("/bia add <player>", "Add a player to the dialog bypass list"));
            sb.append(line("/bia rm <player>", "Remove a player from the dialog bypass list"));
        }
        if (sender.isOp() || sender.hasPermission("bia.admin.recover")) {
            sb.append(line("/bia recover <player>", "Force a password reset on the player's next login"));
        }
        if (sender.hasPermission("authmebia.look")) {
            sb.append(line("/bia look <ip|player>", "Show IP or player information"));
        }
        if (sender.hasPermission("authmebia.settings")) {
            sb.append(line("/bia settings", "Edit common settings in a dialog"));
        }
        if (sender.hasPermission("authmebia.config")) {
            sb.append(line("/bia config", "Edit config.yml in a dialog"));
        }
        if (sender.hasPermission("authmebia.titles")) {
            sb.append(line("/bia titles <title> <player> show [seconds]",
                    "Preview a custom title for an online player"));
        }
        if (sender.hasPermission("bia.admin.debug")) {
            sb.append(line("/bia debug <feature> <value>", "Test a feature"));
            sb.append(note("  Features: captcha, email, register, login, recover, rule, discord"));
            sb.append(note("  Use 'show' with captcha/email to preview the dialog GUI"));
            sb.append(note("  Discord: /bia debug discord <register_first|register> sends a test webhook"));
        }
        if (sender.hasPermission("bia.admin.notifier")) {
            sb.append(line("/bia notifier <toast> <player> show [seconds]", "Preview a custom toast notification"));
        }
        if (sender.hasPermission("bia.admin.screen")) {
            sb.append(line("/bia screen <id> [player]", "Show a custom screen to a player"));
            sb.append(line("/bia screen reset <player>", "Reset every screen's \"closed forever\" checkbox for a player"));
            sb.append(line("/bia screen reset <player> <id>", "Reset just one screen's \"closed forever\" checkbox for a player"));
        }
        sb.append(line("/bia help", "Show this help", false));

        sender.sendMessage(MiniMessage.miniMessage().deserialize(sb.toString()));
    }

    private static String line(String command, String description) {
        return line(command, description, true);
    }

    private static String line(String command, String description, boolean newline) {
        return "<blue>" + escape(command) + "</blue>  <gray>- " + escape(description) + "</gray>"
                + (newline ? "\n" : "");
    }

    private static String note(String text) {
        return "<gray>" + escape(text) + "</gray>\n";
    }

    private static String escape(String s) {
        return s.replace("<", "\\<");
    }
}
