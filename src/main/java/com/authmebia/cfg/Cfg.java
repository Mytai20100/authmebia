package com.authmebia.cfg;

import com.authmebia.AuthMeBia;
import com.authmebia.dialog.Mode;
import com.authmebia.dialog.customscreen.CustomScreen;
import com.authmebia.dialog.shared.ButtonPosition;
import com.authmebia.dialog.shared.LinkButton;
import com.authmebia.dialog.util.IconSpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Cfg {

    private final AuthMeBia plugin;
    FileConfiguration config;
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final TagResolver iconsTagResolver = TagResolver.resolver("icons", (args, ctx) -> {
        String name = args.popOr("icons tag requires a name, e.g. <icons:trial_key>").value();
        IconSpec spec = icon(name);
        if (spec == null) return Tag.selfClosingInserting(Component.empty());
        Component inline = spec.toInlineComponent(PLAYER_CONTEXT.get());
        return Tag.selfClosingInserting(inline == null ? Component.empty() : inline);
    });

    private static final ThreadLocal<String> PLAYER_CONTEXT = new ThreadLocal<>();

    public static void withPlayerContext(String playerName, Runnable task) {
        String previous = PLAYER_CONTEXT.get();
        PLAYER_CONTEXT.set(playerName);
        try {
            task.run();
        } finally {
            if (previous == null) {
                PLAYER_CONTEXT.remove();
            } else {
                PLAYER_CONTEXT.set(previous);
            }
        }
    }

    public static <T> T withPlayerContextValue(String playerName, java.util.function.Supplier<T> task) {
        String previous = PLAYER_CONTEXT.get();
        PLAYER_CONTEXT.set(playerName);
        try {
            return task.get();
        } finally {
            if (previous == null) {
                PLAYER_CONTEXT.remove();
            } else {
                PLAYER_CONTEXT.set(previous);
            }
        }
    }

    public Cfg(AuthMeBia plugin) {
        this.plugin = plugin;
        reload();
    }

    Cfg(AuthMeBia plugin, FileConfiguration sharedConfig) {
        this.plugin = plugin;
        this.config = sharedConfig;
    }

    public void reload() {
        plugin.reloadConfig();
        config = plugin.getConfig();
    }

    public String lang() {
        String code = config.getString("lang", "en");
        if (code == null || code.isBlank()) return "en";
        return code.trim().toLowerCase();
    }

    public boolean bstatsEnabled() {
        return bool("bstats", true);
    }

    public boolean updateCheckerEnabled() {
        return bool("update_checker", true);
    }

    public String lookIpinfoUrl() {
        String url = config.getString("look.ipinfo_url", "https://ipinfo.io/{ip}/json");
        if (url == null || url.isBlank() || !url.contains("{ip}")) {
            return "https://ipinfo.io/{ip}/json";
        }
        return url.trim();
    }

    public String lookIpinfoToken() {
        String token = config.getString("look.ipinfo_token", "");
        return token == null ? "" : token.trim();
    }

    public boolean premiumAutologinEnabled() {
        return !fastloginEnabled() && premiumAutologinConfigured();
    }

    public boolean sessionAutologinEnabled() {
        return bool("auto.session_autologin", true);
    }

    public boolean bedrockAutologinEnabled() {
        return !fastloginEnabled() && bedrockAutologinConfigured();
    }

    /** Raw config value, unaffected by FastLogin delegation. Used by /bia settings. */
    public boolean premiumAutologinConfigured() {
        return bool("auto.premium_autologin", false);
    }

    /** Raw config value, unaffected by FastLogin delegation. Used by /bia settings. */
    public boolean bedrockAutologinConfigured() {
        return bool("auto.bedrock_autologin", false);
    }

    /** Raw config value, unaffected by whether FastLogin is installed. Used by /bia settings. */
    public boolean fastloginConfigured() {
        return bool("auto.fastlogin", false);
    }

    /**
     * When true, FastLogin/FastLoginPlus own the premium and Bedrock identity
     * check and AuthMeBia only waits for AuthMe's login event. The two built-in
     * skip flags above are ignored in that mode so nothing is verified twice.
     */
    public boolean fastloginEnabled() {
        return fastloginConfigured()
                && com.authmebia.listeners.fastlogin.FastLogin.isPresent();
    }

    public BedrockCfg.AutoLoginMode bedrockAutoLoginMode() {
        return BedrockCfg.AutoLoginMode.parse(config.getString("auto.bedrock_mode", "link"));
    }

    public boolean dialogEnabled() {
        return bool("dialog.enabled", true);
    }

    public boolean dialogPreSpawn() {
        return bool("dialog.menu", true);
    }

    public int dialogMinProtocolVersion() {
        return config.getInt("dialog.min_protocol_version", 771);
    }

    public long dialogProtocolDetectWaitMillis() {
        long ms = config.getLong("dialog.protocol_detect_wait_ms", 500);
        if (ms < 0) return 0;
        if (ms > 5000) return 5000;
        return ms;
    }

    public Component registerTitle(String playerName) {
        return parse(replacePlayer(config.getString("dialog.register.title", "<#4287f5>Create Account</#4287f5>"), playerName));
    }

    public Component registerContent(String playerName) {
        return parse(replacePlayer(config.getString("dialog.register.content", ""), playerName));
    }

    public Component loginTitle(String playerName) {
        return parse(replacePlayer(config.getString("dialog.login.title", "<gold>Login</gold>"), playerName));
    }

    public Component loginContent(String playerName) {
        return parse(replacePlayer(config.getString("dialog.login.content", ""), playerName));
    }

    // Screen notice shown while a player still has to register or log in. It
    // is a normal title + subtitle, not part of the dialog, so it also works
    // when dialog.enabled is false and AuthMe's chat commands are used. It is
    // cleared as soon as the flow finishes.

    public boolean registerNoticeEnabled() {
        return bool("dialog.register.notice.enabled", false);
    }

    public Component registerNoticeTitle(String playerName) {
        return parse(replacePlayer(config.getString("dialog.register.notice.title", ""), playerName));
    }

    public Component registerNoticeSubtitle(String playerName) {
        return parse(replacePlayer(config.getString("dialog.register.notice.subtitle", ""), playerName));
    }

    public boolean loginNoticeEnabled() {
        return bool("dialog.login.notice.enabled", false);
    }

    public Component loginNoticeTitle(String playerName) {
        return parse(replacePlayer(config.getString("dialog.login.notice.title", ""), playerName));
    }

    public Component loginNoticeSubtitle(String playerName) {
        return parse(replacePlayer(config.getString("dialog.login.notice.subtitle", ""), playerName));
    }

    /**
     * Resolves the notice for one flow. Returns null when the flow's notice is
     * disabled or has no text; the caller then leaves the screen alone.
     */
    public com.authmebia.notifications.AuthNotice authNotice(boolean register, String playerName) {
        boolean enabled = register ? registerNoticeEnabled() : loginNoticeEnabled();
        if (!enabled) return null;

        Component title = register ? registerNoticeTitle(playerName) : loginNoticeTitle(playerName);
        Component subtitle = register ? registerNoticeSubtitle(playerName) : loginNoticeSubtitle(playerName);
        if (title == null && subtitle == null) return null;

        long fadeIn = clampTicks(config.getLong("dialog.notice.fade_in_ticks", 10L), 0L, 200L);
        long fadeOut = clampTicks(config.getLong("dialog.notice.fade_out_ticks", 10L), 0L, 200L);
        // stay_ticks: 0 (or below) means "keep it on screen until the flow ends".
        long stayRaw = config.getLong("dialog.notice.stay_ticks", 0L);
        long stay = stayRaw <= 0 ? 0L : clampTicks(stayRaw, 20L, 20L * 60L * 10L);
        return new com.authmebia.notifications.AuthNotice(title, subtitle, fadeIn, stay, fadeOut);
    }

    private static long clampTicks(long value, long min, long max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }


    public Component logoutButton() {
        return parse(config.getString("dialog.logout_button", "<red>Logout</red>"));
    }

    public Component submitRegisterButton() {
        return parse(config.getString("dialog.submit_register_button", "<green>Register</green>"));
    }

    public Component submitLoginButton() {
        return parse(config.getString("dialog.submit_login_button", "<green>Login</green>"));
    }

    public String passwordLabel() {
        return config.getString("dialog.register.password_label", "Password");
    }

    public String confirmPasswordLabel() {
        return config.getString("dialog.register.confirm_password_label", "Confirm Password");
    }

    public boolean registerEmailAddNonVerify() {
        return bool("dialog.register.email_add_nonverify", false);
    }

    public String loginPasswordLabel() {
        return config.getString("dialog.login.password_label", "Password");
    }

    public boolean forgotPasswordEnabled() {
        return bool("dialog.login.forgot_password.enabled", false);
    }

    public Component forgotPasswordButton() {
        return parse(config.getString("dialog.login.forgot_password.button", "<yellow>Forgot Password?</yellow>"));
    }

    public String forgotPasswordButtonSound() {
        return config.getString("dialog.login.forgot_password.button_sound", "");
    }

    public Component forgotPasswordEmailTitle() {
        return parse(config.getString("dialog.login.forgot_password.email_title", "<gold>Forgot Password</gold>"));
    }

    public Component forgotPasswordEmailContent() {
        return parse(config.getString("dialog.login.forgot_password.email_content",
                "<gray>Enter the email address registered to this account.</gray>"));
    }

    public String forgotPasswordEmailLabel() {
        return config.getString("dialog.login.forgot_password.email_label", "Email");
    }

    public Component forgotPasswordSubmitButton() {
        return parse(config.getString("dialog.login.forgot_password.submit_button", "<green>Send Code</green>"));
    }

    public String forgotPasswordSubmitSound() {
        return config.getString("dialog.login.forgot_password.submit_sound", "");
    }

    public String forgotPasswordInvalidEmailError() {
        return config.getString("dialog.login.forgot_password.invalid_email_error", "Incorrect email");
    }

    public Component forgotPasswordNoEmailMessage() {
        return parse(config.getString("dialog.login.forgot_password.no_email_message",
                "<red>No email is linked to this account. Please contact an admin.</red>"));
    }

    public boolean dialogAllowClose() {
        return bool("dialog.allow_close", true);
    }
    public long dialogReopenDelayTicks() {
        long ticks = config.getLong("dialog.reopen_delay_ticks", 10);
        if (ticks < 1) return 1;
        if (ticks > 200) return 200;
        return ticks;
    }

    public Mode authMode() {
        return Mode.parse(config.getString("auth_mode.mode", "password"));
    }

    public boolean bedrockDialogOverrideEnabled() {
        return bool("dialog.bedrock.enabled", false);
    }

    public int bedrockButtonWidth() {
        return clampWidth(config.getInt("dialog.bedrock.button_width", 300));
    }

    public int bedrockInputWidth() {
        return clampWidth(config.getInt("dialog.bedrock.input_width", 300));
    }

    public Mode bedrockAuthMode() {
        if (!bedrockDialogOverrideEnabled()) return javaAuthMode();
        String raw = config.getString("dialog.bedrock.auth_mode_override", "");
        if (raw == null || raw.isBlank()) return javaAuthMode();
        return Mode.parse(raw);
    }

    private Mode javaAuthMode() {
        return Mode.parse(config.getString("auth_mode.mode", "password"));
    }

    private int clampCodeLength(int length) {
        if (length < 4) return 4;
        if (length > 8) return 8;
        return length;
    }

    public int pinLength() {
        return clampCodeLength(config.getInt("auth_mode.pin.length", 4));
    }

    public Component pinTitle() {
        return parse(config.getString("auth_mode.pin.title", "<gold>Enter your PIN</gold>"));
    }

    public Component pinConfirmButton() {
        return parse(config.getString("auth_mode.pin.confirm_button", "<green>Confirm</green>"));
    }

    public Component pinDeleteButton() {
        return parse(config.getString("auth_mode.pin.delete_button", "<red>⌫ Delete</red>"));
    }

    public int pinButtonWidth() {
        return clampWidth(config.getInt("auth_mode.pin.button_width", 100));
    }

    public int sliderLength() {
        return clampCodeLength(config.getInt("auth_mode.slider.length", 4));
    }

    public Component sliderTitle() {
        return parse(config.getString("auth_mode.slider.title", "<gold>Enter your code</gold>"));
    }

    public Component sliderConfirmButton() {
        return parse(config.getString("auth_mode.slider.confirm_button", "<green>Confirm</green>"));
    }

    public int sliderButtonWidth() {
        return clampWidth(config.getInt("auth_mode.slider.button_width", 100));
    }

    public boolean ruleEnabled() {
        return bool("rule.enabled", false);
    }

    public Component ruleTitle(String playerName) {
        return parse(replacePlayer(config.getString("rule.title", "<gold>Server Rules</gold>"), playerName));
    }

    public Component ruleContent(String playerName) {
        return parse(replacePlayer(config.getString("rule.content", "Please agree to the rules before playing."), playerName));
    }

    public Component ruleCheckboxLabel() {
        return parse(config.getString("rule.checkbox_label", "<yellow>I have read and agree to the rules</yellow>"));
    }

    public Component ruleAgreeButton() {
        return parse(config.getString("rule.agree_button", "<green>Agree</green>"));
    }

    private static final String PLAYER_AVATAR_TOKEN = "{player_avatar}";
    private static final String PLAYER_AVATAR_SENTINEL = "\u0000authmebia_player_avatar\u0000";

    private String replacePlayer(String input, String playerName) {
        if (input == null) return null;
        String safeName = playerName == null ? "" : playerName;
        // Protect {player_avatar} first: a plain {player} replacement would
        // turn it into "<name>_avatar", so the Discord renderer would never
        // see the avatar placeholder and no skin would be attached.
        return input.replace(PLAYER_AVATAR_TOKEN, PLAYER_AVATAR_SENTINEL)
                .replace("{player}", safeName)
                .replace(PLAYER_AVATAR_SENTINEL, PLAYER_AVATAR_TOKEN);
    }

    public boolean discordEnabled() {
        return bool("discord.enabled", false);
    }

    public String discordWebhook() {
        return config.getString("discord.webhook_url", "");
    }

    public boolean discordNotifyEnabled(boolean firstJoin) {
        if (!discordEnabled()) return false;
        String webhook = discordWebhook();
        if (webhook == null || webhook.isBlank()) return false;
        return bool(discordNotifyPath(firstJoin) + ".enabled", true);
    }

    public String discordNotifyTitle(boolean firstJoin, String playerName) {
        String fallback = firstJoin ? "Newbie :D" : "";
        String raw = config.getString(discordNotifyPath(firstJoin) + ".title", fallback);
        if (raw == null) return "";
        return replacePlayer(raw, playerName);
    }

    public String discordNotifyContent(boolean firstJoin, String playerName) {
        // discord.message is the legacy key; it stays as a fallback so existing
        // configurations keep working after the per-section keys were added.
        String legacy = config.getString("discord.message", "**{player}** has registered.");
        String raw = config.getString(discordNotifyPath(firstJoin) + ".content", legacy);
        if (raw == null) return "";
        return replacePlayer(raw, playerName);
    }

    private static String discordNotifyPath(boolean firstJoin) {
        return firstJoin ? "discord.register_first" : "discord.register";
    }

    public boolean welcomeImageEnabled() {
        return bool("welcome_image.enabled", false);
    }

    public boolean linksEnabled() {
        return bool("links.enabled", false);
    }

    public LinkButton.Layout linksLayout() {
        return LinkButton.Layout.parse(config.getString("links.position"), LinkButton.Layout.GROUPED);
    }

    public int mainButtonWidth() {
        return clampWidth(config.getInt("dialog.button_width", 200));
    }

    public LinkButton.ButtonRowLayout mainButtonLayout() {
        return LinkButton.ButtonRowLayout.parse(config.getString("dialog.button_layout"), LinkButton.ButtonRowLayout.VERTICAL);
    }

    public int inputWidth() {
        return clampWidth(config.getInt("dialog.input_width", 200));
    }

    public int linkButtonWidth() {
        return clampWidth(config.getInt("links.button_width", 200));
    }

    public boolean captchaEnabled() {
        return bool("captcha.enabled", false);
    }

    public int captchaLength() {
        int length = config.getInt("captcha.length", 5);
        if (length < 4) return 4;
        if (length > 10) return 10;
        return length;
    }

    public Component captchaTitle() {
        return parse(config.getString("captcha.title", "<gold>Verification</gold>"));
    }

    public Component captchaContent(String code) {
        String raw = config.getString("captcha.content", "<gray>Type the code below to continue:</gray>\n<white><bold>{code}</bold></white>");
        return parse(raw.replace("{code}", code));
    }

    public String captchaInputLabel() {
        return config.getString("captcha.input_label", "Enter code");
    }

    public Component captchaSubmitButton() {
        return parse(config.getString("captcha.submit_button", "<green>Verify</green>"));
    }

    public long captchaTrustDurationSeconds() {
        long seconds = config.getLong("captcha.trust_duration_seconds", 18000);
        return Math.max(0, seconds);
    }

    public boolean emailEnabled() {
        return bool("email.enabled", false);
    }

    /**
     * When true, /unreg and /unregister show the code dialog instead of
     * AuthMe's chat-based /email code flow. Requires AuthMe's SMTP settings.
     */
    public boolean emailUnregisterVerify() {
        return bool("email.unregister_verify", true);
    }

    public int emailCodeLength() {
        int length = config.getInt("email.code_length", 6);
        if (length < 4) return 4;
        if (length > 8) return 8;
        return length;
    }

    public int emailResendCooldown() {
        int seconds = config.getInt("email.resend_cooldown", 60);
        if (seconds < 10) return 10;
        if (seconds > 600) return 600;
        return seconds;
    }

    public String emailFieldLabel() {
        return config.getString("email.field_label", "Email");
    }

    public Component emailVerifyTitle() {
        return parse(config.getString("email.verify_title", "<gold>Verify your email</gold>"));
    }

    public Component emailVerifyContent(String email, int cooldownRemaining) {
        String raw = config.getString("email.verify_content",
                "<gray>A code was sent to {email}.\nResend available in {cooldown}s.</gray>");
        String safeEmail = email == null ? "" : MM.escapeTags(email);
        raw = raw.replace("{email}", safeEmail)
                 .replace("{cooldown}", Integer.toString(Math.max(0, cooldownRemaining)));
        return parse(raw);
    }

    public String loginSubmitSound()    { return config.getString("dialog.login.submit_sound", ""); }
    public String registerSubmitSound() { return config.getString("dialog.register.submit_sound", ""); }
    public String logoutSound()         { return config.getString("dialog.logout_sound", ""); }
    public String captchaSubmitSound()  { return config.getString("captcha.submit_sound", ""); }
    public String emailVerifySound()    { return config.getString("email.verify_sound", ""); }
    public String emailResendSound()    { return config.getString("email.resend_sound", ""); }
    public String totp2faSubmitSound()  { return config.getString("totp_2fa.submit_sound", ""); }
    public String recoverSubmitSound()  { return config.getString("recover.submit_sound", ""); }
    public String ruleAgreeSound()      { return config.getString("rule.agree_sound", ""); }
    public String pinButtonSound()      { return config.getString("auth_mode.pin.button_sound", ""); }
    public String sliderButtonSound()   { return config.getString("auth_mode.slider.button_sound", ""); }

    public String emailCodeLabel() {
        return config.getString("email.code_label", "Code");
    }

    // Wrong email/OTP code handling. The per-session attempt limit still uses
    // attempts.otp.max_tries; these keys control what happens after a session
    // has run out of tries.

    public int emailMaxTries() {
        int tries = config.getInt(migrated("attempts.email.max_tries", "email_attempts.max_tries"), 5);
        if (tries < 1) return 1;
        if (tries > 20) return 20;
        return tries;
    }

    /**
     * Number of exhausted code sessions (each of which kicks the player) that
     * are forgiven before the offending IP is temporarily banned. 0 disables
     * the ban escalation entirely.
     */
    public int emailBanAfterOffenses() {
        int offenses = config.getInt(
                migrated("attempts.email.ban_after_offenses", "email_attempts.ban_after_offenses"), 3);
        if (offenses < 0) return 0;
        if (offenses > 50) return 50;
        return offenses;
    }

    public long emailBanDurationSeconds(int level) {
        List<Integer> durations = config.getIntegerList(
                migrated("attempts.email.ban_durations_seconds", "email_attempts.ban_durations_seconds"));
        if (durations.isEmpty()) return 1800;
        int index = Math.min(Math.max(level, 1) - 1, durations.size() - 1);
        return Math.max(0, durations.get(index));
    }

    /**
     * How long an offense is remembered before it is forgiven, in minutes.
     */
    public int emailOffenseResetMinutes() {
        int minutes = config.getInt(
                migrated("attempts.email.offense_reset_minutes", "email_attempts.offense_reset_minutes"), 60);
        if (minutes < 1) return 1;
        if (minutes > 10080) return 10080;
        return minutes;
    }
    public Component emailVerifyButton() {
        return parse(config.getString("email.verify_button", "<green>Verify</green>"));
    }

    public Component emailResendButton() {
        return parse(config.getString("email.resend_button", "<yellow>Resend code</yellow>"));
    }

    public Component emailResendButtonCooldown(int remaining) {
        String raw = config.getString("email.resend_button_cooldown", "<gray>Resend ({cooldown}s)</gray>");
        return parse(raw.replace("{cooldown}", Integer.toString(Math.max(0, remaining))));
    }

    public Component emailCancelButton() {
        return parse(config.getString("email.cancel_button", "<gray>Cancel</gray>"));
    }

    public Component emailInvalidEmailMessage() {
        return parse(config.getString("email.invalid_email_message",
                "<red>Please enter a valid email address.</red>"));
    }

    public Component emailSendFailedMessage() {
        return parse(config.getString("email.send_failed_message",
                "<red>Could not send the email. Please contact an admin.</red>"));
    }

    public String emailWrongCodeError() {
        return config.getString("email.wrong_code_error", "Incorrect code");
    }

    public boolean loginAttemptsEnabled() {
        return bool(migrated("attempts.login.enabled", "login_attempts.enabled"), true);
    }

    public int loginMaxTries() {
        int tries = config.getInt(migrated("attempts.login.max_tries", "login_attempts.max_tries"), 5);
        return Math.max(1, tries);
    }

    public boolean otpAttemptsEnabled() {
        return bool(migrated("attempts.otp.enabled", "otp_attempts.enabled"), true);
    }

    public int otpMaxTries() {
        int tries = config.getInt(migrated("attempts.otp.max_tries", "otp_attempts.max_tries"), 5);
        return Math.max(1, tries);
    }

    public boolean loginTimeoutEnabled() {
        return bool("login_timeout.enabled", true);
    }

    public int loginTimeoutSeconds() {
        int seconds = config.getInt("login_timeout.seconds", 60);
        if (seconds == 0) return 0;
        if (seconds < 10) return 10;
        if (seconds > 3600) return 3600;
        return seconds;
    }

    public Component loginTimeoutKickMessage() {
        return parse(config.getString("login_timeout.kick_message",
                "<red>Authentication timed out. Please reconnect.</red>"));
    }

    /**
     * How long a /bia recover flag stays armed, in minutes. 0 disables the
     * expiry (not recommended: the flag then never lapses).
     */
    public int recoverFlagTtlMinutes() {
        int minutes = config.getInt("recover.flag_ttl_minutes", 15);
        if (minutes < 0) return 0;
        if (minutes > 10080) return 10080;
        return minutes;
    }

    public Component recoverTitle() {
        return parse(config.getString("recover.title", "<gold>Reset Password</gold>"));
    }

    public Component recoverContent() {
        return parse(config.getString("recover.content",
                "<gray>An admin has requested you set a new password.</gray>"));
    }

    public String recoverNewPasswordLabel() {
        return config.getString("recover.new_password_label", "New password");
    }

    public String recoverConfirmPasswordLabel() {
        return config.getString("recover.confirm_password_label", "Confirm password");
    }

    public Component recoverSubmitButton() {
        return parse(config.getString("recover.submit_button", "<green>Set Password</green>"));
    }

    public Component recoverSuccessMessage(String playerName) {
        return parse(replacePlayer(config.getString("recover.success_message",
                "<green>Password updated successfully.</green>"), playerName));
    }

    public Component recoverMismatchMessage() {
        return parse(config.getString("recover.mismatch_message",
                "<red>Passwords do not match. Try again.</red>"));
    }

    public boolean premiumResetEnabled() {
        return bool("premium.enabled", true);
    }

    public Component premiumResetTitle() {
        return parse(config.getString("premium.title", "<gold>Set Your Password</gold>"));
    }

    public Component premiumResetContent() {
        return parse(config.getString("premium.content",
                "<gray>You were signed in automatically. Please set a password for your account.</gray>"));
    }

    public String premiumResetNewPasswordLabel() {
        return config.getString("premium.new_password_label", "New password");
    }

    public String premiumResetConfirmPasswordLabel() {
        return config.getString("premium.confirm_password_label", "Confirm password");
    }

    public Component premiumResetSubmitButton() {
        return parse(config.getString("premium.submit_button", "<green>Set Password</green>"));
    }

    public String premiumResetSubmitSound() {
        return config.getString("premium.submit_sound", "");
    }

    public Component premiumResetSuccessMessage(String playerName) {
        return parse(replacePlayer(config.getString("premium.success_message",
                "<green>Password set successfully.</green>"), playerName));
    }

    public Component premiumResetMismatchMessage() {
        return parse(config.getString("premium.mismatch_message",
                "<red>Passwords do not match. Try again.</red>"));
    }

    public boolean ipBanEnabled() {
        return bool("ip_ban.enabled", false);
    }

    public int ipBanThreshold() {
        int threshold = config.getInt("ip_ban.threshold", 10);
        return Math.max(1, threshold);
    }

    public long ipBanDurationSeconds(int level) {
        List<Integer> durations = config.getIntegerList("ip_ban.ban_durations_seconds");
        if (durations.isEmpty()) return 600;
            int index = Math.min(level - 1, durations.size() - 1);
        if (index < 0) index = 0;
        return durations.get(index);
    }

    private int clampWidth(int width) {
        if (width < 1) return 1;
        if (width > 1024) return 1024;
        return width;
    }

    public List<LinkButton> linkButtons(String playerName) {
        List<LinkButton> result = new ArrayList<>();
        int defaultWidth = linkButtonWidth();
        for (Map<?, ?> map : config.getMapList("links.buttons")) {
            boolean enabled = readBoolean(map, "enabled", true);
            String labelRaw = replacePlayer(readString(map, "label", ""), playerName);
            Component label = parse(labelRaw);
            if (label == null) label = Component.text(labelRaw);

            String actionRaw = readString(map, "action", "open_url");
            LinkButton.Action action = "copy".equalsIgnoreCase(actionRaw)
                    ? LinkButton.Action.COPY
                    : LinkButton.Action.OPEN_URL;

            String value = replacePlayer(readString(map, "value", ""), playerName);
            int width = clampWidth(readInt(map, "width", defaultWidth));
            ButtonPosition position = ButtonPosition.parse(readString(map, "position", null));

            result.add(new LinkButton(enabled, label, action, value, width, position));
        }
        return result;
    }

    private int readInt(Map<?, ?> map, String key, int fallback) {
        Object value = map.get(key);
        if (value instanceof Number n) return n.intValue();
        if (value != null) {
            try {
                return Integer.parseInt(value.toString().trim());
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private boolean readBoolean(Map<?, ?> map, String key, boolean fallback) {
        Object value = map.get(key);
        if (value instanceof Boolean b) return b;
        if (value != null) return Boolean.parseBoolean(value.toString());
        return fallback;
    }

    private String readString(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value != null ? value.toString() : fallback;
    }

    // 2FA

    public boolean totp2faEnabled() {
        return bool("totp_2fa.enabled", false);
    }

    public Component totp2faTitle() {
        return parse(config.getString("totp_2fa.title", "<gold>Two-Factor Authentication</gold>"));
    }

    public Component totp2faContent() {
        return parse(config.getString("totp_2fa.content", "<gray>Enter your 6-digit authenticator code:</gray>"));
    }

    public String totp2faInputLabel() {
        return config.getString("totp_2fa.input_label", "Authenticator code");
    }

    public Component totp2faSubmitButton() {
        return parse(config.getString("totp_2fa.submit_button", "<green>Verify</green>"));
    }

    public String totp2faWrongCodeError() {
        return config.getString("totp_2fa.wrong_code_error", "Invalid code");
    }

    // Custom titles

    public TitleScript titleScript(String sectionPath) {
        return TitleScript.parse(
                config.get(sectionPath + ".titles_scripts"),
                config.get(sectionPath + ".titles_trigger"));
    }

    public TitleScript titleScript(Map<?, ?> map) {
        return TitleScript.parse(map.get("titles_scripts"), map.get("titles_trigger"));
    }

    public List<String> customTitleNames() {
        org.bukkit.configuration.ConfigurationSection section =
                config.getConfigurationSection("custom_titles");
        if (section == null) return List.of();
        return new ArrayList<>(section.getKeys(false));
    }

    public com.authmebia.notifications.CustomTitle customTitle(String name) {
        if (name == null || name.isBlank()) return null;
        org.bukkit.configuration.ConfigurationSection section =
                config.getConfigurationSection("custom_titles." + name);
        if (section == null) return null;

        String playerName = PLAYER_CONTEXT.get();
        Component title = parse(replacePlayer(section.getString("title", ""), playerName));
        Component subtitle = parse(replacePlayer(section.getString("subtitle", ""), playerName));
        Component actionbar = parse(replacePlayer(section.getString("actionbar", ""), playerName));
        if (title == null && subtitle == null && actionbar == null) return null;

        double seconds = section.getDouble("delay", 3.0);
        if (!Double.isFinite(seconds)) seconds = 3.0;
        seconds = Math.max(0.1, Math.min(60.0, seconds));
        long delayTicks = Math.max(1L, Math.round(seconds * 20.0));
        return new com.authmebia.notifications.CustomTitle(name, title, subtitle, actionbar, delayTicks);
    }

    // Custom menus (pause screen / quick actions dialogs, registered at startup)

    /**
     * Number of {@code custom_menus} entries that are enabled. The dialogs
     * themselves are registered during the bootstrap phase (see
     * {@code CustomMenuRegistrar}); this is only used for startup diagnostics.
     */
    public int enabledCustomMenus() {
        int count = 0;
        for (Map<?, ?> map : config.getMapList("custom_menus")) {
            if (readBoolean(map, "enabled", true)) count++;
        }
        return count;
    }

    /**
     * The raw {@code id}/{@code buttons} entries of every enabled
     * {@code custom_menus}, for the startup reference check. The labels are not
     * parsed: a broken MiniMessage tag must not take the load path down, and
     * only the button actions matter for a link check.
     */
    public List<Map<?, ?>> customMenuButtons() {
        List<Map<?, ?>> result = new ArrayList<>();
        for (Map<?, ?> map : config.getMapList("custom_menus")) {
            if (readBoolean(map, "enabled", true)) result.add(map);
        }
        return result;
    }

    // Custom screens

    /** Whether {@code id} matches an entry in {@code custom_screens}, enabled or not. */
    public boolean screenConfigured(String id) {
        return configuredId("custom_screens", id);
    }

    /** Whether {@code id} matches an entry in {@code custom_menus}, enabled or not. */
    public boolean menuConfigured(String id) {
        return configuredId("custom_menus", id);
    }

    private boolean configuredId(String section, String id) {
        if (id == null || id.isBlank()) return false;
        for (Map<?, ?> map : config.getMapList(section)) {
            if (id.equalsIgnoreCase(readString(map, "id", "").trim())) return true;
        }
        return false;
    }

    public CustomScreen customScreen(String id) {
        for (Map<?, ?> map : config.getMapList("custom_screens")) {
            if (id.equalsIgnoreCase(readString(map, "id", ""))) {
                return buildCustomScreen(map);
            }
        }
        return null;
    }

    public List<CustomScreen> customScreens() {
        List<CustomScreen> result = new ArrayList<>();
        for (Map<?, ?> map : config.getMapList("custom_screens")) {
            CustomScreen s = buildCustomScreen(map);
            if (s != null) result.add(s);
        }
        return result;
    }

    private CustomScreen buildCustomScreen(Map<?, ?> map) {
        String id = readString(map, "id", "");
        if (id.isBlank()) return null;
        boolean enabled = readBoolean(map, "enabled", true);
        String contextPlayerName = PLAYER_CONTEXT.get();
        Component title = parse(replacePlayer(readString(map, "title", "Notice"), contextPlayerName));
        if (title == null) title = net.kyori.adventure.text.Component.text("Notice");
        Component content = parse(replacePlayer(readString(map, "content", ""), contextPlayerName));
        boolean allowClose = readBoolean(map, "allow_close", true);
        int defaultWidth = clampWidth(readInt(map, "button_width", mainButtonWidth()));
        CustomScreen.Trigger trigger = CustomScreen.Trigger.parse(readString(map, "trigger", "command"));
        String soundOnShow = readString(map, "sound_on_show", null);
        if (soundOnShow != null && soundOnShow.isBlank()) soundOnShow = null;

        List<CustomScreen.Button> buttons = new ArrayList<>();
        Object rawBtns = map.get("buttons");
        if (rawBtns instanceof List<?> btnList) {
            for (Object o : btnList) {
                if (!(o instanceof Map<?, ?> bm)) continue;
                Component label = parse(replacePlayer(readString(bm, "label", "OK"), contextPlayerName));
                if (label == null) label = net.kyori.adventure.text.Component.text("OK");
                String rawAction = readString(bm, "action", "close");
                CustomScreen.Button.Action action = CustomScreen.Button.Action.parse(rawAction);
                String value = readString(bm, "value", "");
                // With a tag the target lives in the action itself; keep it as
                // the value so Button#target() has one place to read from.
                if (value.isBlank() && rawAction.trim().startsWith("<")) {
                    value = rawAction;
                }
                int width = clampWidth(readInt(bm, "width", defaultWidth));
                String btnSound = readString(bm, "sound", null);
                if (btnSound != null && btnSound.isBlank()) btnSound = null;
                ButtonPosition position = ButtonPosition.parse(readString(bm, "position", null));
                buttons.add(new CustomScreen.Button(label, action, value, width, btnSound, position));
            }
        }
        String iconName = readString(map, "icon", null);
        if (iconName != null && iconName.isBlank()) iconName = null;

        String rawCheckboxLabel = readString(map, "checkbox_label", null);
        Component checkboxLabel = null;
        if (rawCheckboxLabel != null && !rawCheckboxLabel.isBlank()) {
            checkboxLabel = parse(replacePlayer(rawCheckboxLabel, contextPlayerName));
        }
        CustomScreen.CheckboxAction checkboxAction =
                CustomScreen.CheckboxAction.parse(readString(map, "checkbox_action", "show"));
        TitleScript titleScript = titleScript(map);

        return new CustomScreen(id, enabled, title, content, allowClose, defaultWidth, buttons, trigger, soundOnShow,
                iconName, checkboxLabel, checkboxAction, titleScript);
    }

    // Custom icons

    private static final Map<String, String> BUILTIN_ICONS = Map.of(
            "settings_general", "item/comparator",
            "settings_auto", "item/clock",
            "settings_security", "item/iron_door",
            "settings_appearance", "item/painting",
            "settings_auth", "item/name_tag",
            "config_section", "item/writable_book",
            "ui_save", "item/lime_dye",
            "ui_back", "item/arrow",
            "ui_exit", "item/barrier");

    public IconSpec icon(String name) {
        if (name == null || name.isBlank()) return null;
        org.bukkit.configuration.ConfigurationSection section =
                config.getConfigurationSection("custom_icons." + name);
        if (section != null) return IconSpec.parse(section.getValues(false));
        String sprite = BUILTIN_ICONS.get(name);
        return sprite == null ? null : IconSpec.sprite("items", sprite);
    }

    // notifications

    public List<com.authmebia.notifications.Toast> toasts() {
        List<com.authmebia.notifications.Toast> result = new ArrayList<>();
        for (Map<?, ?> map : config.getMapList("notifications.toasts")) {
            com.authmebia.notifications.Toast t = buildToast(map);
            if (t != null) result.add(t);
        }
        return result;
    }

    private com.authmebia.notifications.Toast buildToast(Map<?, ?> map) {
        String name = readString(map, "name", "");
        if (name.isBlank()) return null;
        com.authmebia.notifications.Toast.Check check =
                com.authmebia.notifications.Toast.Check.parse(readString(map, "check", ""));
        if (check == null) return null;
        String contextPlayerName = PLAYER_CONTEXT.get();
        Component title = parse(replacePlayer(readString(map, "title", "Notice"), contextPlayerName));
        if (title == null) title = Component.text("Notice");
        Component content = parse(replacePlayer(readString(map, "content", ""), contextPlayerName));
        String icon = readString(map, "icon", "minecraft:paper");
        String sound = readString(map, "sound", "");
        int delay = readInt(map, "delay", 5);
        com.authmebia.notifications.Toast.Frame frame =
                com.authmebia.notifications.Toast.Frame.parse(readString(map, "frame", "task"));
        return new com.authmebia.notifications.Toast(name, check, title, content, icon, sound, delay, frame);
    }

    // Third-party item plugin

    public boolean itemsAdderIntegrationEnabled() {
        return bool("integrations.itemsadder.enabled", false);
    }
    public boolean nexoMcIntegrationEnabled() {
        return bool("integrations.nexomc.enabled", false);
    }

    public boolean oraxenIntegrationEnabled() {
        return bool("integrations.oraxen.enabled", false);
    }

    public boolean copyDefaultsIfMissing(String name) {
        return new java.io.File(plugin.getDataFolder(), name).exists();
    }
    /**
     * Reads a boolean that also tolerates the string form.
     *
     * <p>Bukkit's {@code getBoolean(path, def)} returns {@code def} whenever the
     * stored value is not a real {@link Boolean}, so a value written as
     * {@code 'false'} (a quoted string) silently read back as the default --
     * which for {@code dialog.menu} means "pre-spawn" no matter what the file
     * said. Older releases of this plugin wrote settings that way, so existing
     * configs still contain quoted booleans.</p>
     */
    boolean bool(String path, boolean def) {
        Object raw = config.get(path);
        if (raw instanceof Boolean value) return value;
        if (raw instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.equalsIgnoreCase("true")) return true;
            if (trimmed.equalsIgnoreCase("false")) return false;
        }
        return def;
    }

    /**
     * Resolves a key that moved in a config migration. An existing config.yml is
     * never rewritten, so the old location is still the only one that holds the
     * value a server has been running with; reading the new path alone would
     * silently reset it to the default.
     */
    private String migrated(String path, String legacy) {
        return config.contains(path) || !config.contains(legacy) ? path : legacy;
    }

    private Component parse(String input) {
        if (input == null || input.isBlank()) return null;
        String withPapi = applyPlaceholderApiFromContext(input);
        String normalized = withPapi.replace("\\n", "\n");
        // Deserialize the whole string in one pass. Splitting on newlines and
        // appending independently parsed lines breaks any tag that spans a
        // line break (gradients, nested colors, etc.) and lets the first
        // line's style bleed into later lines.
        return MM.deserialize(normalized, iconsTagResolver);
    }

    /**
     * Resolves each {@code %placeholder%} token on its own and escapes the
     * result before it reaches MiniMessage.
     *
     * <p>Placeholder output is attacker-influenced (nicknames, chat prefixes),
     * so deserializing it as tags would let a player inject click/hover
     * actions into the auth dialog. Resolving token by token keeps the
     * admin's own MiniMessage intact while treating every substitution as
     * plain text. Legacy {@code &} codes are unaffected because
     * {@link MiniMessage#escapeTags(String)} only escapes {@code <}, {@code >}
     * and {@code \}.</p>
     */
    private String applyPlaceholderApiFromContext(String input) {
        String playerName = PLAYER_CONTEXT.get();
        if (playerName == null || playerName.isBlank()) return input;
        if (input.indexOf('%') < 0) return input;
        if (!com.authmebia.listeners.placeholderapi.PlaceholderApi.isAvailable()) return input;
        org.bukkit.OfflinePlayer offlinePlayer;
        try {
            offlinePlayer = org.bukkit.Bukkit.getOfflinePlayer(playerName);
        } catch (Exception e) {
            return input;
        }
        if (offlinePlayer == null) return input;

        java.util.regex.Matcher matcher = PLACEHOLDER_TOKEN.matcher(input);
        StringBuilder out = new StringBuilder(input.length());
        while (matcher.find()) {
            String token = matcher.group();
            String resolved = com.authmebia.listeners.placeholderapi.PlaceholderApi.apply(offlinePlayer, token);
            String replacement = resolved == null || resolved.equals(token)
                    ? token
                    : MM.escapeTags(resolved);
            matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static final java.util.regex.Pattern PLACEHOLDER_TOKEN =
            java.util.regex.Pattern.compile("%[^%\\s]+%");
}
