package com.authmebia.dialog;

import com.authmebia.AuthMeBia;
import com.authmebia.cfg.Cfg;
import com.authmebia.dialog.shared.ButtonPosition;
import com.authmebia.dialog.shared.LinkButton;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.data.dialog.DialogBase.DialogAfterAction;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@SuppressWarnings("UnstableApiUsage")
public final class Dialoglib {
    public static final long DIALOG_AWAIT_SECONDS = 30L;
    private static final java.lang.reflect.Method CALLBACK_SAM = findCallbackSam();
    private static final Map<UUID, EscapeGuard> ESCAPE_GUARDS = new ConcurrentHashMap<>();
    private static volatile boolean callbackWarningLogged = false;

    static {
        if (CALLBACK_SAM == null) {
            com.authmebia.AuthMeBia plugin = com.authmebia.AuthMeBia.get();
            if (plugin != null) {
                plugin.getLogger().warning("DialogActionCallback SAM not found; dialog buttons with sounds will be ignored");
            } else {
                System.err.println("[AuthMeBia] DialogActionCallback SAM not found; dialog buttons with sounds will be ignored");
            }
        }
    }

    private Dialoglib() {}

    public static DialogBase buildBase(Component title, Component content, boolean escape, List<DialogInput> inputs) {
        return buildBase(title, content, escape, inputs, DialogAfterAction.CLOSE);
    }
    public static DialogBase buildBase(Component title, Component content, boolean escape,
                                        List<DialogInput> inputs, DialogAfterAction afterAction) {
        return buildBase(title, content, escape, inputs, afterAction, null);
    }
    public static DialogBase buildBase(Component title, Component content, boolean escape,
                                        List<DialogInput> inputs, DialogAfterAction afterAction,
                                        DialogBody leadingBody) {
        DialogBase.Builder builder = DialogBase.builder(title)
                .canCloseWithEscape(escape)
                .afterAction(afterAction == null ? DialogAfterAction.CLOSE : afterAction)
                .inputs(inputs);
        if (content != null || leadingBody != null) {
            List<DialogBody> bodies = new ArrayList<>();
            if (leadingBody != null) bodies.add(leadingBody);
            if (content != null) bodies.add(DialogBody.plainMessage(content));
            builder.body(bodies);
        }
        return builder.build();
    }

    public static ActionButton btn(Cfg cfg, Component label, DialogActionCallback cb) {
        return ActionButton.builder(label)
                .width(cfg.mainButtonWidth())
                .action(DialogAction.customClick(cb, ClickCallback.Options.builder().build()))
                .build();
    }

    public static ActionButton btn(Cfg cfg, Component label, String sound, DialogActionCallback cb) {
        if (sound == null || sound.isBlank()) return btn(cfg, label, cb);
        return ActionButton.builder(label)
                .width(cfg.mainButtonWidth())
                .action(DialogAction.customClick((r, a) -> {
                    if (a instanceof Player p) playSound(p, sound);
                    invokeCallback(cb, r, a);
                }, ClickCallback.Options.builder().build()))
                .build();
    }

    public static ActionButton resendBtn(Cfg cfg, int remaining, DialogActionCallback resendCb) {
        if (remaining > 0) {
            return ActionButton.builder(cfg.emailResendButtonCooldown(remaining))
                    .width(cfg.mainButtonWidth())
                    .action(null)
                    .build();
        }
        return btn(cfg, cfg.emailResendButton(), cfg.emailResendSound(), resendCb);
    }

    public static DialogType buildType(Cfg cfg, String playerName, List<ActionButton> submitButtons, ActionButton logoutButton) {
        List<LinkButton> configuredLinks = linkButtons(cfg, playerName);
        List<ActionButton> links = new ArrayList<>(configuredLinks.size());
        List<ButtonPosition> positions = new ArrayList<>(configuredLinks.size());
        for (LinkButton link : configuredLinks) {
            links.add(linkButton(link));
            positions.add(link.position());
        }
        LinkButton.Layout layout = cfg.linksLayout();
        boolean horizontal = cfg.mainButtonLayout() == LinkButton.ButtonRowLayout.HORIZONTAL;

        if (links.isEmpty()) {
            List<ActionButton> all = new ArrayList<>(submitButtons);
            if (logoutButton != null) all.add(logoutButton);
            return DialogType.multiAction(all, null, horizontal ? all.size() : 1);
        }

        if (layout == LinkButton.Layout.SEPARATED) {
            List<ActionButton> all = new ArrayList<>(submitButtons.size() + links.size());
            all.addAll(submitButtons);
            all.addAll(links);
            return DialogType.multiAction(all, logoutButton, horizontal ? all.size() : 1);
        }

        // `footer` takes the dialog's separate exit row (where Logout sits with
        // `links.position: separated`). There is only one such slot, so the first
        // footer link gets it; Logout stays in the grid as it already does here.
        ActionButton exit = null;
        for (int i = 0; i < positions.size(); i++) {
            ButtonPosition position = positions.get(i);
            if (position != null && position.kind() == ButtonPosition.Kind.FOOTER) {
                exit = links.remove(i);
                positions.remove(i);
                break;
            }
        }

        // Login/Register/Logout are the main cluster: `top` lands above them and
        // `bottom` below, which is what `links.position: grouped` already does
        // with one link button.
        List<ActionButton> main = new ArrayList<>(submitButtons.size() + 1);
        main.addAll(submitButtons);
        if (logoutButton != null) main.add(logoutButton);
        if (links.isEmpty()) {
            return DialogType.multiAction(main, exit, horizontal ? main.size() : 1);
        }
        boolean moved = false;
        for (ButtonPosition position : positions) {
            if (position != null && position.kind() != ButtonPosition.Kind.BOTTOM
                    && position.kind() != ButtonPosition.Kind.GRID
                    && position.kind() != ButtonPosition.Kind.FOOTER) {
                moved = true;
                break;
            }
        }
        // The grouped row count groups the *last* N buttons. A link moved above
        // the main cluster would put a main button into that last row, so fall
        // back to one button per row instead of a wrong layout.
        int rows = horizontal ? main.size() + links.size() : moved ? 1 : links.size();
        // `row:col` positions define the grid themselves, so they win over the
        // heuristics above.
        int columns = ButtonPosition.columnsFor(positions, rows);
        return DialogType.multiAction(ButtonPosition.merge(main, links, positions, columns), exit, columns);
    }

