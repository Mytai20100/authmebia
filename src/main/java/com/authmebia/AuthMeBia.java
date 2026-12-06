package com.authmebia;

import com.authmebia.cfg.Cfg;
import com.authmebia.cmd.Cmd;
import com.authmebia.data.PlayerDataStore;
import com.authmebia.lang.Lang;
import com.authmebia.listeners.bialist.BiaList;
import com.authmebia.listeners.captcha.Captcha;
import com.authmebia.listeners.emailguard.EmailAttemptGuard;
import com.authmebia.listeners.ipguard.IpGuard;
import com.authmebia.listeners.recoverstore.RecoverStore;
import com.authmebia.listeners.screendismiss.ScreenDismissStore;
import com.authmebia.listeners.version.Version;
import com.authmebia.metrics.Metrics;
import com.authmebia.notifications.AuthNoticeService;
import com.authmebia.notifications.TitleService;
import com.authmebia.update.UpdateChecker;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import okhttp3.OkHttpClient;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.TimeUnit;

@SuppressWarnings("UnstableApiUsage")
public final class AuthMeBia extends JavaPlugin {

    private static final int BSTATS_SERVICE_ID = 34912;

    private static AuthMeBia instance;
    private Cfg cfg;
    private Captcha captcha;
    private IpGuard ipGuard;
    private Lang lang;
    private PlayerDataStore playerDataStore;
    private BiaList biaList;
    private RecoverStore recoverStore;
    private EmailAttemptGuard emailAttemptGuard;
    private ScreenDismissStore screenDismissStore;
    private boolean foliaServer;
    private com.authmebia.platform.Scheduler scheduler;
    private OkHttpClient httpClient;
    private AuthMe authMeListener;
    private TitleService titleService;
    private AuthNoticeService authNoticeService;
    private com.authmebia.notifications.ToastListener toastListener;
    private Metrics metrics;
    private UpdateChecker updateChecker;

    @Override
    public void onEnable() {
        instance = this;
        foliaServer = detectFolia();
        scheduler = new com.authmebia.platform.Scheduler(this);

        if (!checkAuthMe()) {
            getLogger().severe("AuthMe (or any fork) is not installed or not enabled. Disabling AuthMeBia.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
        cfg = new Cfg(this);
        titleService = new TitleService(this);
        authNoticeService = new AuthNoticeService(this);
        lang = new Lang(this);
        captcha = new Captcha();
        ipGuard = new IpGuard();
        playerDataStore = new PlayerDataStore(this);
        biaList = new BiaList(this, playerDataStore);
        recoverStore = new RecoverStore(this, playerDataStore);
        emailAttemptGuard = new EmailAttemptGuard(this, playerDataStore);
        screenDismissStore = new ScreenDismissStore(this, playerDataStore);

        httpClient = new OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build();

        saveResourceIfBundled("welcome.json");
        saveResourceIfBundled("background.png");
        saveResourceIfBundled("doc/README.md");

        saveDefaultLang("lang/en.yml");
        saveDefaultLang("lang/vi.yml");
        saveDefaultLang("lang/zh.yml");
        saveDefaultLang("lang/de.yml");
        saveDefaultLang("lang/ru.yml");
        saveDefaultLang("lang/fr.yml");

        authMeListener = new AuthMe(this);
        getServer().getPluginManager().registerEvents(authMeListener, this);
        toastListener = new com.authmebia.notifications.ToastListener(this);
        getServer().getPluginManager().registerEvents(toastListener, this);
        getServer().getPluginManager().registerEvents(new com.authmebia.dialog.shared.InventoryAuthInput(), this);
        getServer().getPluginManager().registerEvents(new com.authmebia.listeners.itemsadder.ItemsAdder(this), this);
        getServer().getPluginManager().registerEvents(new com.authmebia.listeners.nexomc.NexoMC(this), this);
        getServer().getPluginManager().registerEvents(new com.authmebia.listeners.oraxen.Oraxen(this), this);

        LifecycleEventManager<org.bukkit.plugin.Plugin> manager = this.getLifecycleManager();
        manager.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands commands = event.registrar();
            new Cmd(this).register(commands);
        });

        if (cfg.bstatsEnabled() && BSTATS_SERVICE_ID > 0) {
            try {
                metrics = new Metrics(this, BSTATS_SERVICE_ID);
            } catch (Throwable t) {
                getLogger().warning("Could not start bStats: " + t.getMessage());
            }
        }

        if (cfg.updateCheckerEnabled()) {
            try {
                updateChecker = new UpdateChecker(this);
                updateChecker.register();
            } catch (Throwable t) {
                getLogger().warning("Could not start update checker: " + t.getMessage());
            }
        }

        warnIfAuthMeDialogConflict();
        warnIfBedrockGeyserModeUnsafe();
        warnIfPinSliderTooShort();
        warnIfCustomMenusUnsupported();
        com.authmebia.dialog.customscreen.DialogLink.validateReferences(cfg);
        warnIfTotpUnenforceable();
        warnIfAuthMeLoginCaptchaUnused();
        warnIfFastLoginMissing();

        getLogger().info("AuthMeBia enabled on " + platformName() + ".");
    }

