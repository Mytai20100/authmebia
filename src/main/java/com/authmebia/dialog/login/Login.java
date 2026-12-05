package com.authmebia.dialog.login;

import com.authmebia.AuthMe;
import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import com.authmebia.dialog.Dialoglib;
import com.authmebia.dialog.Mode;
import com.authmebia.dialog.forgot.Forgot;
import com.authmebia.dialog.recover.Recover;
import com.authmebia.dialog.shared.AuthInput;
import com.authmebia.dialog.twofactor.TwoFactor;
import com.authmebia.dialog.util.Util;
import com.authmebia.lang.Lang;
import com.authmebia.listeners.ipguard.IpGuard;
import com.authmebia.service.ConnectionState;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.authmebia.dialog.Dialoglib.*;

@SuppressWarnings("UnstableApiUsage")
public final class Login {

    private Login() {}

    /**
     * Runs {@code AuthMeApi#checkPassword} (bcrypt/argon plus a database
     * lookup) on the async scheduler and delivers the result on the player's
     * own scheduler.
     *
     * <p>Every in-game login entry point calls this instead of comparing the
     * password inline: the dialog action callback and the inventory click run
     * on the server thread, so a click-spam would otherwise pin it at the
     * hash cost per click.</p>
     */
    private static void checkPasswordAsync(Player player, AuthMe authMe, String name, String password,
                                           java.util.function.Consumer<Boolean> result) {
        AuthMeBia plugin = AuthMeBia.get();
        if (plugin == null) {
            result.accept(authMe.checkPassword(name, password));
            return;
        }
        plugin.scheduler().runAsync(() -> {
            boolean ok = authMe.checkPassword(name, password);
            Util.runOnMain(player, () -> result.accept(ok));
        });
    }

    /**
     * @return null when the player authenticated, otherwise the component the
     *         caller should disconnect them with
     */
    public static Component showLoginBlocking(PlayerConfigurationConnection conn, String name, Cfg cfg, Lang lang,
                                              AuthMe authMe,
                                              com.authmebia.listeners.ipguard.IpGuard ipGuard, String ip) {
        return Cfg.withPlayerContextValue(name,
                () -> showLoginBlockingInner(conn, name, cfg, lang, authMe, ipGuard, ip));
    }

