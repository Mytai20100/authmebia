package com.authmebia.bootstrap;

import com.authmebia.dialog.custommenu.MenuRegistryState;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;

@SuppressWarnings("UnstableApiUsage")
public final class AuthMeBiaBootstrap implements PluginBootstrap {

    private static final String DIALOG_REGISTRY_CLASS =
            "io.papermc.paper.registry.keys.tags.DialogTagKeys";

    @Override
    public void bootstrap(BootstrapContext context) {
        try {
            Class.forName(DIALOG_REGISTRY_CLASS);
        } catch (Throwable t) {
            MenuRegistryState.markApiPresent(false);
            MenuRegistryState.markFailed("this server has no dialog registry (needs Paper 1.21.7+)");
            return;
        }

        MenuRegistryState.markApiPresent(true);
        try {
            CustomMenuBootstrap.register(context);
        } catch (Throwable t) {
            MenuRegistryState.markFailed(t.toString());
            context.getLogger().warn("custom_menus could not be registered: " + t);
        }
    }
}
