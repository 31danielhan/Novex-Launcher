package dev.novex.client.test;

import dev.novex.client.core.NovexCore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.screens.TitleScreen;

public final class HitboxesGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		boolean customHome = ctx.computeOnClient(mc -> NovexCore.config.customHome);
		ctx.runOnClient(mc -> {
			NovexCore.config.customHome = false;
			mc.gui.setScreen(new TitleScreen());
		});
		try (var world = ctx.worldBuilder().create()) {
			world.getConnection().waitForChunksRender(true, 1200);
			for (boolean enabled : new boolean[] {true, false}) {
				ctx.runOnClient(mc -> NovexCore.config.hitboxes = enabled);
				ctx.waitTicks(2);
				boolean observed = ctx.computeOnClient(mc -> mc.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES));
				if (observed != enabled) throw new AssertionError("Minecraft hitbox overlay should be " + enabled);
			}
			System.out.println("[Novex test] Hitbox overlay enabled and disabled successfully.");
		}
		ctx.runOnClient(mc -> mc.gui.setScreen(new TitleScreen()));
		ctx.waitTicks(2);
		ctx.runOnClient(mc -> NovexCore.config.customHome = customHome);
	}
}