    private static Component showLoginBlockingInner(PlayerConfigurationConnection conn, String name, Cfg cfg, Lang lang,
                                                    AuthMe authMe,
                                                    com.authmebia.listeners.ipguard.IpGuard ipGuard, String ip) {
        Mode mode = cfg.authMode();
        if (mode != Mode.PASSWORD) {
            return loginNumericBlocking(conn, name, cfg, lang, authMe, ipGuard, ip, mode);
        }

        AtomicReference<String> error = new AtomicReference<>(null);
        AtomicInteger wrongTries = new AtomicInteger(0);
        AtomicReference<Component> kickReason = new AtomicReference<>(null);

        while (ConnectionState.isConnected(conn)) {
            CountDownLatch latch = new CountDownLatch(1);
            AtomicBoolean success = new AtomicBoolean(false);
            AtomicBoolean disconnect = new AtomicBoolean(false);
            AtomicBoolean kicked = new AtomicBoolean(false);
            // One password check at a time per dialog: a second click while a
            // bcrypt comparison is running is ignored instead of stacking
            // another expensive check on the scheduler.
            AtomicBoolean checking = new AtomicBoolean(false);

            String passLabel = error.get() != null ? cfg.loginPasswordLabel() + "  [" + error.get() + "]" : cfg.loginPasswordLabel();

            DialogActionCallback loginCb = (DialogResponseView r, Audience a) -> {
                String pass = r.getText("password");
                if (pass == null || pass.isBlank()) {
                    error.set(lang.errorPasswordEmpty());
                    latch.countDown();
                    return;
                }
                if (!checking.compareAndSet(false, true)) return;
                // Bcrypt/argon runs off the main thread: the dialog callback
                // fires on the server thread and a click-spam would otherwise
                // pin it at the hash cost per click.
                authMe.runAsync(() -> {
                    try {
                        if (!authMe.checkPassword(name, pass)) {
                            error.set(lang.errorWrongPassword());
                            ipGuard.recordFailure(ip, cfg, lang);
                            Component ban = authMe.registerWrongPassword(name, ip);
                            if (ban != null) {
                                kickReason.set(ban);
                                kicked.set(true);
                                return;
                            }
                            if (cfg.loginAttemptsEnabled() && wrongTries.incrementAndGet() >= cfg.loginMaxTries()) {
                                kicked.set(true);
                            }
                            return;
                        }
                        success.set(true);
                        ipGuard.clearFailures(ip);
                        authMe.resetLoginFailures(ip, name);
                    } finally {
                        checking.set(false);
                        latch.countDown();
                    }
                });
            };

            DialogActionCallback logoutCb = (r, a) -> {
                disconnect.set(true);
                latch.countDown();
            };

            AtomicBoolean forgotPassword = new AtomicBoolean(false);
            DialogActionCallback forgotPasswordCb = (r, a) -> {
                forgotPassword.set(true);
                latch.countDown();
            };

            List<ActionButton> loginButtons = new ArrayList<>();
            loginButtons.add(btn(cfg, cfg.submitLoginButton(), cfg.loginSubmitSound(), loginCb));
            if (cfg.forgotPasswordEnabled()) {
                loginButtons.add(btn(cfg, cfg.forgotPasswordButton(), cfg.forgotPasswordButtonSound(), forgotPasswordCb));
            }

            conn.getAudience().showDialog(Dialog.create(d -> d
                    .empty()
                    .base(buildBase(cfg.loginTitle(name), cfg.loginContent(name), false,
                            List.of(
                                    DialogInput.text("password", Component.text(passLabel)).maxLength(64).width(cfg.inputWidth()).build()
                            ), DialogAfterAction.CLOSE))
                    .type(buildType(cfg, name, loginButtons,
                            btn(cfg, cfg.logoutButton(), cfg.logoutSound(), logoutCb)))
            ));

            await(latch);
            if (kicked.get()) {
                Component reason = kickReason.get();
                return reason != null ? reason : lang.disconnectLoginFailed(ip);
            }
            if (disconnect.get()) return lang.disconnectLoginFailed(ip);
            if (forgotPassword.get()) {
                if (!Forgot.forgotPasswordBlocking(conn, cfg, lang, authMe, name)) {
                    return lang.disconnectLoginFailed(ip);
                }
                continue;
            }
            if (success.get()) {
                if (authMe.mustPromptTotp(name)) {
                    return TwoFactor.show2FABlocking(conn, name, cfg, lang, authMe)
                            ? null : lang.disconnectLoginFailed(ip);
                }
                return null;
            }
        }
        return lang.disconnectLoginFailed(ip);
    }

    private static Component loginNumericBlocking(PlayerConfigurationConnection conn, String name, Cfg cfg,
                                                  Lang lang, AuthMe authMe,
                                                  com.authmebia.listeners.ipguard.IpGuard ipGuard, String ip,
                                                  Mode mode) {
        int tries = 0;
        String status = null;
        while (ConnectionState.isConnected(conn)) {
            String code = mode == Mode.PIN
                    ? AuthInput.collectPinBlocking(conn, cfg, status)
                    : AuthInput.collectSliderBlocking(conn, cfg, status);
            if (code == null) return lang.disconnectLoginFailed(ip);

            if (authMe.checkPassword(name, code)) {
                ipGuard.clearFailures(ip);
                authMe.resetLoginFailures(ip, name);
                if (authMe.mustPromptTotp(name)) {
                    return TwoFactor.show2FABlocking(conn, name, cfg, lang, authMe)
                            ? null : lang.disconnectLoginFailed(ip);
                }
                return null;
            }

            status = lang.errorWrongPassword();
            ipGuard.recordFailure(ip, cfg, lang);
            Component ban = authMe.registerWrongPassword(name, ip);
            if (ban != null) return ban;
            if (cfg.loginAttemptsEnabled() && ++tries >= cfg.loginMaxTries()) {
                return lang.disconnectLoginFailed(ip);
            }
        }
        return lang.disconnectLoginFailed(ip);
    }