    /**
     * forceLogin() skips AuthMe's own TOTP check, so the dialog is the only
     * thing that can ask for a code. If the TOTP backend could not be bound,
     * every account with a TOTP key would be logged in on password alone.
     */
    private void warnIfTotpUnenforceable() {
        if (authMeListener == null || authMeListener.totpBackendAvailable()) return;
        getLogger().warning("AuthMe's TOTP backend could not be read. Accounts with two-factor "
                + "authentication enabled will not be asked for a code by the AuthMeBia dialog; "
                + "disable AuthMeBia's dialog (dialog.enabled: false) until this is resolved.");
    }

    /**
     * AuthMe's login captcha is delivered as a chat code and only enforced
     * inside AuthMe's own /login. The dialog path never reaches it, so a server
     * that relies on it has no captcha at all while the dialog is on.
     */
    private void warnIfAuthMeLoginCaptchaUnused() {
        if (authMeListener == null) return;
        if (!authMeListener.authMeCaptchaEnabled()) return;
        if (cfg.captchaEnabled()) return;
        getLogger().warning("AuthMe's login captcha (Security.captcha.useCaptcha) cannot be shown "
                + "inside the AuthMeBia dialog, so it does not protect dialog logins. Enable "
                + "captcha.enabled in AuthMeBia's config.yml, or turn the dialog off.");
    }

    /**
     * custom_menus are registered by the bootstrapper, before the plugin exists.
     * On a server without the dialog registry they are silently skipped, so say
     * so once here instead of leaving admins wondering where the menu went.
     */
    private void warnIfCustomMenusUnsupported() {
        int configured = cfg.enabledCustomMenus();
        if (configured <= 0) return;

        if (!com.authmebia.dialog.custommenu.MenuRegistryState.dialogApiPresent()) {
            getLogger().warning("custom_menus is configured (" + configured + " enabled entr"
                    + (configured == 1 ? "y" : "ies") + ") but this server has no dialog registry. "
                    + "Pause screen and Quick Actions menus need Paper 1.21.7 or newer; the entries are ignored.");
            return;
        }

        String failure = com.authmebia.dialog.custommenu.MenuRegistryState.failure();
        if (failure != null) {
            getLogger().warning("custom_menus could not be registered: " + failure);
            return;
        }

        int registered = com.authmebia.dialog.custommenu.MenuRegistryState.registeredMenus();
        if (registered < configured) {
            getLogger().warning("Only " + registered + " of " + configured
                    + " enabled custom_menus entries were registered; check the startup log for the ones that failed.");
        }
    }

