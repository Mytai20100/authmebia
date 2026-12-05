package com.authmebia.notifications;

import net.kyori.adventure.text.Component;

/**
 * One "you are not authenticated yet" screen notice. Rendered as a title plus
 * an optional subtitle; a null component means that line is not configured.
 */
public record AuthNotice(
        Component title,
        Component subtitle,
        long fadeInTicks,
        long stayTicks,
        long fadeOutTicks
) {
    public boolean isEmpty() {
        return title == null && subtitle == null;
    }
}