    public static void showLoginIngame(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                                        com.authmebia.listeners.ipguard.IpGuard ipGuard) {
        Cfg.withPlayerContext(player.getName(), () -> {
            Mode mode = cfg.authMode();
            if (mode == Mode.PIN || mode == Mode.SLIDER) {
                showLoginNumericIngame(player, cfg, lang, authMe, ipGuard, mode, new AtomicInteger(0), null);
                return;
            }
            showLoginIngame(player, cfg, lang, authMe, ipGuard, new AtomicInteger(0));
        });
    }

    public static void showLoginInventoryFallback(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                                                    com.authmebia.listeners.ipguard.IpGuard ipGuard) {
        Cfg.withPlayerContext(player.getName(), () ->
                showLoginInventoryFallback(player, cfg, lang, authMe, ipGuard, new AtomicInteger(0), null));
    }

    private static void showLoginInventoryFallback(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                                                     com.authmebia.listeners.ipguard.IpGuard ipGuard,
                                                     AtomicInteger wrongTries, String status) {
        String name = player.getName();
        String ip = Util.ipOf(player);
        java.util.function.Consumer<String> onConfirm = code -> {
            checkPasswordAsync(player, authMe, name, code, ok -> {
                if (!ok) {
                    ipGuard.recordFailure(ip, cfg, lang);
                    Component ban = authMe.registerWrongPassword(name, ip);
                    if (ban != null) {
                        player.kick(ban);
                        return;
                    }
                    if (cfg.loginAttemptsEnabled() && wrongTries.incrementAndGet() >= cfg.loginMaxTries()) {
                        player.kick(lang.disconnectTooManyAttempts(name, ip));
                        return;
                    }
                    player.sendMessage(lang.messageWrongPassword());
                    showLoginInventoryFallback(player, cfg, lang, authMe, ipGuard, wrongTries, lang.errorWrongPassword());
                    return;
                }
                ipGuard.clearFailures(ip);
                authMe.resetLoginFailures(ip, name);
                if (authMe.mustPromptTotp(name)) {
                    TwoFactor.show2FAIngame(player, cfg, lang, authMe, () -> authMe.login(player));
                } else {
                    authMe.login(player);
                }
            });
        };
        Runnable onLogout = () -> player.kick(lang.disconnectLogout(name, ip));
        com.authmebia.dialog.shared.InventoryAuthInput.open(player, cfg, status, onConfirm, onLogout);
    }

    private static void showLoginNumericIngame(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                                                com.authmebia.listeners.ipguard.IpGuard ipGuard,
                                                Mode mode, AtomicInteger wrongTries, String status) {
        String name = player.getName();
        String ip = Util.ipOf(player);
        java.util.function.Consumer<String> onConfirm = code -> {
            checkPasswordAsync(player, authMe, name, code, ok -> {
                if (!ok) {
                    ipGuard.recordFailure(ip, cfg, lang);
                    Component ban = authMe.registerWrongPassword(name, ip);
                    if (ban != null) {
                        player.kick(ban);
                        return;
                    }
                    if (cfg.loginAttemptsEnabled() && wrongTries.incrementAndGet() >= cfg.loginMaxTries()) {
                        player.kick(lang.disconnectTooManyAttempts(name, ip));
                        return;
                    }
                    player.sendMessage(lang.messageWrongPassword());
                    showLoginNumericIngame(player, cfg, lang, authMe, ipGuard, mode, wrongTries, lang.errorWrongPassword());
                    return;
                }
                ipGuard.clearFailures(ip);
                authMe.resetLoginFailures(ip, name);
                if (authMe.mustPromptTotp(name)) {
                    TwoFactor.show2FAIngame(player, cfg, lang, authMe, () -> authMe.login(player));
                } else {
                    authMe.login(player);
                }
            });
        };
        Runnable onLogout = () -> player.kick(lang.disconnectLogout(name, ip));
        if (mode == Mode.PIN) {
            AuthInput.showPinIngame(player, cfg, status, onConfirm, onLogout);
        } else {
            AuthInput.showSliderIngame(player, cfg, status, onConfirm, onLogout);
        }
    }