    private void warnIfPinSliderTooShort() {
        if (cfg().authMode() != com.authmebia.dialog.Mode.PIN
                && cfg().authMode() != com.authmebia.dialog.Mode.SLIDER
                && cfg().bedrockAuthMode() != com.authmebia.dialog.Mode.PIN
                && cfg().bedrockAuthMode() != com.authmebia.dialog.Mode.SLIDER) {
            return;
        }

        org.bukkit.plugin.Plugin authme = getServer().getPluginManager().getPlugin("AuthMe");
        if (authme == null) authme = getServer().getPluginManager().getPlugin("AuthMeReloaded");
        if (authme == null) return;

        java.io.File file = new java.io.File(authme.getDataFolder(), "config.yml");
        if (!file.exists()) return;

        try {
            org.bukkit.configuration.file.YamlConfiguration yaml =
                    org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
            int minPasswordLength = yaml.getInt("settings.security.minPasswordLength", 5);

            int pinLength = cfg().pinLength();
            if (cfg().authMode() == com.authmebia.dialog.Mode.PIN
                    || cfg().bedrockAuthMode() == com.authmebia.dialog.Mode.PIN) {
                if (pinLength < minPasswordLength) {
                    getLogger().warning("auth_mode.pin.length is " + pinLength
                            + ", but AuthMe's settings.security.minPasswordLength is " + minPasswordLength
                            + ". AuthMeBia now runs AuthMe's password rules on dialog registrations, so "
                            + "every PIN registration will be rejected as too short and PIN players cannot "
                            + "create an account. Raise auth_mode.pin.length to at least " + minPasswordLength
                            + ", lower minPasswordLength in AuthMe's own config.yml, or use auth_mode.mode: password.");
                }
            }

            int sliderLength = cfg().sliderLength();
            if (cfg().authMode() == com.authmebia.dialog.Mode.SLIDER
                    || cfg().bedrockAuthMode() == com.authmebia.dialog.Mode.SLIDER) {
                if (sliderLength < minPasswordLength) {
                    getLogger().warning("auth_mode.slider.length is " + sliderLength
                            + ", but AuthMe's settings.security.minPasswordLength is " + minPasswordLength
                            + ". AuthMeBia now runs AuthMe's password rules on dialog registrations, so "
                            + "every slider registration will be rejected as too short and slider players "
                            + "cannot create an account. Raise auth_mode.slider.length to at least "
                            + minPasswordLength + ", lower minPasswordLength in AuthMe's own config.yml, "
                            + "or use auth_mode.mode: password.");
                }
            }
        } catch (Exception e) {
            getLogger().warning("Could not read AuthMe config.yml for PIN/slider length check: " + e.getMessage());
        }
    }

    private void warnIfBedrockGeyserModeUnsafe() {
        if (!cfg().bedrockAutologinEnabled()) return;
        if (cfg().bedrockAutoLoginMode() != com.authmebia.cfg.BedrockCfg.AutoLoginMode.GEYSER) return;

        getLogger().warning("auto.bedrock_mode is set to 'geyser'. This trusts ANY Bedrock/Geyser "
                + "connection with NO account-linking verification -- it is only safe if Geyser's own "
                + "auth-type is set to 'online' (real Xbox Live sign-in) in Geyser's config.yml. If Geyser "
                + "is running in offline mode, this setting lets anyone auto-login as any Bedrock identity "
                + "with no password. See the auto.bedrock_mode comment in config.yml for details.");
    }

    private void warnIfFastLoginMissing() {
        if (!cfg().fastloginConfigured()) return;
        if (com.authmebia.listeners.fastlogin.FastLogin.isPresent()) {
            getLogger().info("auto.fastlogin is enabled: premium and Bedrock verification is delegated to "
                    + com.authmebia.listeners.fastlogin.FastLogin.name()
                    + "; auto.premium_autologin and auto.bedrock_autologin are ignored.");
            return;
        }
        getLogger().warning("auto.fastlogin is enabled but neither FastLogin nor FastLoginPlus is installed. "
                + "Nothing verifies premium or Bedrock players, so every player sees the normal dialog. "
                + "Install one of those plugins or set auto.fastlogin to false.");
    }

    private void warnIfAuthMeDialogConflict() {
        org.bukkit.plugin.Plugin authme = getServer().getPluginManager().getPlugin("AuthMe");
        if (authme == null) authme = getServer().getPluginManager().getPlugin("AuthMeReloaded");
        if (authme == null) return;

        java.io.File file = new java.io.File(authme.getDataFolder(), "config.yml");
        if (!file.exists()) return;

        try {
            org.bukkit.configuration.file.YamlConfiguration yaml =
                    org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
            boolean pre = yaml.getBoolean("settings.registration.dialog.preJoin.enable", true);
            boolean post = yaml.getBoolean("settings.registration.dialog.postJoin.enable", true);
            if (pre || post) {
                getLogger().warning("AuthMe's built-in dialog is enabled "
                        + "(settings.registration.dialog.preJoin/postJoin.enable). "
                        + "Disable it in AuthMe's config.yml to prevent two dialogs appearing at once.");
            }
        } catch (Exception e) {
            getLogger().warning("Could not read AuthMe config.yml for dialog-conflict check: " + e.getMessage());
        }
    }

