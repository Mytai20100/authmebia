package com.authmebia.bootstrap;

import com.authmebia.dialog.custommenu.CustomMenu;
import com.authmebia.dialog.custommenu.CustomMenuRegistrar;
import com.authmebia.dialog.custommenu.MenuRegistryState;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;

import java.util.List;

final class CustomMenuBootstrap {

    private CustomMenuBootstrap() {}

    static void register(BootstrapContext context) {
        int defaultWidth = 200;
        List<CustomMenu> menus = CustomMenuRegistrar.readMenus(context, defaultWidth);
        if (menus.isEmpty()) {
            MenuRegistryState.markRegistered(0);
            return;
        }
        int skipped = CustomMenuRegistrar.register(context, menus, "authmebia");
        int enabled = 0;
        for (CustomMenu menu : menus) {
            if (menu.enabled()) enabled++;
        }
        int registered = Math.max(0, enabled - skipped);
        MenuRegistryState.markRegistered(registered);
        if (skipped > 0) {
            context.getLogger().warn(skipped + " custom_menus entr"
                    + (skipped == 1 ? "y was" : "ies were") + " skipped; see the warnings above.");
        }
    }
}