    public static void showLoginIngame(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                                        com.authmebia.listeners.ipguard.IpGuard ipGuard, AtomicInteger wrongTries) {
        try {
            String playerName = player.getName();
            String ip = player.getAddress() != null && player.getAddress().getAddress() != null
                    ? player.getAddress().getAddress().getHostAddress() : null;

            DialogActionCallback logoutCb = (r, a) -> {
                if (a instanceof Player p) {
                    Dialoglib.clearEscapeGuard(p.getUniqueId());
                    p.kick(lang.disconnectLogout(p.getName(), ip));
                }
            };

            List<ActionButton> loginButtons = new ArrayList<>();
            loginButtons.add(btn(cfg, cfg.submitLoginButton(), cfg.loginSubmitSound(), (r, a) -> {
                if (!(a instanceof Player p)) return;
                String pass = r.getText("password");
                if (pass == null || pass.isBlank()) {
                    p.sendMessage(lang.messageWrongPassword());
                    showLoginIngame(p, cfg, lang, authMe, ipGuard, wrongTries);
                    return;
                }
                checkPasswordAsync(p, authMe, p.getName(), pass, ok -> {
                    if (!ok) {
                        ipGuard.recordFailure(ip, cfg, lang);
                        Component ban = authMe.registerWrongPassword(p.getName(), ip);
                        if (ban != null) {
                            p.kick(ban);
                            return;
                        }
                        if (cfg.loginAttemptsEnabled() && wrongTries.incrementAndGet() >= cfg.loginMaxTries()) {
                            p.kick(lang.disconnectTooManyAttempts(p.getName(), ip));
                            return;
                        }
                        p.sendMessage(lang.messageWrongPassword());
                        showLoginIngame(p, cfg, lang, authMe, ipGuard, wrongTries);
                        return;
                    }
                    ipGuard.clearFailures(ip);
                    authMe.resetLoginFailures(ip, p.getName());
                    Dialoglib.clearEscapeGuard(p.getUniqueId());
                    if (authMe.mustPromptTotp(p.getName())) {
                        TwoFactor.show2FAIngame(p, cfg, lang, authMe, () -> authMe.login(p));
                    } else {
                        authMe.login(p);
                    }
                });
            }));
            if (cfg.forgotPasswordEnabled()) {
                loginButtons.add(btn(cfg, cfg.forgotPasswordButton(), cfg.forgotPasswordButtonSound(), (r, a) -> {
                    if (!(a instanceof Player p)) return;
                    // Disarm before leaving: the Forgot Password sub-flow is
                    // also legitimately unauthenticated for a while, and
                    // Forgot.java arms its own guard on its own dialogs, so
                    // leaving this one armed would let its delayed check
                    // yank the player back to the login dialog mid-flow.
                    Dialoglib.clearEscapeGuard(p.getUniqueId());
                    Cfg.withPlayerContext(p.getName(), () -> Forgot.forgotPasswordIngame(p, cfg, lang, authMe, ipGuard, wrongTries));
                }));
            }

            boolean allowClose = cfg.dialogAllowClose();
            player.showDialog(Dialog.create(d -> d
                    .empty()
                    .base(buildBase(cfg.loginTitle(playerName), cfg.loginContent(playerName), allowClose,
                            List.of(
                                    DialogInput.text("password", Component.text(cfg.loginPasswordLabel())).maxLength(64).width(cfg.inputWidth()).build()
                            )))
                    .type(buildType(cfg, playerName, loginButtons,
                            btn(cfg, cfg.logoutButton(), cfg.logoutSound(), logoutCb)))
            ));

            Dialoglib.escapeGuard(player, !allowClose, cfg.dialogReopenDelayTicks(),
                    () -> player.isOnline() && !authMe.isAuthenticated(player),
                    () -> showLoginIngame(player, cfg, lang, authMe, ipGuard, wrongTries));
        } catch (NoClassDefFoundError ignored) {}
    }
}
