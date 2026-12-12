package com.authmebia.notifications;

import net.kyori.adventure.text.Component;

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