    @Override
    public void onDisable() {
        Version.reset();
        com.authmebia.listeners.floodgate.Floodgate.reset();

        if (metrics != null) {
            try {
                metrics.shutdown();
            } catch (Throwable t) {
                getLogger().warning("Could not stop bStats: " + t.getMessage());
            }
        }

        if (captcha != null) {
            captcha.shutdown();
        }

        if (httpClient != null) {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }

        getLogger().info("AuthMeBia disabled.");
    }

    private void saveDefaultLang(String resource) {
        java.io.File file = new java.io.File(getDataFolder(), resource);
        if (!file.exists()) {
            saveResource(resource, false);
        }
    }

    /**
     * Copies a bundled resource to the data folder when it is missing.
     * {@link #saveResource(String, boolean)} throws when the resource is not in
     * the jar, so a renamed/missing asset must not be able to abort onEnable.
     */
    private void saveResourceIfBundled(String resource) {
        if (getResource(resource) == null) {
            getLogger().warning("Bundled resource '" + resource + "' is missing from the jar; skipping.");
            return;
        }
        if (!new java.io.File(getDataFolder(), resource).exists()) {
            saveResource(resource, false);
        }
    }

    public static AuthMeBia get() {
        return instance;
    }

    public Cfg cfg() {
        return cfg;
    }

    public Captcha captcha() {
        return captcha;
    }

    public IpGuard ipGuard() {
        return ipGuard;
    }

    public Lang lang() {
        return lang;
    }

    public BiaList biaList() {
        return biaList;
    }

    public RecoverStore recoverStore() {
        return recoverStore;
    }

    public EmailAttemptGuard emailAttemptGuard() {
        return emailAttemptGuard;
    }

    public ScreenDismissStore screenDismissStore() {
        return screenDismissStore;
    }

    public PlayerDataStore playerDataStore() {
        return playerDataStore;
    }

    public OkHttpClient httpClient() {
        return httpClient;
    }

    public boolean isFolia() {
        return foliaServer;
    }

    public com.authmebia.platform.Scheduler scheduler() {
        return scheduler;
    }

    public String platformName() {
        String serverName = getServer().getName();
        boolean isPaperApi;
        try {
            Class.forName("io.papermc.paper.configuration.Configuration");
            isPaperApi = true;
        } catch (ClassNotFoundException ignored) {
            isPaperApi = false;
        }

        if (!isPaperApi) {
            // No Paper API classes at all -- plain Bukkit/Spigot/CraftBukkit.
            return serverName != null && !serverName.isBlank() ? serverName : "Bukkit";
        }

        String base = foliaServer ? "Folia" : "Paper";
        if (serverName != null && !serverName.isBlank()
                && !serverName.equalsIgnoreCase(base)
                && !serverName.equalsIgnoreCase("CraftBukkit")) {
            return serverName + " (" + base + ")";
        }
        return base;
    }

    private boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private boolean checkAuthMe() {
        org.bukkit.plugin.Plugin authme = getServer().getPluginManager().getPlugin("AuthMe");
        if (authme == null) authme = getServer().getPluginManager().getPlugin("AuthMeReloaded");
        if (authme == null || !authme.isEnabled()) return false;
        try {
            Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
            return true;
        } catch (ClassNotFoundException e) {
            getLogger().severe("AuthMe API v3 not found. Incompatible AuthMe version.");
            return false;
        }
    }

    public AuthMe authMeListener() {
        return authMeListener;
    }

    public TitleService titles() {
        return titleService;
    }

    public AuthNoticeService authNotices() {
        return authNoticeService;
    }
    public com.authmebia.notifications.ToastListener toastListener() {
        return toastListener;
    }
}
