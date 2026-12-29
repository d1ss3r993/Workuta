package dev.workutadlc.check;

import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.impl.FakePlayerModule;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Exercise the actual module against the integrated server, with no pre-placed obsidian. */
public final class CrystalCycle implements FabricClientGameTest {
    @Override public void runTest(ClientGameTestContext ctx) {
        try (var world = ctx.worldBuilder().create()) {
            ctx.waitFor(mc -> mc.player != null && mc.level != null && mc.gui.screen() == null, 600);
            ctx.waitTicks(20);
            var mm = ModuleManager.getInstance();
            var aura = mm.getCrystalAura();
            var dummy = mm.getFakePlayer();
            BlockPos origin = ctx.computeOnClient(mc -> mc.player.blockPosition().above(12));
            var id = ctx.computeOnClient(mc -> mc.player.getUUID());
            var server = ctx.computeOnClient(mc -> mc.getSingleplayerServer());
            if (server == null) throw new AssertionError("Crystal test needs a local world");
            server.execute(() -> {
                server.setDifficulty(Difficulty.NORMAL, true);
                var player = server.getPlayerList().getPlayer(id);
                player.setGameMode(GameType.CREATIVE);
                for (int x = -5; x <= 5; x++) for (int z = -5; z <= 7; z++) {
                    var pos = origin.offset(x, 0, z);
                    server.overworld().setBlockAndUpdate(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                    server.overworld().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
                player.teleportTo(origin.getX() + .5, origin.getY(), origin.getZ() + 1.8);
                player.getInventory().setItem(5, Items.OBSIDIAN.getDefaultInstance());
                player.getInventory().setItem(6, Items.END_CRYSTAL.getDefaultInstance());
            });
            ctx.waitFor(mc -> mc.player.isCreative() && mc.player.onGround()
                    && mc.player.blockPosition().equals(origin.south())
                    && mc.player.getInventory().getItem(6).is(Items.END_CRYSTAL), 120);
            try {
                ctx.runOnClient(mc -> {
                    aura.resetToDefaults();
                    dummy.resetToDefaults();
                    mc.player.setYRot(0);
                    dummy.setEnabledQuiet(true);
                });
                var botId = new int[]{-1};
                ctx.waitFor(mc -> {
                    for (var entity : mc.level.entitiesForRendering()) {
                        if (FakePlayerModule.isFakePlayer(entity)) {
                            botId[0] = entity.getId();
                            return true;
                        }
                    }
                    return false;
                }, 100);
                server.execute(() -> server.getPlayerList().getPlayer(id)
                        .teleportTo(origin.getX() + .5, origin.getY(), origin.getZ() + .5));
                ctx.waitFor(mc -> mc.player.blockPosition().equals(origin) && mc.player.onGround()
                        && Math.abs(mc.player.distanceTo(mc.level.getEntity(botId[0])) - 3.8) < .05, 100);
                ctx.runOnClient(mc -> {
                    mc.player.getInventory().setSelectedSlot(5);
                    aura.setEnabledQuiet(true);
                });
                ctx.waitFor(mc -> {
                    for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                        if (mc.level.getBlockState(origin.offset(x, 0, z)).is(Blocks.OBSIDIAN)) return true;
                    }
                    return false;
                }, 80);
                System.out.println("UI CHECK CrystalAura placed obsidian on grass, dummy at 3.8");
                int[] crystalId = {-1};
                ctx.waitFor(mc -> {
                    for (var e : mc.level.entitiesForRendering()) {
                        if (e instanceof EndCrystal && e.isAlive()) {
                            crystalId[0] = e.getId();
                            return true;
                        }
                    }
                    return false;
                }, 80);
                System.out.println("UI CHECK CrystalAura spawned crystal " + crystalId[0]);
                ctx.waitFor(mc -> mc.level.getEntity(crystalId[0]) == null, 80);
                ctx.runOnClient(mc -> {
                    if (mc.player.getInventory().getSelectedSlot() != 5) throw new AssertionError("Hotbar changed");
                    System.out.println("UI CHECK CrystalAura broke crystal and restored slot");
                });
            } finally {
                ctx.runOnClient(mc -> {
                    aura.setEnabledQuiet(false);
                    dummy.setEnabledQuiet(false);
                });
            }
        }
    }
}
