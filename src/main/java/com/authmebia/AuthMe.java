package com.authmebia;

import com.authmebia.cfg.Cfg;
import com.authmebia.cfg.TitleScript;
import com.authmebia.dialog.Dialoglib;
import com.authmebia.dialog.Mode;
import com.authmebia.dialog.captcha.Captcha;
import com.authmebia.dialog.customscreen.CustomScreen;
import com.authmebia.dialog.emailverify.EmailVerify;
import com.authmebia.dialog.login.Login;
import com.authmebia.dialog.recover.Recover;
import com.authmebia.dialog.register.Register;
import com.authmebia.dialog.rule.Rule;
import com.authmebia.dialog.shared.AuthInput;
import com.authmebia.dialog.unregister.Unregister;
import com.authmebia.lang.Lang;
import com.authmebia.dialog.util.Util;
import com.authmebia.listeners.version.Version;
import com.authmebia.listeners.ipguard.IpGuard;
import com.authmebia.service.ConnectionState;
import com.authmebia.service.PrejoinClaim;
import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import fr.xephi.authme.events.FailedLoginEvent;
import fr.xephi.authme.events.LoginEvent;
import fr.xephi.authme.events.LogoutEvent;
import fr.xephi.authme.events.RegisterEvent;
import fr.xephi.authme.events.UnregisterByAdminEvent;
import fr.xephi.authme.events.UnregisterByPlayerEvent;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class AuthMe implements Listener {

    private static final long AUTH_RESULT_TIMEOUT_MS = 5000L;
    /**
     * How long the post-join decision waits for FastLogin's force-login. FastLogin
     * runs its own task 10 ticks after join (DELAY_LOGIN in its ConnectionListener)
     * and the AuthMe login event arrives a moment later, so 2 seconds leaves room
     * without making a cracked player stare at nothing.
     */
    private static final long FASTLOGIN_WAIT_TICKS = 40L;
    private final AuthMeBia plugin;
    private Object api;
    private Method isRegistered;
    private Method forceLogin;
    private Method forceLogout;
    private Method forceRegister;
    private Method forceUnregister;
    private Method checkPassword;
    private Method changePassword;
    private Method isAuthenticated;
    private Method registerPlayer;
    private Object dataSource;
    private Method dsGetAuth;
    private Method dsHasSession;
    private Method dsGetAllAuthsByIp;
    private Method authIsPremium;
    private Method authGetPremiumUuid;
    private Method authGetEmail;
    private volatile boolean cachedPremiumEnabled = false;
    private volatile int cachedMaxRegPerIp = 0;
    private Object playerCache;
    private Method pcIsAuthenticatedByName;
    private Method pcRemovePlayer;
    private Object sessionService;
    private Method sessionHasValid;
    private Object emailService;
    private Method emailHasAllInfo;
    private Method emailSendVerification;
    private Object verificationCodeManager;
    private Method vcIsVerificationRequired;
    private Method vcVerify;
    private Method dsUpdateEmail;
    private Method authSetEmail;
    public final Map<UUID, String> pendingEmail = new ConcurrentHashMap<>();
    /**
     * Players whose registration email code was accepted but whose account is
     * not created yet. AuthMe's VerificationCodeManager can only be updated
     * once the account exists, so the flag is kept here and applied when the
     * registration completes.
     */
    public final Set<UUID> pendingEmailVerified = ConcurrentHashMap.newKeySet();
    private Object totpAuthenticator;
    private Method totpCheckCode;
    private Method authGetTotpKey;
    private Object tempbanManager;
    private Method tempbanIncrease;
    private Method tempbanReset;
    private Method tempbanShould;
    private Method tempbanApply;
    private Object loginCaptchaManager;
    private Method captchaIncrease;
    private Method captchaRequiredMethod;
    private Method captchaReset;
    private Object validationService;
    private Method validatePassword;
    private Method validationHasError;
    private Method validationMessageKey;
    private Method validationArgs;
    private Object messages;
    private Method messagesRetrieveSingle;
    private volatile boolean cachedBlindEffectEnabled = false;
    private volatile boolean cachedAuthMeCaptchaEnabled = false;
    private volatile boolean cachedTempbanEnabled = false;
    private volatile long cachedTempbanLengthMinutes = 480L;
    private volatile Boolean debugCaptchaOverride = null;
    private volatile Boolean debugEmailOverride = null;
    private volatile boolean cachedSessionsEnabled = false;
    private volatile long cachedSessionTimeoutMinutes = 0;
    private volatile long cachedConfigLastModified = -1L;
    private final Map<UUID, CompletableFuture<Boolean>> pendingLoginFutures = new ConcurrentHashMap<>();
    // Pre-join state is scoped to one configuration connection (session), not to a
    // UUID/name: on offline-mode servers those are shared by every connection using
    // the same name. The claim is held until the player actually joins, and closed
    // connections are retired.
    private final PrejoinClaim prejoinClaims = new PrejoinClaim();
    private final Map<UUID, Boolean> firstJoinSessions = new ConcurrentHashMap<>();
    private final Map<UUID, java.util.Set<String>> pendingTitleTriggers = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> titleFlushScheduled = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> registeredThisSession = ConcurrentHashMap.newKeySet();
    // Players who were confirmed unregistered when they joined. If AuthMe
    // later reports a successful login for one of them without firing
    // RegisterEvent (for example registerPlayer API calls), that login is a
    // registration and must still trigger the webhook.
    private final java.util.Set<UUID> unregisteredAtJoin = ConcurrentHashMap.newKeySet();
    // Registrations that AuthMe reported before the player was fully online
    // (for example during the configuration phase). They are announced on join.
    private final java.util.Set<UUID> pendingRegistrationNotify = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> firstRegistrationDone = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Boolean> registrationFirstJoin = new ConcurrentHashMap<>();
    // Registration paths overlap: AuthMe may fire RegisterEvent and a
    // LoginEvent for the same registration, and finishRegisterLogin runs as
    // well. Only the first call in a session may send a webhook; unregistering
    // clears the entry so a later registration notifies again.
    private final java.util.Set<UUID> registrationNotified = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> loginTimeoutGenerations = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> postJoinScreensHandled = ConcurrentHashMap.newKeySet();
    private final java.util.Set<UUID> recoveredThisSession = ConcurrentHashMap.newKeySet();

    public AuthMe(AuthMeBia plugin) {
        this.plugin = plugin;
        initReflection();
        refreshAuthMeConfigCache();
        if (plugin.cfg().registerEmailAddNonVerify() && !canStoreEmail()) {
            plugin.getLogger().warning("dialog.register.email_add_nonverify is enabled but AuthMe "
                    + "email storage is unavailable; email collection will be disabled.");
        }
    }

    private Method getLastIp;
    private Method getLastLoginTime;

    private void initReflection() {
        try {
            Class<?> cls = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            api = cls.getMethod("getInstance").invoke(null);
            isRegistered = cls.getMethod("isRegistered", String.class);
            forceLogin = cls.getMethod("forceLogin", Player.class);
            forceLogout = cls.getMethod("forceLogout", Player.class);
            forceRegister = cls.getMethod("forceRegister", Player.class, String.class);
            forceUnregister = cls.getMethod("forceUnregister", Player.class);
            checkPassword = cls.getMethod("checkPassword", String.class, String.class);
            changePassword = cls.getMethod("changePassword", String.class, String.class);
            isAuthenticated = cls.getMethod("isAuthenticated", Player.class);
            registerPlayer = cls.getMethod("registerPlayer", String.class, String.class);
            getLastIp = cls.getMethod("getLastIp", String.class);
            getLastLoginTime = cls.getMethod("getLastLoginTime", String.class);
        } catch (Exception e) {
            plugin.getLogger().severe("AuthMe API bind failed: " + e.getMessage());
        }

        if (api == null) {
            plugin.getLogger().severe("AuthMeApi.getInstance() returned null during startup; "
                    + "AuthMe may not be fully initialized yet. Premium skip, session autologin, "
                    + "email, and 2FA features will be unavailable until the server is reloaded/restarted "
                    + "with AuthMe already enabled.");
            return;
        }

        try {
            java.lang.reflect.Field dsField = api.getClass().getDeclaredField("dataSource");
            dsField.setAccessible(true);
            dataSource = dsField.get(api);
            Class<?> dsClass = Class.forName("fr.xephi.authme.datasource.DataSource");
            dsGetAuth = dsClass.getMethod("getAuth", String.class);
            dsHasSession = dsClass.getMethod("hasSession", String.class);
            dsGetAllAuthsByIp = dsClass.getMethod("getAllAuthsByIp", String.class);
            Class<?> authClass = Class.forName("fr.xephi.authme.data.auth.PlayerAuth");
            authGetEmail = authClass.getMethod("getEmail");
        } catch (Throwable t) {
            plugin.getLogger().warning("AuthMe DataSource reflection unavailable; "
                    + "session autologin disabled (" + t + ")");
            dataSource = null;
        }

        // Premium accessors are bound separately: they only exist from AuthMe
        // 6.0.0 onward, and a missing method must not take the DataSource bind
        // (and with it the TOTP check) down with it.
        if (dataSource != null) {
            try {
                Class<?> authClass = Class.forName("fr.xephi.authme.data.auth.PlayerAuth");
                authIsPremium = authClass.getMethod("isPremium");
                authGetPremiumUuid = authClass.getMethod("getPremiumUuid");
            } catch (Throwable t) {
                plugin.getLogger().warning("AuthMe premium accessors unavailable; "
                        + "premium skip disabled. This AuthMe build predates 6.0.0 (" + t + ")");
                authIsPremium = null;
                authGetPremiumUuid = null;
            }
        }

        try {
            java.lang.reflect.Field pcField = api.getClass().getDeclaredField("playerCache");
            pcField.setAccessible(true);
            playerCache = pcField.get(api);
            Class<?> pcClass = Class.forName("fr.xephi.authme.data.auth.PlayerCache");
            pcIsAuthenticatedByName = pcClass.getMethod("isAuthenticated", String.class);
            pcRemovePlayer = pcClass.getMethod("removePlayer", String.class);
        } catch (Throwable t) {
            plugin.getLogger().info("AuthMe PlayerCache reflection unavailable; "
                    + "post-join session dialog-skip fallback disabled, but "
                    + "auto.session_autologin still works via getLastIp/getLastLoginTime (" + t + ")");
            playerCache = null;
            pcRemovePlayer = null;
        }

        // AuthMe's own session check. It compares the stored session against the
        // account's last IP and login time exactly like /login's session resume,
        // so AuthMeBia does not have to keep a second, subtly different copy.
        try {
            Object authMePlugin = api.getClass().getMethod("getPlugin").invoke(api);
            java.lang.reflect.Field injField = authMePlugin.getClass().getDeclaredField("injector");
            injField.setAccessible(true);
            Object injector = injField.get(authMePlugin);
            Method getSingleton = Class.forName("ch.jalu.injector.Injector").getMethod("getSingleton", Class.class);

            Class<?> sessionClass = Class.forName("fr.xephi.authme.service.SessionService");
            sessionService = getSingleton.invoke(injector, sessionClass);
            sessionHasValid = sessionClass.getMethod("hasValidSession", String.class, String.class);
        } catch (Throwable t) {
            plugin.getLogger().info("AuthMe SessionService reflection unavailable; "
                    + "auto.session_autologin falls back to its own last-login comparison (" + t + ")");
            sessionService = null;
        }

        try {
            Object authMePlugin = api.getClass().getMethod("getPlugin").invoke(api);
            java.lang.reflect.Field injField = authMePlugin.getClass().getDeclaredField("injector");
            injField.setAccessible(true);
            Object injector = injField.get(authMePlugin);
            Method getSingleton = Class.forName("ch.jalu.injector.Injector").getMethod("getSingleton", Class.class);
            Class<?> emailSvcClass = Class.forName("fr.xephi.authme.mail.EmailService");
            emailService = getSingleton.invoke(injector, emailSvcClass);
            emailHasAllInfo = emailSvcClass.getMethod("hasAllInformation");
            emailSendVerification = emailSvcClass.getMethod("sendVerificationMail", String.class, String.class, String.class);
            Class<?> authClass = Class.forName("fr.xephi.authme.data.auth.PlayerAuth");
            dsUpdateEmail = Class.forName("fr.xephi.authme.datasource.DataSource")
                    .getMethod("updateEmail", authClass);
            authSetEmail = authClass.getMethod("setEmail", String.class);
        } catch (Throwable t) {
            plugin.getLogger().info("AuthMe email reflection unavailable; email verification disabled (" + t + ")");
            emailService = null;
        }

        try {
            Object authMePlugin = api.getClass().getMethod("getPlugin").invoke(api);
            java.lang.reflect.Field injField = authMePlugin.getClass().getDeclaredField("injector");
            injField.setAccessible(true);
            Object injector = injField.get(authMePlugin);
            Method getSingleton = Class.forName("ch.jalu.injector.Injector").getMethod("getSingleton", Class.class);

            Class<?> vcClass = Class.forName("fr.xephi.authme.data.VerificationCodeManager");
            verificationCodeManager = getSingleton.invoke(injector, vcClass);
            vcIsVerificationRequired = vcClass.getMethod("isVerificationRequired", Player.class);
            vcVerify = vcClass.getMethod("verify", String.class);
        } catch (Throwable t) {
            plugin.getLogger().info("AuthMe unregister verification unavailable; using AuthMe's chat flow (" + t + ")");
            verificationCodeManager = null;
        }

        try {
            Object authMePlugin = api.getClass().getMethod("getPlugin").invoke(api);
            java.lang.reflect.Field injField = authMePlugin.getClass().getDeclaredField("injector");
            injField.setAccessible(true);
            Object injector = injField.get(authMePlugin);
            Method getSingleton = Class.forName("ch.jalu.injector.Injector").getMethod("getSingleton", Class.class);

            Class<?> totpClass = Class.forName("fr.xephi.authme.security.totp.TotpAuthenticator");
            totpAuthenticator = getSingleton.invoke(injector, totpClass);

            Class<?> playerAuthClass = Class.forName("fr.xephi.authme.data.auth.PlayerAuth");
            totpCheckCode = totpClass.getMethod("checkCode", playerAuthClass, String.class);
            authGetTotpKey = playerAuthClass.getMethod("getTotpKey");
        } catch (Throwable t) {
            plugin.getLogger().warning("AuthMe TOTP reflection unavailable; "
                    + "2FA cannot be enforced (" + t + ")");
            totpAuthenticator = null;
        }

        // AuthMe's own brute-force protection. Delegating to it is what makes
        // the dialog login behave like /login: the failure counter, the tempban
        // and the login captcha are the exact ones AuthMe already configured.
        try {
            Object authMePlugin = api.getClass().getMethod("getPlugin").invoke(api);
            java.lang.reflect.Field injField = authMePlugin.getClass().getDeclaredField("injector");
            injField.setAccessible(true);
            Object injector = injField.get(authMePlugin);
            Method getSingleton = Class.forName("ch.jalu.injector.Injector").getMethod("getSingleton", Class.class);

            Class<?> tempbanClass = Class.forName("fr.xephi.authme.data.TempbanManager");
            tempbanManager = getSingleton.invoke(injector, tempbanClass);
            tempbanIncrease = tempbanClass.getMethod("increaseCount", String.class, String.class);
            tempbanReset = tempbanClass.getMethod("resetCount", String.class, String.class);
            tempbanShould = tempbanClass.getMethod("shouldTempban", String.class);
            tempbanApply = tempbanClass.getMethod("tempbanPlayer", Player.class);

            Class<?> captchaClass = Class.forName("fr.xephi.authme.data.captcha.LoginCaptchaManager");
            loginCaptchaManager = getSingleton.invoke(injector, captchaClass);
            captchaIncrease = captchaClass.getMethod("increaseLoginFailureCount", String.class);
            captchaRequiredMethod = captchaClass.getMethod("isCaptchaRequired", String.class);
            captchaReset = captchaClass.getMethod("resetLoginFailureCount", String.class);
        } catch (Throwable t) {
            plugin.getLogger().info("AuthMe tempban/captcha reflection unavailable; "
                    + "dialog logins fall back to AuthMeBia's own attempt counters (" + t + ")");
            tempbanManager = null;
            loginCaptchaManager = null;
        }

        // Password validation + message translation, so the dialog rejects
        // exactly the passwords AuthMe's /register would reject.
        try {
            Object authMePlugin = api.getClass().getMethod("getPlugin").invoke(api);
            java.lang.reflect.Field injField = authMePlugin.getClass().getDeclaredField("injector");
            injField.setAccessible(true);
            Object injector = injField.get(authMePlugin);
            Method getSingleton = Class.forName("ch.jalu.injector.Injector").getMethod("getSingleton", Class.class);

            Class<?> validationClass = Class.forName("fr.xephi.authme.service.ValidationService");
            validationService = getSingleton.invoke(injector, validationClass);
            validatePassword = validationClass.getMethod("validatePassword", String.class, String.class);

            Class<?> resultClass = Class.forName("fr.xephi.authme.service.ValidationService$ValidationResult");
            validationHasError = resultClass.getMethod("hasError");
            validationMessageKey = resultClass.getMethod("getMessageKey");
            validationArgs = resultClass.getMethod("getArgs");

            Class<?> messagesClass = Class.forName("fr.xephi.authme.message.Messages");
            messages = getSingleton.invoke(injector, messagesClass);
            messagesRetrieveSingle = messagesClass.getMethod("retrieveSingle",
                    String.class, Class.forName("fr.xephi.authme.message.MessageKey"), String[].class);
        } catch (Throwable t) {
            plugin.getLogger().info("AuthMe password validation reflection unavailable; "
                    + "dialog passwords are only checked for length (" + t + ")");
            validationService = null;
        }
    }

    /**
     * Runs AuthMe's own password rules against a password chosen in a dialog.
     *
     * @return null when the password is acceptable, otherwise the message to
     *         show the player (AuthMe's translated text when available)
     */
    public String validatePasswordFor(String name, String password) {
        if (password == null) return null;
        if (validationService != null && validatePassword != null) {
            try {
                Object result = validatePassword.invoke(validationService, password, name);
                if (!(boolean) validationHasError.invoke(result)) return null;
                Object key = validationMessageKey.invoke(result);
                Object args = validationArgs.invoke(result);
                if (messages != null && messagesRetrieveSingle != null && key != null) {
                    String text = (String) messagesRetrieveSingle.invoke(messages, name,
                            key, args == null ? new String[0] : (String[]) args);
                    if (text != null && !text.isBlank()) return stripLegacyColors(text);
                }
                return plugin.lang().errorPasswordTooWeak();
            } catch (Throwable ignored) {
            }
        }
        return fallbackValidatePassword(password);
    }

    /**
     * AuthMe messages use the legacy {@code &c} colour syntax; the dialog
     * renders MiniMessage, where those codes would appear literally.
     */
    private static String stripLegacyColors(String text) {
        return text.replaceAll("(?i)[&\u00a7][0-9a-fk-or]", "").trim();
    }

    private String fallbackValidatePassword(String password) {
        if (password.length() < 4) return plugin.lang().errorPasswordTooWeak();
        return null;
    }

    /**
     * Mirrors the bookkeeping AuthMe's own login path does for a wrong
     * password: it feeds both the tempban counter and the login captcha
     * counter, so brute-force protection works across reconnects.
     */
    public void recordLoginFailure(String ip, String name) {
        if (ip == null || ip.isBlank() || name == null) return;
        String account = name.toLowerCase(java.util.Locale.ROOT);
        try {
            if (tempbanIncrease != null) tempbanIncrease.invoke(tempbanManager, ip, account);
        } catch (Throwable ignored) {
        }
        try {
            if (captchaIncrease != null) captchaIncrease.invoke(loginCaptchaManager, account);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Mirrors AuthMe's counter reset after a successful login.
     */
    public void resetLoginFailures(String ip, String name) {
        if (name == null) return;
        String account = name.toLowerCase(java.util.Locale.ROOT);
        try {
            if (tempbanReset != null && ip != null) tempbanReset.invoke(tempbanManager, ip, account);
        } catch (Throwable ignored) {
        }
        try {
            if (captchaReset != null) captchaReset.invoke(loginCaptchaManager, account);
        } catch (Throwable ignored) {
        }
    }

    /**
     * @return true when AuthMe's tempban threshold for this IP has been reached
     */
    public boolean shouldTempban(String ip) {
        if (tempbanShould == null || ip == null || ip.isBlank()) return false;
        try {
            return (boolean) tempbanShould.invoke(tempbanManager, ip);
        } catch (Throwable t) {
            return false;
        }
    }

    public void applyTempban(Player player) {
        if (tempbanApply == null || player == null) return;
        try {
            tempbanApply.invoke(tempbanManager, player);
        } catch (Throwable t) {
            plugin.getLogger().warning("tempbanPlayer failed for " + player.getName() + ": " + t.getMessage());
        }
    }

    /**
     * @return true when AuthMe wants a login captcha for this account
     */
    public boolean isLoginCaptchaRequired(String name) {
        if (captchaRequiredMethod == null || name == null) return false;
        try {
            return (boolean) captchaRequiredMethod.invoke(loginCaptchaManager,
                    name.toLowerCase(java.util.Locale.ROOT));
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Whether AuthMe's TOTP backend could be bound. When it could not, no
     * account can be verified against a TOTP key, so the caller must not
     * silently treat "unknown" as "2FA not enabled".
     */
    public boolean totpBackendAvailable() {
        return totpAuthenticator != null && dataSource != null && dsGetAuth != null && authGetTotpKey != null;
    }

    /**
     * Length of AuthMe's tempban, in seconds, taken from AuthMe's own config.
     * Falls back to 8 hours (AuthMe's default) when the key is unreadable.
     */
    public long tempbanLengthSeconds() {
        ensureAuthMeConfigFresh();
        long minutes = cachedTempbanLengthMinutes;
        if (minutes <= 0) minutes = 480;
        return minutes * 60L;
    }

    public boolean authMeTempbanEnabled() {
        ensureAuthMeConfigFresh();
        return cachedTempbanEnabled;
    }

    /** Whether AuthMe's own login captcha is switched on in AuthMe's config. */
    public boolean authMeCaptchaEnabled() {
        ensureAuthMeConfigFresh();
        return debugCaptchaOverride != null ? debugCaptchaOverride : cachedAuthMeCaptchaEnabled;
    }

    /**
     * Applies AuthMe's tempban to an IP without a Player object (used on the
     * pre-join path, where only a configuration connection exists).
     */
    public void tempbanIp(String ip, String reason) {
        if (ip == null || ip.isBlank()) return;
        plugin.ipGuard().ban(ip, tempbanLengthSeconds(), reason);
    }

    /**
     * Records a wrong password in AuthMe's own counters and returns the
     * disconnect message when AuthMe has reached its tempban threshold.
     *
     * <p>Returns {@code null} when the caller should keep the player connected
     * and let them retry. This is what makes the dialog login honour
     * {@code Security.tempban.*} across reconnects instead of only counting
     * attempts inside one dialog session.</p>
     */
    public net.kyori.adventure.text.Component registerWrongPassword(String name, String ip) {
        recordLoginFailure(ip, name);
        if (!authMeTempbanEnabled()) return null;
        if (!shouldTempban(ip)) return null;
        tempbanIp(ip, plugin.lang().ipBanReason(ip));
        return plugin.lang().disconnectIpBanned(name, ip);
    }

    public void refreshAuthMeConfigCache() {
        debugCaptchaOverride = null;
        debugEmailOverride = null;

        org.bukkit.plugin.Plugin authme = plugin.getServer().getPluginManager().getPlugin("AuthMe");
        if (authme == null) authme = plugin.getServer().getPluginManager().getPlugin("AuthMeReloaded");
        if (authme == null) {
            cachedBlindEffectEnabled = false;
            cachedAuthMeCaptchaEnabled = false;
            cachedTempbanEnabled = false;
            cachedPremiumEnabled = false;
            cachedSessionsEnabled = false;
            cachedMaxRegPerIp = 0;
            cachedConfigLastModified = -1L;
            return;
        }

        File file = new File(authme.getDataFolder(), "config.yml");
        if (!file.exists()) {
            cachedBlindEffectEnabled = false;
            cachedAuthMeCaptchaEnabled = false;
            cachedTempbanEnabled = false;
            cachedPremiumEnabled = false;
            cachedSessionsEnabled = false;
            cachedMaxRegPerIp = 0;
            cachedConfigLastModified = -1L;
            return;
        }

        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

            if (yaml.isSet("settings.applyBlindEffect")) {
                cachedBlindEffectEnabled = yaml.getBoolean("settings.applyBlindEffect", false);
            } else {
                cachedBlindEffectEnabled = yaml.getBoolean("applyBlindEffect", false);
            }

            cachedSessionsEnabled = yaml.getBoolean("settings.sessions.enabled", false);
            cachedSessionTimeoutMinutes = yaml.getLong("settings.sessions.timeout", 10);
            cachedAuthMeCaptchaEnabled = yaml.getBoolean("Security.captcha.useCaptcha", false);
            cachedTempbanEnabled = yaml.getBoolean("Security.tempban.enableTempban", false);
            cachedTempbanLengthMinutes = yaml.getLong("Security.tempban.tempbanLength", 480L);
            cachedPremiumEnabled = yaml.getBoolean("settings.enablePremium", false);
            cachedMaxRegPerIp = yaml.getInt("settings.restrictions.maxRegPerIp", 1);
            cachedConfigLastModified = file.lastModified();
        } catch (Exception e) {
            plugin.getLogger().warning("Could not read AuthMe config.yml: " + e.getMessage());
            cachedBlindEffectEnabled = false;
            cachedAuthMeCaptchaEnabled = false;
            cachedTempbanEnabled = false;
            cachedPremiumEnabled = false;
        }
    }
    private void ensureAuthMeConfigFresh() {
        org.bukkit.plugin.Plugin authme = plugin.getServer().getPluginManager().getPlugin("AuthMe");
        if (authme == null) authme = plugin.getServer().getPluginManager().getPlugin("AuthMeReloaded");
        if (authme == null) return;

        File file = new File(authme.getDataFolder(), "config.yml");
        long onDisk = file.exists() ? file.lastModified() : -1L;
        if (onDisk != cachedConfigLastModified) {
            refreshAuthMeConfigCache();
        }
    }

    @EventHandler
    public void onConfigure(AsyncPlayerConnectionConfigureEvent event) {
        if (!plugin.cfg().dialogEnabled()) return;
        if (!plugin.cfg().dialogPreSpawn()) return;

        PlayerConfigurationConnection connection = event.getConnection();
        String name = connection.getProfile().getName();
        UUID uuid = connection.getProfile().getId();
        if (name == null || uuid == null) return;

        // Hold this name from the start of the pre-join dialog until the player actually
        // joins. A second connection using the same name (offline-mode UUIDs are
        // name-derived) is disconnected instead of being able to take over this
        // connection's pending state.
        PrejoinClaim.Session session = prejoinClaims.acquire(name, connection, prejoinClaimTtlMillis());
        if (session == null) {
            connection.disconnect(plugin.lang().disconnectAlreadyConnecting(IpGuard.resolveIp(connection)));
            return;
        }
        try {
            if (plugin.biaList().isBypassed(uuid)) {
                return;
            }

            // FastLogin verifies the identity after the player has joined and then
            // logs them in through AuthMe. A pre-join dialog would block the player
            // before that can happen, so the whole dialog moves to post-join.
            if (plugin.cfg().fastloginEnabled()) {
                return;
            }

            if (isPremiumSkip(uuid, name)) {
                return;
            }

            if (plugin.cfg().sessionAutologinEnabled()
                    && isSessionEligibleByLastLogin(name, IpGuard.resolveIp(connection))) {
                return;
            }

            UUID autoLoginJavaUuid = resolveAutoLoginJavaUuid(uuid, name);
            if (autoLoginJavaUuid != null) {
                session.setAutoLogin(true);
                return;
            }

            Cfg cfg = resolveEffectiveCfg(uuid);
            Lang lang = plugin.lang();

            if (!Version.supportsDialogs(uuid, null, cfg.dialogMinProtocolVersion())) {
                return;
            }

            String ip = IpGuard.resolveIp(connection);

            java.util.concurrent.atomic.AtomicBoolean authed = new java.util.concurrent.atomic.AtomicBoolean(false);
            if (cfg.loginTimeoutEnabled() && cfg.loginTimeoutSeconds() > 0) {
                scheduleDisconnect(connection, authed, cfg.loginTimeoutKickMessage(), cfg.loginTimeoutSeconds());
            }

            if (captchaRequired(cfg, uuid)) {
                boolean verified = Captcha.showCaptchaBlocking(connection, cfg, lang, plugin.captcha());
                if (!verified) {
                    connection.disconnect(lang.disconnectVerificationFailed(ip));
                    return;
                }
                plugin.captcha().markTrusted(uuid, cfg.captchaTrustDurationSeconds());
            }

            boolean registered = isRegisteredByName(name);

            if (registered && plugin.recoverStore().isFlagged(uuid)) {
                String newPass = Recover.showRecoverBlocking(connection, cfg);
                if (newPass == null) {
                    connection.disconnect(lang.disconnectLoginFailed(ip));
                    return;
                }
                changePassword(name, newPass);
                plugin.recoverStore().clear(uuid);
                session.setRecovered(true);
                showPrejoinScreensBlocking(connection, name);
                if (!ConnectionState.isConnected(connection)) return;
                session.setForceLogin(true);
                authed.set(true);
                return;
            }

            if (!registered) {
                String password = Register.showRegisterBlocking(connection, cfg, lang);
                if (password == null) {
                    connection.disconnect(lang.disconnectRegistrationCancelled(ip));
                    return;
                }
                // Mirror of AuthMe's PaperDialogFlowListener check: same
                // settings.restrictions.maxRegPerIp, same loopback exemption.
                // authme.allowmultipleaccounts cannot be checked on a
                // configuration connection, so the check is also repeated
                // later at actual account creation where a Player exists.
                ensureAuthMeConfigFresh();
                if (cachedMaxRegPerIp > 0 && ip != null && !isLoopbackIp(ip)) {
                    java.util.List<String> other = getAuthsByIp(ip);
                    if (other == null) {
                        plugin.getLogger().severe("Cannot read the accounts registered from " + ip
                                + ", so AuthMe's maxRegPerIp limit cannot be enforced. Refusing the registration.");
                        connection.disconnect(lang.disconnectRegistrationUnavailable(ip));
                        return;
                    }
                    if (other.size() >= cachedMaxRegPerIp) {
                        connection.disconnect(lang.disconnectMaxRegistrationExceeded(ip, cachedMaxRegPerIp,
                                other.size(), String.join(", ", other)));
                        return;
                    }
                }
                session.setRegisterPassword(password);

                if (cfg.ruleEnabled()) {
                    boolean agreed = Rule.showRuleBlocking(connection, cfg);
                    if (!agreed) {
                        connection.disconnect(lang.disconnectMustAgreeRules(ip));
                        session.clearRegisterPassword();
                        return;
                    }
                }

                showPrejoinScreensBlocking(connection, name);
                if (!ConnectionState.isConnected(connection)) return;
                session.setForceLogin(true);
                authed.set(true);
            } else {
                net.kyori.adventure.text.Component failure = Login.showLoginBlocking(connection, name, cfg, lang, this,
                        plugin.ipGuard(), ip);
                if (failure != null) {
                    connection.disconnect(failure);
                } else {
                    showPrejoinScreensBlocking(connection, name);
                    if (!ConnectionState.isConnected(connection)) return;
                    session.setForceLogin(true);
                    authed.set(true);
                }
            }
        } finally {
            // If the connection died during a blocking dialog, drop its session and claim
            // now. Otherwise keep both until onJoin consumes the state and releases the
            // claim; PlayerConnectionCloseEvent is the safety net for a disconnect in the
            // hand-off window. Releasing the claim here would let another same-name
            // connection take over the pre-join state.
            if (!ConnectionState.isConnected(connection)) {
                prejoinClaims.retire(connection);
            }
        }
    }

    private void showPrejoinScreensBlocking(PlayerConfigurationConnection conn, String playerName) {
        UUID uuid = conn.getProfile().getId();
        Cfg.withPlayerContext(playerName, () -> {
            for (CustomScreen screen : customScreensFor(CustomScreen.Trigger.PREJOIN, uuid)) {
                if (!ConnectionState.isConnected(conn)) break;
                CustomScreen.showCustomScreenBlocking(conn, screen, playerName);
            }
        });
    }

    private void showPostJoinScreens(Player player) {
        if (player == null || !player.isOnline() || !plugin.cfg().dialogEnabled()) return;
        UUID uuid = player.getUniqueId();
        if (plugin.biaList().isBypassed(uuid)) return;
        if (!postJoinScreensHandled.add(uuid)) return;
        Cfg.withPlayerContext(player.getName(), () -> {
            List<CustomScreen> screens = customScreensFor(CustomScreen.Trigger.POSTJOIN, uuid);
            showPostJoinScreen(player, screens, 0);
        });
    }

    private void showPostJoinScreen(Player player, List<CustomScreen> screens, int index) {
        if (!player.isOnline() || index >= screens.size()) return;
        CustomScreen screen = screens.get(index);
        Runnable next = index + 1 < screens.size()
                ? () -> {
                    if (player.isOnline()) showPostJoinScreen(player, screens, index + 1);
                }
                : null;
        CustomScreen.showCustomScreen(player, screen, player.getName(), next);
    }

    private List<CustomScreen> customScreensFor(CustomScreen.Trigger trigger, UUID uuid) {
        List<CustomScreen> result = new ArrayList<>();
        for (CustomScreen screen : plugin.cfg().customScreens()) {
            if (!screen.enabled()) continue;
            if (screen.trigger() != trigger) continue;
            if (CustomScreen.isAutoDismissedFor(screen, uuid)) continue;
            result.add(screen);
        }
        return result;
    }

    private boolean captchaRequired(Cfg cfg, UUID uuid) {
        if (!cfg.captchaEnabled()) return false;
        boolean authMeCaptchaActive = debugCaptchaOverride != null
                ? debugCaptchaOverride
                : cachedAuthMeCaptchaEnabled;
        if (!authMeCaptchaActive) return false;
        return !plugin.captcha().isTrusted(uuid);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        firstJoinSessions.put(uuid, !player.hasPlayedBefore());
        if (isRegisteredByName(player.getName())) {
            unregisteredAtJoin.remove(uuid);
        } else {
            unregisteredAtJoin.add(uuid);
        }
        firstRegistrationDone.remove(uuid);
        registrationFirstJoin.remove(uuid);
        // A recover flag that lapsed while the server was running must not
        // still redirect this login to the reset dialog.
        plugin.recoverStore().sweepExpired();
        // registrationNotified is cleared on quit and on unregister; keeping it
        // here would let a registration reported during the join event be
        // announced twice by a later callback.
        if (pendingRegistrationNotify.remove(uuid)) {
            notifyRegistration(player);
        }

        // Consume this connection's pre-join session once, then release the name.
        // The state no longer has to be trusted to a UUID that an offline-mode
        // connection with the same name could reuse: it was created for exactly one
        // configuration connection, and a later connection opens a new session.
        PrejoinClaim.PendingState pending = prejoinClaims.consume(player.getName());
        if (pending.recovered()) {
            recoveredThisSession.add(uuid);
        }

        if (pending.autoLogin()) {
            runAsync(() -> completeAutoLogin(player));
            return;
        }

        String pendingPassword = pending.registerPassword();
        if (pendingPassword != null) {
            boolean doLogin = pending.forceLogin();
            if (doLogin) {
                if (pending.email() != null) pendingEmail.put(uuid, pending.email());
                if (pending.emailVerified()) pendingEmailVerified.add(uuid);
            }
            boolean numeric = plugin.cfg().authMode() != Mode.PASSWORD;
            if (numeric) {
                runAsync(() -> {
                    if (doLogin) {
                        registerAndLoginNumeric(player, pendingPassword);
                    } else {
                        net.kyori.adventure.text.Component kick =
                                checkMaxRegistrationPerIp(player.getName(), Util.ipOf(player), player);
                        if (kick != null) {
                            player.kick(kick);
                            return;
                        }
                        String weak = validatePasswordFor(player.getName(), pendingPassword);
                        if (weak != null) {
                            plugin.getLogger().warning("Rejected PIN/slider registration for "
                                    + player.getName() + ": " + weak);
                            player.kick(net.kyori.adventure.text.Component.text(weak));
                            return;
                        }
                        if (!registerPlayerNoValidation(player.getName(), pendingPassword)) {
                            plugin.getLogger().warning("registerPlayer (PIN/slider) failed for " + player.getName());
                        }
                    }
                });
            } else if (doLogin) {
                registerAndLogin(player, pendingPassword);
            }
            return;
        } else if (pending.forceLogin()) {
            login(player);
        }

        boolean authenticated = isAuthenticated(player);
        // FastLogin/FastLoginPlus verify the identity after join and log the player
        // in through AuthMe. Give them that window before deciding to show a dialog,
        // otherwise every premium/Bedrock player would be asked to log in manually.
        if (!authenticated && plugin.cfg().fastloginEnabled() && !plugin.biaList().isBypassed(uuid)) {
            awaitFastLogin(player);
            return;
        }
        showPostJoinDecision(player, authenticated, false);
    }

    /**
     * Waits for FastLogin's force-login to land, then falls back to the normal
     * post-join decision if it did not (cracked player, FastLogin not verifying
     * this connection, or AuthMe refusing the login).
     */
    private void awaitFastLogin(Player player) {
        runLater(player, () -> {
            if (!player.isOnline()) return;
            boolean authenticated = isAuthenticated(player);
            if (authenticated) {
                schedulePostJoinScreens(player);
                return;
            }
            showPostJoinDecision(player, false, true);
        }, FASTLOGIN_WAIT_TICKS);
    }

    private void showPostJoinDecision(Player player, boolean authenticated, boolean forcePostJoin) {
        UUID uuid = player.getUniqueId();
        // `isSessionAuthenticated` is deliberately not consulted here: it reads the
        // same name-keyed PlayerCache as `isAuthenticated` above, so it adds nothing
        // to the decision while looking like an independent session check. The
        // session shortcut is `isSessionEligibleByLastLogin` below, which compares
        // the stored session against this connection's IP.
        boolean sessionSkip = plugin.cfg().sessionAutologinEnabled()
                && isSessionEligibleByLastLogin(player.getName(), Util.ipOf(player));
        // In FastLogin mode the built-in premium skip must not decide anything:
        // FastLogin is the one that verifies the identity, and a premium UUID
        // match alone would leave the player with neither a login nor a dialog.
        boolean premiumSkip = !plugin.cfg().fastloginEnabled()
                && isPremiumSkip(uuid, player.getName());
        if (plugin.cfg().dialogEnabled() && (!plugin.cfg().dialogPreSpawn() || forcePostJoin)
                && !plugin.biaList().isBypassed(uuid)
                && !premiumSkip
                && !sessionSkip
                && !authenticated) {
            showPostJoinAuth(player);
        } else if (authenticated) {
            schedulePostJoinScreens(player);
        } else if (!plugin.biaList().isBypassed(uuid)
                && !sessionSkip
                && !premiumSkip) {
            showAuthNotice(player, resolveEffectiveCfg(uuid), !isRegisteredByName(player.getName()));
        }
    }

    /**
     * Shows the configurable "you still have to authenticate" title/subtitle.
     * Kept separate from the dialogs so it also works with
     * {@code dialog.enabled: false}, where AuthMe's chat commands are used.
     */
    private void showAuthNotice(Player player, Cfg cfg, boolean register) {
        if (player == null || !player.isOnline()) return;
        plugin.authNotices().show(player, cfg, register);
    }

    private void schedulePostJoinScreens(Player player) {
        if (player == null || !player.isOnline()) return;
        runLater(player, () -> {
            if (player.isOnline() && isAuthenticated(player)) {
                showPostJoinScreens(player);
            }
        }, 2L);
    }

    private void showPostJoinAuth(Player player) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        if (!plugin.cfg().dialogEnabled() || plugin.biaList().isBypassed(uuid)) return;
        if (isAuthenticated(player)) return;

        Cfg cfg = resolveEffectiveCfg(uuid);
        boolean registered = isRegisteredByName(player.getName());
        boolean recover = registered && plugin.recoverStore().isFlagged(uuid);
        boolean dialogsSupported = Version.supportsDialogs(uuid, player, cfg.dialogMinProtocolVersion());
        boolean numericMode = cfg.authMode() == Mode.PIN || cfg.authMode() == Mode.SLIDER;

        showAuthNotice(player, cfg, !registered);

        if (dialogsSupported) {
            runOnPlayer(player, () -> {
                if (!player.isOnline() || isAuthenticated(player)) return;
                if (recover) {
                    Recover.showRecoverIngame(player, cfg, this, () -> {
                        plugin.recoverStore().clear(uuid);
                        if (!isAuthenticated(player)) {
                            recoveredThisSession.add(uuid);
                            runAsync(() -> login(player));
                        }
                    });
                } else if (registered) {
                    Login.showLoginIngame(player, cfg, plugin.lang(), this, plugin.ipGuard());
                } else {
                    Register.showRegisterIngame(player, cfg, plugin.lang(), this);
                }
                if (plugin.cfg().loginTimeoutEnabled()) startPostSpawnTimeout(player);
            });
        } else if (numericMode) {
            runOnPlayer(player, () -> {
                if (!player.isOnline() || isAuthenticated(player)) return;
                if (recover) {
                    Recover.showRecoverInventoryFallback(player, cfg, this, () -> {
                        plugin.recoverStore().clear(uuid);
                        if (!isAuthenticated(player)) {
                            recoveredThisSession.add(uuid);
                            runAsync(() -> login(player));
                        }
                    });
                } else if (registered) {
                    Login.showLoginInventoryFallback(player, cfg, plugin.lang(), this, plugin.ipGuard());
                } else {
                    Register.showRegisterInventoryFallback(player, cfg, plugin.lang(), this);
                }
                if (plugin.cfg().loginTimeoutEnabled()) startPostSpawnTimeout(player);
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeLogin(LoginEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        boolean biaInitiated = pendingLoginFutures.containsKey(uuid);
        completeFuture(pendingLoginFutures, uuid, true);
        // Some AuthMe registration paths (notably the registerPlayer API) do
        // not fire RegisterEvent. A successful login for a player who was
        // unregistered when they joined is therefore also a registration.
        if (unregisteredAtJoin.contains(uuid) && isRegisteredByName(player.getName())) {
            unregisteredAtJoin.remove(uuid);
            notifyRegistration(player);
        }
        if (!biaInitiated) {
            closeAuthDialog(player);
        }
        plugin.authNotices().clear(player);
        queueTitleTrigger(player, "is_login");
        queueTitleTrigger(player, Boolean.TRUE.equals(firstJoinSessions.get(uuid))
                ? "is_firstjoin" : "is_rejoin");
        if (recoveredThisSession.remove(uuid)) {
            queueTitleTrigger(player, "is_recover");
        }
        schedulePostJoinScreens(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeFailedLogin(FailedLoginEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        completeFuture(pendingLoginFutures, player.getUniqueId(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeRegister(RegisterEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        registeredThisSession.add(player.getUniqueId());
        plugin.authNotices().clear(player);
        queueTitleTrigger(player, "is_registed");
        notifyRegistration(player);
        schedulePostJoinScreens(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeLogout(LogoutEvent event) {
        Player player = event.getPlayer();
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        pendingTitleTriggers.remove(uuid);
        titleFlushScheduled.remove(uuid);
        firstJoinSessions.remove(uuid);
        registeredThisSession.remove(uuid);
        pendingRegistrationNotify.remove(uuid);
        registrationNotified.remove(uuid);
        registrationFirstJoin.remove(uuid);
        pendingEmail.remove(uuid);
        pendingEmailVerified.remove(uuid);
        Unregister.clearSession(uuid);
        postJoinScreensHandled.remove(uuid);
        recoveredThisSession.remove(uuid);
        loginTimeoutGenerations.merge(uuid, 1L, Long::sum);
        plugin.titles().cancel(player);
        queueTitleTrigger(player, "is_logout");
        runOnPlayer(player, () -> {
            if (!player.isOnline() || isAuthenticated(player)) return;
            closeDialog(player);
            if (plugin.cfg().dialogEnabled() && !plugin.biaList().isBypassed(uuid)) {
                showPostJoinAuth(player);
            } else {
                showAuthNotice(player, resolveEffectiveCfg(uuid), false);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeUnregisterByPlayer(UnregisterByPlayerEvent event) {
        handleAuthMeUnregister(event.getPlayer());
    }

    /**
     * AuthMe sends a verification code in chat and asks the player to run
     * /email code when an account with a stored email uses /unreg. Replace
     * that with a dialog, then verify the account password directly and
     * remove the account, so the password never has to be replayed as a
     * command.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onUnregisterCommand(PlayerCommandPreprocessEvent event) {
        if (!plugin.cfg().emailUnregisterVerify()) return;
        if (!plugin.cfg().dialogEnabled()) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String password = unregisterPassword(event.getMessage());
        if (password == null) return;
        if (!isAuthenticated(player)) return;
        if (plugin.biaList().isBypassed(uuid)) return;
        if (!Version.supportsDialogs(uuid, player, plugin.cfg().dialogMinProtocolVersion())) return;
        if (!isUnregisterVerificationRequired(player)) return;
        String email = getStoredEmail(player.getName());
        if (email == null || email.isBlank()) return;
        event.setCancelled(true);
        Unregister.start(player, plugin.cfg(), plugin.lang(), this, plugin.ipGuard(), password);
    }

    /**
     * Returns the password argument when the message is /unreg or /unregister
     * (also namespaced forms such as authme:unreg), else null.
     */
    private static String unregisterPassword(String message) {
        if (message == null) return null;
        String command = message.startsWith("/") ? message.substring(1) : message;
        command = command.trim();
        if (command.isEmpty()) return null;
        int space = command.indexOf(' ');
        String name = (space < 0 ? command : command.substring(0, space)).toLowerCase(java.util.Locale.ROOT);
        int colon = name.indexOf(':');
        if (colon >= 0) {
            // Only intercept AuthMe's own namespaced command; leave other
            // plugins' commands that happen to use the same name alone.
            if (!name.substring(0, colon).equals("authme")) return null;
            name = name.substring(colon + 1);
        }
        if (!name.equals("unreg") && !name.equals("unregister")) return null;
        String args = space < 0 ? "" : command.substring(space).trim();
        // AuthMe's command needs the password argument; without it AuthMe
        // only shows the usage message, so don't send a code for that.
        if (args.isEmpty()) return null;
        return args;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAuthMeUnregisterByAdmin(UnregisterByAdminEvent event) {
        Player player = event.getPlayer();
        if (player == null && event.getPlayerName() != null) {
            player = plugin.getServer().getPlayerExact(event.getPlayerName());
        }
        handleAuthMeUnregister(player);
    }

    private void handleAuthMeUnregister(Player player) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        AuthInput.clearSession(uuid);
        EmailVerify.clearEmailSession(uuid);
        Unregister.clearSession(uuid);
        com.authmebia.dialog.shared.InventoryAuthInput.clearSession(uuid);
        pendingEmail.remove(uuid);
        pendingEmailVerified.remove(uuid);
        registeredThisSession.remove(uuid);
        unregisteredAtJoin.add(uuid);
        pendingRegistrationNotify.remove(uuid);
        registrationNotified.remove(uuid);
        registrationFirstJoin.remove(uuid);
        pendingTitleTriggers.remove(uuid);
        titleFlushScheduled.remove(uuid);
        postJoinScreensHandled.remove(uuid);
        recoveredThisSession.remove(uuid);
        loginTimeoutGenerations.merge(uuid, 1L, Long::sum);
        plugin.recoverStore().clear(uuid);
        Dialoglib.clearEscapeGuard(uuid);
        plugin.authNotices().clear(player);
        runOnPlayer(player, () -> {
            if (!player.isOnline() || isAuthenticated(player)) return;
            closeDialog(player);
            if (!plugin.cfg().dialogEnabled() || plugin.biaList().isBypassed(uuid)) {
                showAuthNotice(player, resolveEffectiveCfg(uuid), true);
                return;
            }
            showPostJoinAuth(player);
        });
    }

    private void closeAuthDialog(Player player) {
        if (player == null || !player.isOnline()) return;
        Dialoglib.clearEscapeGuard(player.getUniqueId());
        runOnPlayer(player, () -> closeDialog(player));
    }

    private void queueTitleTrigger(Player player, String trigger) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        String normalized = TitleScript.normalizeTrigger(trigger);
        if (normalized.isEmpty()) return;
        pendingTitleTriggers.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet()).add(normalized);
        if (titleFlushScheduled.add(uuid)) {
            runLater(player, () -> flushTitleTriggers(player), 2L);
        }
    }

    private void flushTitleTriggers(Player player) {
        UUID uuid = player.getUniqueId();
        titleFlushScheduled.remove(uuid);
        java.util.Set<String> triggers = pendingTitleTriggers.remove(uuid);
        if (triggers == null || triggers.isEmpty() || !player.isOnline()) return;

        List<String> sequence = new ArrayList<>();
        Cfg.withPlayerContext(player.getName(), () -> {
            // The whole sequence is collected before playback so a registration
            // and its immediate LoginEvent do not overwrite each other.
            appendTitleSection(sequence, "dialog.register", triggers, "is_registed");
            appendTitleSection(sequence, "dialog.login", triggers, "is_login");
            if (triggers.contains("is_recover")) {
                appendTitleSection(sequence, "recover", triggers, "is_recover");
            }
        });
        if (!sequence.isEmpty()) plugin.titles().play(player, sequence);
    }

    private void appendTitleSection(List<String> out, String path, java.util.Set<String> triggers,
                                    String defaultTrigger) {
        TitleScript script = plugin.cfg().titleScript(path);
        if (script.isEmpty()) return;
        if (script.hasTriggerFilter() ? script.matchesAny(triggers) : triggers.contains(defaultTrigger)) {
            out.addAll(script.entries());
        }
    }

    private void notifyRegistration(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        if (!player.isOnline()) {
            pendingRegistrationNotify.add(uuid);
            return;
        }
        pendingRegistrationNotify.remove(uuid);
        registeredThisSession.add(uuid);
        unregisteredAtJoin.remove(uuid);
        queueTitleTrigger(player, "is_registed");
        // register_first is for the player's first registration in this join
        // session. After an unregister the same player may register again; that
        // second registration must use the normal "register" section instead of
        // silently reusing (or skipping) the first-registration one.
        //
        // RegisterEvent, the login fallback and finishRegisterLogin all call
        // this method, so cache the decision: otherwise a skipped first call
        // could make the second call fall through to the "register" section.
        boolean firstJoin = registrationFirstJoin.computeIfAbsent(uuid,
                key -> firstRegistrationDone.add(key));
        if (!registrationNotified.add(uuid)) return;
        if (!plugin.cfg().discordNotifyEnabled(firstJoin)) {
            plugin.getLogger().fine("Registration detected for " + player.getName()
                    + " but Discord notifications are disabled (check discord.enabled and "
                    + (firstJoin ? "discord.register_first.enabled" : "discord.register.enabled") + ")");
            return;
        }
        plugin.getLogger().fine("Sending Discord registration notification for "
                + player.getName() + " (" + (firstJoin ? "register_first" : "register") + ")");
        final boolean first = firstJoin;
        runAsync(() -> new com.authmebia.api.Welcome(plugin).handle(player, first));
    }

    private CompletableFuture<Boolean> awaitLogin(Player player, long timeoutMs) {
        return await(pendingLoginFutures, player.getUniqueId(), timeoutMs);
    }

    private CompletableFuture<Boolean> await(Map<UUID, CompletableFuture<Boolean>> map, UUID uuid, long timeoutMs) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        CompletableFuture<Boolean> previous = map.put(uuid, future);
        if (previous != null && !previous.isDone()) {
            previous.complete(false);
        }
        scheduleTimeout(map, uuid, future, timeoutMs);
        return future;
    }

    private void scheduleTimeout(Map<UUID, CompletableFuture<Boolean>> map, UUID uuid,
                                 CompletableFuture<Boolean> future, long timeoutMs) {
        Runnable timeout = () -> {
            if (map.remove(uuid, future)) {
                future.complete(false);
            }
        };
        plugin.scheduler().runDelayedAsync(timeout, timeoutMs);
    }

    private void completeFuture(Map<UUID, CompletableFuture<Boolean>> map, UUID uuid, boolean value) {
        CompletableFuture<Boolean> future = map.remove(uuid);
        if (future != null) {
            future.complete(value);
        }
    }

    private void runOnPlayer(Player player, Runnable task) {
        plugin.scheduler().runOnPlayer(player, task);
    }

    public void runAsync(Runnable task) {
        plugin.scheduler().runAsync(task);
    }

    private void scheduleDisconnect(PlayerConfigurationConnection conn,
                                    java.util.concurrent.atomic.AtomicBoolean authed,
                                    net.kyori.adventure.text.Component message, int seconds) {
        Runnable task = () -> {
            if (!authed.get() && ConnectionState.isConnected(conn)) conn.disconnect(message);
        };
        plugin.scheduler().runDelayedAsyncSeconds(task, seconds);
    }

    /**
     * How long a pre-join name claim stays valid. Derived from the login
     * timeout so a claim can never outlive the flow that created it, with a
     * one-minute grace period for the configuration-to-play hand-off.
     */
    private long prejoinClaimTtlMillis() {
        int seconds = plugin.cfg().loginTimeoutSeconds();
        if (seconds <= 0) seconds = 300;
        return (seconds + 60L) * 1000L;
    }

    private void startPostSpawnTimeout(Player player) {
        int configured = plugin.cfg().loginTimeoutSeconds();
        boolean kick = configured != 0;
        int delaySeconds = configured == 0 ? 60 : configured;
        UUID uuid = player.getUniqueId();
        long generation = loginTimeoutGenerations.merge(uuid, 1L, Long::sum);
        Runnable task = () -> {
            if (!player.isOnline()
                    || generation != loginTimeoutGenerations.getOrDefault(uuid, 0L)
                    || isAuthenticated(player)) return;
            if (kick) {
                player.kick(plugin.cfg().loginTimeoutKickMessage());
            } else {
                Cfg cfg = resolveEffectiveCfg(uuid);
                boolean registered = isRegisteredByName(player.getName());
                if (registered) {
                    Login.showLoginIngame(player, cfg, plugin.lang(), this, plugin.ipGuard());
                } else {
                    Register.showRegisterIngame(player, cfg, plugin.lang(), this);
                }
            }
        };
        plugin.scheduler().runLater(player, task, delaySeconds * 20L);
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        AuthInput.clearSession(uuid);
        EmailVerify.clearEmailSession(uuid);
        Unregister.clearSession(uuid);
        pendingEmail.remove(uuid);
        pendingEmailVerified.remove(uuid);
        firstJoinSessions.remove(uuid);
        firstRegistrationDone.remove(uuid);
        registrationFirstJoin.remove(uuid);
        registeredThisSession.remove(uuid);
        unregisteredAtJoin.remove(uuid);
        pendingRegistrationNotify.remove(uuid);
        pendingTitleTriggers.remove(uuid);
        titleFlushScheduled.remove(uuid);
        registrationNotified.remove(uuid);
        postJoinScreensHandled.remove(uuid);
        recoveredThisSession.remove(uuid);
        loginTimeoutGenerations.remove(uuid);
        plugin.titles().forget(uuid);
        com.authmebia.dialog.Dialoglib.clearEscapeGuard(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onConnectionClose(PlayerConnectionCloseEvent event) {
        // PlayerQuitEvent only exists after the player joined. A connection that closes
        // during login/configuration leaves no quit event, so retire pre-join sessions
        // here. Retire by connection, not by the event's UUID/name: both are shared by
        // every offline-mode connection using the same name, and a refused duplicate
        // connection must not wipe a live connection's session or claim.
        prejoinClaims.retireDeadConnections();
        String name = event.getPlayerName();
        if (name != null) {
            prejoinClaims.releaseIfStale(name);
            discardStaleAuthentication(name);
        }
    }

    /**
     * Drops any authentication AuthMe cached for this name.
     *
     * <p>{@code PlayerCache} is keyed by name, so an entry left behind by a
     * previous connection would make a freshly joined connection look logged in
     * (see {@link #isSessionAuthenticated}). Upstream AuthMe fixes the same bug
     * in {@code PlayerListener#onAsyncPlayerPreLoginEventLowest}; on the versions
     * this plugin supports the fix is not always present, so clear it here.</p>
     */
    private void discardStaleAuthentication(String name) {
        if (pcRemovePlayer == null || playerCache == null || name == null) return;
        try {
            pcRemovePlayer.invoke(playerCache, name.toLowerCase(java.util.Locale.ROOT));
        } catch (Throwable ignored) {
        }
    }

    public void storePreJoinEmail(PlayerConfigurationConnection connection, String email) {
        PrejoinClaim.Session session = prejoinClaims.session(connection);
        if (session != null) {
            session.setEmail(email);
        }
    }

    /** Records that this connection's registration email code was accepted. */
    public void storePreJoinEmailVerified(PlayerConfigurationConnection connection) {
        PrejoinClaim.Session session = prejoinClaims.session(connection);
        if (session != null) {
            session.setEmailVerified(true);
        }
    }

    public boolean isRegisteredByName(String name) {
        try { return (boolean) isRegistered.invoke(api, name); }
        catch (Exception e) { return false; }
    }

    public void login(Player player) {
        runLater(player, () -> doForceLogin(player, false), 5L);
    }

    private void doForceLogin(Player player, boolean welcome) {
        doForceLogin(player, welcome, null);
    }

    private void doForceLogin(Player player, boolean welcome, Runnable onSuccess) {
        UUID uuid = player.getUniqueId();
        CompletableFuture<Boolean> future = awaitLogin(player, AUTH_RESULT_TIMEOUT_MS);
        try {
            forceLogin.invoke(api, player);
        } catch (Exception e) {
            plugin.getLogger().warning("forceLogin failed for " + player.getName() + ": " + e.getMessage());
            completeFuture(pendingLoginFutures, uuid, false);
            return;
        }
        future.thenAccept(ok -> {
            if (!ok) return;
            // Registration can end here: when forceRegister's LoginEvent does not
            // arrive in time, doForceRegister retries with forceLogin. The address
            // collected during registration must still be stored, otherwise the
            // player is asked for it again.
            persistPendingEmail(player);
            runOnPlayer(player, () -> {
                clearBlindEffect(player);
                closeDialog(player);
                showPostJoinScreens(player);
            });
            if (welcome) {
                notifyRegistration(player);
            }
            if (onSuccess != null) {
                onSuccess.run();
            }
        });
    }

    private void runLater(Player player, Runnable task, long ticks) {
        plugin.scheduler().runLater(player, task, ticks);
    }

    private void closeDialog(Player player) {
        try { player.closeDialog(); } catch (Throwable ignored) {}
    }

    public void logout(Player player) {
        try { forceLogout.invoke(api, player); }
        catch (Exception ignored) {}
    }

    public void forceUnregister(Player player) {
        if (player == null || forceUnregister == null) return;
        try { forceUnregister.invoke(api, player); }
        catch (Exception e) {
            plugin.getLogger().warning("forceUnregister failed for " + player.getName() + ": " + e.getMessage());
        }
    }

    public boolean checkPassword(String name, String password) {
        try { return (boolean) checkPassword.invoke(api, name, password); }
        catch (Exception e) { return false; }
    }

    /**
     * Same as {@link #checkPassword(String, String)}, but distinguishes "the
     * password is wrong" from "the check could not be performed at all".
     *
     * <p>The boolean variant returns {@code false} when the reflection call
     * fails, which is fine for a login dialog (deny) but wrong for a caller
     * that has already done something irreversible for a right password.
     * {@code /unreg} uses this one so a missing AuthMe API does not turn a
     * correct password into "Wrong password".</p>
     *
     * @return {@code TRUE}/{@code FALSE} for a real answer, {@code null} when
     *         the check is unavailable
     */
    public Boolean verifyPassword(String name, String password) {
        if (checkPassword == null || api == null || name == null || password == null) return null;
        try {
            return (boolean) checkPassword.invoke(api, name, password);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Sets a new password, applying AuthMe's password rules first.
     *
     * <p>{@code AuthMeApi#changePassword} goes through
     * {@code performPasswordChangeAsAdmin}, which never validates. The dialog
     * flows are the only place a player picks a password outside AuthMe's own
     * commands, so the check has to happen here.</p>
     *
     * @return false when the password was rejected by AuthMe's rules
     */
    public boolean changePassword(String name, String newPassword) {
        if (validatePasswordFor(name, newPassword) != null) {
            plugin.getLogger().info("Rejected password change for " + name
                    + ": it does not satisfy AuthMe's password rules");
            return false;
        }
        try {
            changePassword.invoke(api, name, newPassword);
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("changePassword failed for " + name + ": " + e.getMessage());
            return false;
        }
    }

    public boolean isAuthenticated(Player player) {
        try { return (boolean) isAuthenticated.invoke(api, player); }
        catch (Exception e) { return false; }
    }

    public boolean isFirstJoinSession(UUID uuid) {
        return uuid != null && Boolean.TRUE.equals(firstJoinSessions.get(uuid));
    }

    public boolean wasRegisteredThisSession(UUID uuid) {
        return uuid != null && registeredThisSession.contains(uuid);
    }

    /**
     * Same limit as AuthMe AsyncRegister.isPlayerIpAllowedToRegister.
     * Returns the kick reason when the limit is exceeded, else null.
     *
     * <p>Fails closed: when the account list cannot be read at all the
     * registration is refused instead of silently skipping the limit.</p>
     */
    public net.kyori.adventure.text.Component checkMaxRegistrationPerIp(String name, String ip,
            org.bukkit.entity.Player playerOrNullForPermission) {
        ensureAuthMeConfigFresh();
        int max = cachedMaxRegPerIp;
        if (max <= 0) return null;
        if (ip == null || ip.isBlank()) return null;
        if (isLoopbackIp(ip)) return null;
        if (playerOrNullForPermission != null && playerOrNullForPermission.hasPermission("authme.allowmultipleaccounts")) {
            return null;
        }
        java.util.List<String> other = getAuthsByIp(ip);
        if (other == null) {
            plugin.getLogger().severe("Cannot read the accounts registered from " + ip
                    + ", so AuthMe's maxRegPerIp limit cannot be enforced. Refusing the registration.");
            return plugin.lang().disconnectRegistrationUnavailable(ip);
        }
        if (other.size() >= max) {
            return plugin.lang().disconnectMaxRegistrationExceeded(ip, max, other.size(),
                    String.join(", ", other));
        }
        return null;
    }

    static boolean isLoopbackIp(String ip) {
        if (ip == null) return false;
        try {
            java.net.InetAddress addr = java.net.InetAddress.getByName(ip);
            return addr.isLoopbackAddress();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * @return the accounts registered from {@code ip}, or {@code null} when the
     *         list cannot be read (callers must fail closed)
     */
    private java.util.List<String> getAuthsByIp(String ip) {
        if (dataSource == null || dsGetAllAuthsByIp == null || ip == null) {
            return null;
        }
        try {
            Object result = dsGetAllAuthsByIp.invoke(dataSource, ip);
            if (result instanceof java.util.List<?> list) {
                @SuppressWarnings("unchecked")
                java.util.List<String> typed = (java.util.List<String>) list;
                return typed == null ? java.util.List.of() : typed;
            }
            return null;
        } catch (Exception e) {
            plugin.getLogger().warning("getAllAuthsByIp failed for " + ip + ": " + e.getMessage());
            return null;
        }
    }

    public boolean registerPlayerNoValidation(String name, String password) {
        try {
            return (boolean) registerPlayer.invoke(api, name, password);
        } catch (Exception e) {
            plugin.getLogger().warning("registerPlayer (no-validation) failed for " + name + ": " + e.getMessage());
            return false;
        }
    }

    public void registerAndLoginNumeric(Player player, String code) {
        net.kyori.adventure.text.Component kick =
                checkMaxRegistrationPerIp(player.getName(), Util.ipOf(player), player);
        if (kick != null) {
            player.kick(kick);
            return;
        }
        String weak = validatePasswordFor(player.getName(), code);
        if (weak != null) {
            plugin.getLogger().warning("Rejected numeric registration for " + player.getName()
                    + ": " + weak);
            player.kick(net.kyori.adventure.text.Component.text(weak));
            return;
        }
        runLater(player, () -> doForceRegister(player, code), 1L);
    }

    public boolean isPremiumSkip(UUID connectingUuid, String name) {
        if (!cachedPremiumEnabled || dataSource == null || dsGetAuth == null || name == null) {
            return false;
        }
        if (authIsPremium == null || authGetPremiumUuid == null) {
            // AuthMe predates the premium API; treat as "no premium skip"
            // rather than letting the reflection failure disable anything else.
            return false;
        }
        if (connectingUuid == null || connectingUuid.version() != 4) {
            return false;
        }
        try {
            Object auth = dsGetAuth.invoke(dataSource, name.toLowerCase(java.util.Locale.ROOT));
            if (auth == null) return false;
            if (!(boolean) authIsPremium.invoke(auth)) return false;
            Object premiumUuid = authGetPremiumUuid.invoke(auth);
            return connectingUuid.equals(premiumUuid);
        } catch (Exception e) {
            return false;
        }
    }
    private Cfg resolveEffectiveCfg(UUID uuid) {
        Cfg base = plugin.cfg();
        if (com.authmebia.listeners.floodgate.Floodgate.isFloodgatePlayer(uuid)) {
            return new com.authmebia.cfg.BedrockCfg(plugin, base);
        }
        return base;
    }
    private UUID resolveAutoLoginJavaUuid(UUID connectingUuid, String name) {
        Cfg cfg = plugin.cfg();

        if (cfg.premiumAutologinEnabled() && isPremiumSkip(connectingUuid, name)) {
            return connectingUuid;
        }

        if (cfg.bedrockAutologinEnabled()
                && com.authmebia.listeners.floodgate.Floodgate.isFloodgatePlayer(connectingUuid)) {
            if (cfg.bedrockAutoLoginMode() == com.authmebia.cfg.BedrockCfg.AutoLoginMode.GEYSER) {
                return connectingUuid;
            }

            UUID linkedJavaUuid = com.authmebia.listeners.floodgate.Floodgate.getLinkedJavaUuid(connectingUuid);
            if (linkedJavaUuid != null && linkedJavaUuid.version() == 4) {
                return linkedJavaUuid;
            }
        }

        return null;
    }
    private void completeAutoLogin(Player player) {
        String name = player.getName();
        boolean registered = isRegisteredByName(name);

        if (!registered) {
            String placeholder = com.authmebia.dialog.util.Util.genInternalPlaceholderPassword();
            if (!registerPlayerNoValidation(name, placeholder)) {
                plugin.getLogger().warning("Auto-login registerPlayer failed for " + name
                        + "; falling back to the normal register dialog.");
                runOnPlayer(player, () -> Register.showRegisterIngame(player, resolveEffectiveCfg(player.getUniqueId()), plugin.lang(), this));
                return;
            }
        }

        runLater(player, () -> doForceLogin(player, false, () -> {
            if (!registered && resolveEffectiveCfg(player.getUniqueId()).premiumResetEnabled()) {
                runOnPlayer(player, () -> com.authmebia.dialog.premium.Premium.showResetIngame(
                        player, resolveEffectiveCfg(player.getUniqueId()), this, () -> {}));
            }
        }), 5L);
    }
    public boolean isSessionEligibleByLastLogin(String name, String ip) {
        ensureAuthMeConfigFresh();
        if (!cachedSessionsEnabled || name == null || ip == null) return false;

        // Ask AuthMe first. This is the same side-effect-free call AuthMe's own
        // pre-join flow uses (PaperDialogFlowListener#shouldSkipDialogs ->
        // SessionService#hasValidSession), so the session skip matches AuthMe's
        // own dialog skip exactly, including the IP-change and timeout branches.
        // It is deliberately not gated on the client IP being public: AuthMe
        // itself does not gate it, and doing so here meant sessions never
        // resumed on localhost, LAN or any proxy that forwards a private
        // address, which made the dialog reappear on every join.
        if (sessionHasValid != null && sessionService != null) {
            try {
                return (boolean) sessionHasValid.invoke(sessionService, name, ip);
            } catch (Throwable ignored) {
            }
        }

        // Fallback used only when AuthMe's own check could not be reached. Here
        // the comparison is a bare IP match with no cancellable RestoreSessionEvent
        // and no proxy forwarding knowledge, so a loopback/private address (a
        // proxy in front, where every player shares one IP) is refused rather
        // than letting anyone reuse another player's session.
        if (isPrivateOrLoopback(ip)) return false;
        if (getLastIp == null || getLastLoginTime == null) return false;
        if (dataSource == null || dsHasSession == null) return false;
        String account = name.toLowerCase(java.util.Locale.ROOT);
        try {
            Object hasSession = dsHasSession.invoke(dataSource, account);
            if (!Boolean.TRUE.equals(hasSession)) return false;

            Object recordedIp = getLastIp.invoke(api, name);
            if (!(recordedIp instanceof String lastIp) || !lastIp.equalsIgnoreCase(ip)) return false;

            Object recordedTime = getLastLoginTime.invoke(api, name);
            if (!(recordedTime instanceof java.time.Instant lastLogin)) return false;

            long age = System.currentTimeMillis() - lastLogin.toEpochMilli();
            long maxAge = cachedSessionTimeoutMinutes * 60_000L;
            return age >= 0 && age <= maxAge;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * True for loopback, link-local and RFC1918 addresses. Behind a proxy every
     * player resolves to one of these, so IP-based session matching would let
     * anyone reuse another player's session.
     */
    static boolean isPrivateOrLoopback(String ip) {
        if (ip == null || ip.isBlank()) return true;
        try {
            java.net.InetAddress addr = java.net.InetAddress.getByName(ip);
            return addr.isLoopbackAddress() || addr.isAnyLocalAddress()
                    || addr.isLinkLocalAddress() || addr.isSiteLocalAddress();
        } catch (Exception e) {
            return true;
        }
    }
    public boolean isSessionAuthenticated(String name) {
        if (playerCache == null || pcIsAuthenticatedByName == null || name == null) return false;
        try {
            Object result = pcIsAuthenticatedByName.invoke(playerCache, name);
            return result instanceof Boolean b && b;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isEmailVerificationActive() {
        if (!plugin.cfg().emailEnabled()) return false;
        if (debugEmailOverride != null) return debugEmailOverride;
        return hasEmailService();
    }

    /** True when AuthMe itself has usable SMTP settings, independent of our own email toggle. */
    public boolean hasEmailService() {
        if (emailService == null || emailHasAllInfo == null) return false;
        try { return (boolean) emailHasAllInfo.invoke(emailService); }
        catch (Exception e) { return false; }
    }

    /**
     * Learn form AuthMe's check used by /unreg: mail configured, email stored,
     * permission granted and the player not verified in this session.
     */
    public boolean isUnregisterVerificationRequired(Player player) {
        if (player == null || verificationCodeManager == null || vcIsVerificationRequired == null) return false;
        try { return (boolean) vcIsVerificationRequired.invoke(verificationCodeManager, player); }
        catch (Exception e) { return false; }
    }

    /** Marks the player as verified in AuthMe's session, like /email code does. */
    public boolean markVerified(String name) {
        if (name == null || verificationCodeManager == null || vcVerify == null) return false;
        try { vcVerify.invoke(verificationCodeManager, name); return true; }
        catch (Exception e) { return false; }
    }

    public boolean sendVerificationEmail(String name, String email, String code) {
        if (emailService == null || emailSendVerification == null) return false;
        try {
            return (boolean) emailSendVerification.invoke(emailService, name, email, code);
        } catch (Exception e) {
            plugin.getLogger().warning("sendVerificationMail failed for " + name + ": " + e.getMessage());
            return false;
        }
    }
    public String getStoredEmail(String name) {
        if (dataSource == null || dsGetAuth == null || authGetEmail == null || name == null) return null;
        try {
            Object auth = dsGetAuth.invoke(dataSource, name.toLowerCase(java.util.Locale.ROOT));
            if (auth == null) return null;
            return (String) authGetEmail.invoke(auth);
        } catch (Exception e) {
            return null;
        }
    }
    public boolean canStoreEmail() {
        return dataSource != null && dsGetAuth != null && dsUpdateEmail != null && authSetEmail != null;
    }

    public boolean storeEmail(String name, String email) {
        if (!canStoreEmail()) {
            plugin.getLogger().warning("Cannot store email for " + name
                    + ": AuthMe email datasource is unavailable");
            return false;
        }
        try {
            Object auth = dsGetAuth.invoke(dataSource, name.toLowerCase(java.util.Locale.ROOT));
            if (auth == null) {
                plugin.getLogger().warning("Cannot store email for " + name + ": AuthMe account not found");
                return false;
            }
            authSetEmail.invoke(auth, email);
            dsUpdateEmail.invoke(dataSource, auth);
            return true;
        } catch (Exception e) {
            plugin.getLogger().warning("storeEmail failed for " + name + ": " + e.getMessage());
            return false;
        }
    }
    public void registerAndLogin(Player player, String password) {
        net.kyori.adventure.text.Component kick =
                checkMaxRegistrationPerIp(player.getName(), Util.ipOf(player), player);
        if (kick != null) {
            player.kick(kick);
            return;
        }
        String weak = validatePasswordFor(player.getName(), password);
        if (weak != null) {
            plugin.getLogger().warning("Rejected registration for " + player.getName() + ": " + weak);
            player.kick(net.kyori.adventure.text.Component.text(weak));
            return;
        }
        runLater(player, () -> doForceRegister(player, password), 1L);
    }
    private void doForceRegister(Player player, String password) {
        UUID uuid = player.getUniqueId();
        CompletableFuture<Boolean> future = awaitLogin(player, AUTH_RESULT_TIMEOUT_MS);
        try {
            forceRegister.invoke(api, player, password);
        } catch (Exception e) {
            plugin.getLogger().warning("forceRegister failed for " + player.getName() + ": " + e.getMessage());
            completeFuture(pendingLoginFutures, uuid, false);
            return;
        }
        future.thenAccept(ok -> {
            if (!ok) {
                if (!player.isOnline()) return;
                if (isAuthenticated(player)) {
                    finishRegisterLogin(player);
                } else {
                    plugin.getLogger().warning("forceRegister for " + player.getName()
                            + " did not fire LoginEvent in time; retrying forceLogin explicitly");
                    doForceLogin(player, false);
                }
                return;
            }
            finishRegisterLogin(player);
        });
    }
    private void finishRegisterLogin(Player player) {
        runOnPlayer(player, () -> {
            clearBlindEffect(player);
            closeDialog(player);
            showPostJoinScreens(player);
        });
        persistPendingEmail(player);
        notifyRegistration(player);
    }

    /**
     * Stores the email collected during registration once, and marks the session
     * verified when the address was proven with a code. This runs after the
     * account exists, so both the normal finishRegisterLogin path and the
     * forceLogin fallback in doForceRegister leave AuthMe in the same state
     * /email code does: address stored, no second code requested.
     */
    private void persistPendingEmail(Player player) {
        UUID uuid = player.getUniqueId();
        String email = pendingEmail.remove(uuid);
        boolean verified = pendingEmailVerified.remove(uuid);
        if (email == null) {
            if (verified) markVerified(player.getName());
            return;
        }
        runAsync(() -> {
            if (!storeEmail(player.getName(), email)) {
                plugin.getLogger().warning("Registration succeeded for " + player.getName()
                        + " but the registration email could not be persisted");
                return;
            }
            if (verified) markVerified(player.getName());
        });
    }
    private void clearBlindEffect(Player player) {
        if (!cachedBlindEffectEnabled) return;
        if (player.hasPotionEffect(PotionEffectType.BLINDNESS)) {
            player.removePotionEffect(PotionEffectType.BLINDNESS);
        }
    }

    public void overrideCachedAuthMeCaptchaEnabled(boolean value) {
        debugCaptchaOverride = value;
    }
    public void overrideCachedEmailEnabled(boolean value) {
        debugEmailOverride = value;
    }

    public boolean hasTotpEnabled(String name) {
        return totpStatus(name) == TotpStatus.ENABLED;
    }

    /**
     * Whether the 2FA gate must run for this account after a correct password.
     *
     * <p>This is deliberately independent of {@code totp_2fa.enabled}: that key
     * only controls Bia's dialog styling. An account with a TOTP key must never
     * be logged in by {@code forceLogin()} without the code having been
     * verified, because {@code forceLogin()} skips AuthMe's own TOTP check
     * entirely.</p>
     */
    public boolean mustPromptTotp(String name) {
        TotpStatus status = totpStatus(name);
        if (status == TotpStatus.ENABLED) return true;
        if (status == TotpStatus.DISABLED) return false;
        // Lookup failed. When AuthMe has no TOTP support at all nothing can be
        // enforced (a startup warning already covers that); otherwise fail
        // closed rather than letting the login through unchecked.
        return totpBackendAvailable();
    }

    /** Result of looking up whether an account has a TOTP key. */
    public enum TotpStatus { ENABLED, DISABLED, UNKNOWN }

    /**
     * Reads the account's TOTP key. {@link TotpStatus#UNKNOWN} means the
     * lookup itself failed, which must never be treated as "no 2FA".
     */
    public TotpStatus totpStatus(String name) {
        if (dataSource == null || dsGetAuth == null || authGetTotpKey == null) return TotpStatus.UNKNOWN;
        if (name == null) return TotpStatus.UNKNOWN;
        try {
            Object auth = dsGetAuth.invoke(dataSource, name.toLowerCase(java.util.Locale.ROOT));
            if (auth == null) return TotpStatus.UNKNOWN;
            String totpKey = (String) authGetTotpKey.invoke(auth);
            return totpKey != null && !totpKey.isEmpty() ? TotpStatus.ENABLED : TotpStatus.DISABLED;
        } catch (Exception e) {
            return TotpStatus.UNKNOWN;
        }
    }
    public boolean checkTotpCode(String name, String code) {
        if (totpAuthenticator == null || dataSource == null || dsGetAuth == null || totpCheckCode == null) return false;
        try {
            Object auth = dsGetAuth.invoke(dataSource, name.toLowerCase(java.util.Locale.ROOT));
            if (auth == null) return false;
            return (boolean) totpCheckCode.invoke(totpAuthenticator, auth, code);
        } catch (Exception e) {
            return false;
        }
    }
}
