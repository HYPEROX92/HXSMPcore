package me.smp.core;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.event.RegistryEvents;
import io.papermc.paper.registry.keys.DialogKeys;
import io.papermc.paper.registry.keys.tags.DialogTagKeys;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.List;

/** The HX SMP menu on the G key and the pause (Esc) screen. */
public final class MenuBootstrap implements PluginBootstrap {
    private static final TypedKey<Dialog> MENU = DialogKeys.create(Key.key("hxsmp:menu"));

    @Override
    public void bootstrap(BootstrapContext context) {
        var events = context.getLifecycleManager();
        events.registerEventHandler(RegistryEvents.DIALOG.compose(), e -> e.registry().register(MENU, b -> {
            Component name = Main.text("HX SMP", TextColor.color(0x7DD3FC)).decorate(TextDecoration.BOLD);
            b.base(DialogBase.builder(name).externalTitle(name)
                    .pause(false).afterAction(DialogBase.DialogAfterAction.NONE).build())
                    .type(DialogType.multiAction(List.of(
                                    button("Random Teleport", "/rtp"), button("RTP Queue", "/rtpq"),
                                    button("Homes", "/home"), button("Teleport Request", "/tpa"),
                                    button("Shard Shop", "/shardshop"), button("Leaderboard", "/leaderboard"),
                                    button("Settings", "/settings"), button("My Ping", "/ping")))
                            .columns(2)
                            .exitAction(ActionButton.create(Main.text("Close"), null, 150,
                                    DialogAction.customClick(Key.key("hxsmp:close"), null)))
                            .build());
        }));
        events.registerEventHandler(LifecycleEvents.TAGS.postFlatten(RegistryKey.DIALOG), e -> {
            e.registrar().addToTag(DialogTagKeys.QUICK_ACTIONS, List.of(MENU));
            e.registrar().addToTag(DialogTagKeys.PAUSE_SCREEN_ADDITIONS, List.of(MENU));
        });
    }

    private static ActionButton button(String label, String command) {
        return ActionButton.create(Main.text(label), null, 150,
                DialogAction.customClick(Key.key("hxsmp:cmd/" + command.substring(1)), null));
    }
}
