package dev.workutadlc.module.impl;

import dev.workutadlc.bind.Bind;
import dev.workutadlc.module.Category;
import dev.workutadlc.module.Module;
import dev.workutadlc.module.setting.BooleanSetting;

/**
 * Movement module: prevents pushing from water currents, players, and fishing rod hooks.
 */
public final class NoPushModule extends Module {
    private final BooleanSetting water = addSetting(new BooleanSetting(
            "Вода", "Prevent water and lava currents from pushing you", true
    ));
    private final BooleanSetting players = addSetting(new BooleanSetting(
            "Игроки", "Prevent other players from pushing you", true
    ));
    private final BooleanSetting fishingRods = addSetting(new BooleanSetting(
            "Удочки", "Prevent fishing rod hooks from pulling you", true
    ));

    public NoPushModule() {
        super("no_push", "NoPush", "Disables pushing from water, players, and fishing rods",
                Category.MOVEMENT, Bind.NONE, false);
    }

    public boolean isWater() {
        return water.get();
    }

    public boolean isPlayers() {
        return players.get();
    }

    public boolean isFishingRods() {
        return fishingRods.get();
    }
}
