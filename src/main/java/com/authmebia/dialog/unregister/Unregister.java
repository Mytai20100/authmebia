package com.authmebia.dialog.unregister;

import com.authmebia.AuthMe;
import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import com.authmebia.dialog.util.Util;
import com.authmebia.lang.Lang;
import com.authmebia.listeners.ipguard.IpGuard;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static com.authmebia.dialog.Dialoglib.*;

/**
 * Dialog replacement for AuthMe's chat-based /unreg verification code.
 *
 * <p>When an account has an email and AuthMe would normally generate a code and
 * ask the player to run {@code /email code <code>}, this dialog sends the code
 * and verifies it. After a successful verification the account password is
 * checked directly through {@code AuthMeApi#checkPassword} and the account is
 * removed with {@code forceUnregister}. The original {@code /unreg <password>}
 * command is never replayed, so the password does not travel the command
 * pipeline (listeners, command logs, social-spy features).</p>
 */
@SuppressWarnings("UnstableApiUsage")
public final class Unregister {

    private static final Map<UUID, UnregisterSession> SESSIONS = new ConcurrentHashMap<>();

    private static final class UnregisterSession {
        String email;
        String code;
        String password;
        long lastSent;
        final AtomicInteger wrongTries = new AtomicInteger(0);
    }

    private Unregister() {}

    public static void clearSession(UUID uuid) {
        if (uuid != null) SESSIONS.remove(uuid);
    }

    public static void start(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                             IpGuard ipGuard, String password) {
        if (player == null || !player.isOnline() || password == null || password.isBlank()) return;
        String email = authMe.getStoredEmail(player.getName());
        if (email == null || email.isBlank()) return;

        String name = player.getName();
        // AuthMe's UnregisterCommand mails the verification code before it
        // reaches the password check, and this dialog has already cancelled the
        // command, so AuthMe will never run that check at all. Check it here:
        // otherwise a wrong password still burns an email and the player has no
        // way to learn the password was wrong. bcrypt/argon runs off the main
        // thread.
        authMe.runAsync(() -> {
            Boolean passwordOk = authMe.verifyPassword(name, password);
            Util.runOnMain(player, () -> {
                if (!player.isOnline()) return;
                if (Boolean.FALSE.equals(passwordOk)) {
                    // Mirrors AuthMe's MessageKey.WRONG_PASSWORD.
                    player.sendMessage(lang.messageWrongPassword());
                    return;
                }
                // null means AuthMe's check is unavailable; AuthMe's own
                // command would still have run, so continue with the code step.
                begin(player, cfg, lang, authMe, ipGuard, email, password);
            });
        });
    }

    private static void begin(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                              IpGuard ipGuard, String email, String password) {
        UUID uuid = player.getUniqueId();
        UnregisterSession session = new UnregisterSession();
        session.email = email;
        session.code = Util.genNumericCode(cfg.emailCodeLength());
        session.password = password;
        session.lastSent = System.currentTimeMillis();
        SESSIONS.put(uuid, session);

        // Show the dialog first and only mail the code once it is really on
        // screen. A client that cannot render the dialog (or a failure while
        // building it) must not leave a code in the player's inbox that they
        // have no way to enter.
        if (!show(player, cfg, lang, authMe, ipGuard, null)) {
            SESSIONS.remove(uuid);
            player.sendMessage(cfg.emailSendFailedMessage());
            return;
        }

        String name = player.getName();
        authMe.runAsync(() -> {
            boolean sent = authMe.sendVerificationEmail(name, email, session.code);
            if (sent) return;
            Util.runOnMain(player, () -> {
                SESSIONS.remove(uuid);
                if (!player.isOnline()) return;
                // The dialog is already on screen but no code will ever arrive,
                // so close it instead of leaving a dead form.
                player.closeDialog();
                player.sendMessage(cfg.emailSendFailedMessage());
            });
        });
    }

    /**
     * @return true when the dialog was actually shown, false when the client
     *         cannot render dialogs or building it threw. The caller only mails
     *         the code after this returns true.
     */
    private static boolean show(Player player, Cfg cfg, Lang lang, AuthMe authMe,
                                IpGuard ipGuard, String codeErr) {
        UUID uuid = player.getUniqueId();
        UnregisterSession session = SESSIONS.get(uuid);
        if (session == null || !player.isOnline()) return false;

        int remaining = (int) Math.max(0,
                cfg.emailResendCooldown() - (System.currentTimeMillis() - session.lastSent) / 1000);
        String codeLabel = codeErr != null
                ? cfg.emailCodeLabel() + "  [" + codeErr + "]"
                : cfg.emailCodeLabel();
        String ip = Util.ipOf(player);

        DialogActionCallback resendCb = (r, a) -> {
            if (!(a instanceof Player p)) return;
            int rem = (int) Math.max(0,
                    cfg.emailResendCooldown() - (System.currentTimeMillis() - session.lastSent) / 1000);
            if (rem <= 0) {
                session.code = Util.genNumericCode(cfg.emailCodeLength());
                session.lastSent = System.currentTimeMillis();
                authMe.runAsync(() -> authMe.sendVerificationEmail(p.getName(), session.email, session.code));
            }
            show(p, cfg, lang, authMe, ipGuard, null);
        };

        try {
            player.showDialog(Dialog.create(d -> d
                    .empty()
                    .base(buildBase(cfg.emailVerifyTitle(),
                            cfg.emailVerifyContent(session.email, remaining), false,
                            List.of(DialogInput.text("code", Component.text(codeLabel))
                                    .maxLength(16).width(cfg.inputWidth()).build())))
                    .type(buildType(cfg, player.getName(),
                            List.of(
                                    btn(cfg, cfg.emailVerifyButton(), cfg.emailVerifySound(), (r, a) -> {
                                        if (!(a instanceof Player p)) return;
                                        String typed = r.getText("code");
                                        if (session.code.equals(typed == null ? null : typed.trim())) {
                                            ipGuard.clearFailures(ip);
                                            AuthMeBia.get().emailAttemptGuard().clear(uuid);
                                            SESSIONS.remove(uuid);
                                            p.closeDialog();
                                            // The password was checked before the
                                            // code was even generated, so only the
                                            // code is left to prove here.
                                            authMe.markVerified(p.getName());
                                            authMe.forceUnregister(p);
                                            session.password = null;
                                            return;
                                        }
                                        ipGuard.recordFailure(ip, cfg, lang);
                                        if (session.wrongTries.incrementAndGet()
                                                >= AuthMeBia.get().emailAttemptGuard().maxTries()) {
                                            SESSIONS.remove(uuid);
                                            p.kick(AuthMeBia.get().emailAttemptGuard().registerOffense(uuid, p.getName(), ip));
                                            return;
                                        }
                                        show(p, cfg, lang, authMe, ipGuard, cfg.emailWrongCodeError());
                                    }),
                                    resendBtn(cfg, remaining, resendCb)),
                            btn(cfg, cfg.emailCancelButton(), "", (r, a) -> {
                                SESSIONS.remove(uuid);
                                if (a instanceof Player p) p.closeDialog();
                            })))
            ));
            return true;
        } catch (NoClassDefFoundError ignored) {
            // The client cannot render dialogs at all: the caller must not send
            // a code the player has nowhere to enter.
            return false;
        }
    }
}