    public static void await(CountDownLatch latch) {
        try {
            latch.await(DIALOG_AWAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    public static void escapeGuard(Player player, boolean escape, long checkDelayTicks,
                                    java.util.function.BooleanSupplier isStillPending, Runnable reopen) {
        UUID uuid = player.getUniqueId();
        if (!escape) {
            ESCAPE_GUARDS.remove(uuid);
            return;
        }
        EscapeGuard guard = new EscapeGuard();
        ESCAPE_GUARDS.put(uuid, guard);
        long myToken = guard.token.get();

        AuthMeBia plugin = AuthMeBia.get();
        Runnable check = () -> {
            EscapeGuard current = ESCAPE_GUARDS.get(uuid);
            if (current == null || current.token.get() != myToken) return;
            if (!player.isOnline()) return;
            if (!isStillPending.getAsBoolean()) return;
            reopen.run();
        };
        plugin.scheduler().runLater(player, check, checkDelayTicks);
    }
    public static void clearEscapeGuard(UUID uuid) {
        ESCAPE_GUARDS.remove(uuid);
    }

    private static final class EscapeGuard {
        final AtomicLong token = new AtomicLong(System.nanoTime());
    }

    public static void playSound(Player player, String soundConfig) {
        if (soundConfig == null || soundConfig.isBlank()) return;
        try {
            String[] parts = soundConfig.trim().split("\\s+");
            String keyStr = parts[0];
            float volume = parts.length > 1 ? Float.parseFloat(parts[1]) : 1.0f;
            float pitch  = parts.length > 2 ? Float.parseFloat(parts[2]) : 1.0f;
            int colon = keyStr.indexOf(':');
            String namespace = colon > 0 ? keyStr.substring(0, colon) : "minecraft";
            String path      = colon > 0 ? keyStr.substring(colon + 1) : keyStr;
            player.playSound(Sound.sound(Key.key(namespace, path), Sound.Source.MASTER, volume, pitch));
        } catch (Exception ignored) {}
    }

    private static List<LinkButton> linkButtons(Cfg cfg, String playerName) {
        List<LinkButton> result = new ArrayList<>();
        if (!cfg.linksEnabled()) return result;
        for (LinkButton link : cfg.linkButtons(playerName)) {
            if (!link.enabled()) continue;
            String value = link.value();
            if (value == null || value.isBlank()) continue;
            result.add(link);
        }
        return result;
    }

    private static ActionButton linkButton(LinkButton link) {
        ClickEvent clickEvent = link.action() == LinkButton.Action.COPY
                ? ClickEvent.copyToClipboard(link.value())
                : ClickEvent.openUrl(link.value());
        return ActionButton.builder(link.label())
                .width(link.width())
                .action(DialogAction.staticAction(clickEvent))
                .build();
    }

    private static java.lang.reflect.Method findCallbackSam() {
        for (java.lang.reflect.Method m : DialogActionCallback.class.getMethods()) {
            if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())
                    && m.getDeclaringClass() != Object.class) {
                return m;
            }
        }
        return null;
    }

    private static void invokeCallback(DialogActionCallback cb, DialogResponseView r, Audience a) {
        if (CALLBACK_SAM == null) {
            if (!callbackWarningLogged) {
                callbackWarningLogged = true;
                com.authmebia.AuthMeBia plugin = com.authmebia.AuthMeBia.get();
                if (plugin != null) plugin.getLogger().warning("DialogActionCallback SAM unavailable; ignoring dialog button invocation");
            }
            return;
        }
        try { CALLBACK_SAM.invoke(cb, r, a); }
        catch (java.lang.reflect.InvocationTargetException e) {
            Throwable t = e.getCause();
            if (t instanceof RuntimeException re) throw re;
            if (t instanceof Error err) throw err;
        } catch (IllegalAccessException ignored) {}
    }

    public static void runCallback(DialogActionCallback cb, DialogResponseView r, Audience a) {
        invokeCallback(cb, r, a);
    }
}
