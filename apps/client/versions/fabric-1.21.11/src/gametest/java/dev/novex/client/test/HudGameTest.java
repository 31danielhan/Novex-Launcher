package dev.novex.client.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.novex.client.core.NovexCore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * Walks through Novex Client: the title screen button and settings, then in a world the HUD, zoom,
 * the HUD editor (dragging an element), the settings from the editor, and motion blur.
 */
public class HudGameTest implements FabricClientGameTest {
	/** A solid skin the launcher would have downloaded for an offline account. */
	private static void writeSkin() {
		try {
			java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			for (int x = 0; x < 64; x++) for (int y = 0; y < 64; y++) image.setRGB(x, y, 0xFFFF00FF);
			java.nio.file.Path config = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
			javax.imageio.ImageIO.write(image, "png", config.resolve("novex-skin.png").toFile());
			java.nio.file.Files.writeString(config.resolve("novex-skin.txt"), "Test\nslim\n");
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void checkSkin(ClientGameTestContext ctx) {
		check(ctx.computeOnClient(mc -> {
			var skin = mc.player.getSkin();
			return skin.body().texturePath().getPath().equals("offline_skin")
					&& skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
		}), "The offline skin wasn't applied");
		ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(5);
		ctx.takeScreenshot("novex-offline-skin");
		ctx.runOnClient(mc -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
		try {
			java.nio.file.Path config = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
			java.nio.file.Files.deleteIfExists(config.resolve("novex-skin.png"));
			java.nio.file.Files.deleteIfExists(config.resolve("novex-skin.txt"));
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// The skin the launcher leaves for the home page's player model: NOVEX_TEST_MENU_SKIN if set.
		String menuSkin = System.getenv("NOVEX_TEST_MENU_SKIN");
		if (menuSkin != null) {
			try {
				java.nio.file.Path config = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
				java.nio.file.Files.copy(java.nio.file.Paths.get(menuSkin), config.resolve("novex-menu-skin.png"),
						java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				java.nio.file.Files.writeString(config.resolve("novex-menu-skin.txt"), "Test\nwide\n");
			} catch (java.io.IOException e) {
				throw new AssertionError(e);
			}
		}
		// Custom home page (on by default): Novex's own title screen replaces Minecraft's.
		ctx.waitTicks(menuSkin != null ? 80 : 40);
		check(ctx.computeOnClient(mc -> mc.screen != null && mc.screen.getClass().getSimpleName().equals("NovexScreen")),
				"The custom home page didn't replace the title screen");
		ctx.takeScreenshot("novex-home");
		// The rest starts from Minecraft's title screen; the home page comes back on after it.
		ctx.runOnClient(mc -> {
			dev.novex.client.core.NovexCore.config.customHome = false;
			mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
		});
		// Title screen: the Novex Client button opens the settings. Buttons ignore clicks while the
		// title screen fades in, so wait that out first.
		ctx.waitTicks(40);
		ctx.takeScreenshot("novex-title");
		// The test's simulated clicks don't reach vanilla title-screen buttons (not even Singleplayer),
		// so find ours and press it directly.
		check(ctx.computeOnClient(mc -> {
			for (var w : net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(mc.screen)) {
				if (w instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("Novex Client")) {
					b.onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN, 0, 0));
					return true;
				}
			}
			return false;
		}), "No Novex Client button on the title screen");
		ctx.waitTicks(3);
		ctx.takeScreenshot("novex-settings-title");
		ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
		ctx.waitTicks(7);
		check(ctx.computeOnClient(mc -> mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen),
				"Esc didn't close the menu back to the title screen");
		ctx.runOnClient(mc -> dev.novex.client.core.NovexCore.config.customHome = true);

		writeSkin();
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getClientWorld().waitForChunksRender();
			checkSkin(ctx);
			ctx.getInput().holdKey(o -> o.keyUp);
			ctx.waitTicks(10);
			ctx.takeScreenshot("novex-hud");
			ctx.runOnClient(mc -> NovexCore.config.minimap = true);
			ctx.waitTicks(10);
			ctx.takeScreenshot("novex-minimap");
			ctx.getInput().releaseKey(o -> o.keyUp);
			ctx.getInput().holdKey(InputConstants.KEY_C);
			ctx.waitTicks(10);
			ctx.takeScreenshot("novex-zoom");
			ctx.getInput().releaseKey(InputConstants.KEY_C);

			// Right Shift opens the menu while hitboxes are enabled.
			ctx.runOnClient(mc -> NovexCore.config.hitboxes = true);
			ctx.getInput().pressKey(InputConstants.KEY_RSHIFT);
			ctx.waitTicks(9);
			check(ctx.computeOnClient(mc -> mc.screen != null && mc.screen.getClass().getSimpleName().equals("NovexScreen")),
					"Right Shift did not open Novex while hitboxes were enabled");
			ctx.takeScreenshot("novex-settings");
			int[] gui = ctx.computeOnClient(mc -> new int[] {mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()});
			float ps = Math.min(1f, Math.min((gui[0] - 12f) / 560, (gui[1] - 12f) / 300));
			float px = (gui[0] - 560 * ps) / 2f, py = (gui[1] - 300 * ps) / 2f;
			// Edit HUD in the sidebar opens the editor: drag the centered status strip to the middle of the right side.
			click(ctx, px + 50 * ps, py + 209 * ps);
			ctx.waitTicks(3);
			ctx.takeScreenshot("novex-editor");
			drag(ctx, gui[0] / 2, 14, gui[0] - 120, gui[1] / 2 - 60);
			ctx.takeScreenshot("novex-editor-dragged");
			check(ctx.computeOnClient(mc -> NovexCore.config.hud.containsKey("status")), "Dragging didn't move the status strip");

			// Esc goes back to the menu, then closes it.
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(2);
			check(ctx.computeOnClient(mc -> mc.screen) != null, "Esc in the editor didn't go back to the menu");
			ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
			ctx.waitTicks(7);
			check(ctx.computeOnClient(mc -> mc.screen) == null, "Esc didn't close the menu");
			ctx.takeScreenshot("novex-hud-moved");

			// Motion blur: tilt the view quickly so the horizon blurs; screenshot on the frame of the last
			// turn, once without blur and once with it.
			for (boolean blur : new boolean[] {false, true}) {
				ctx.runOnClient(mc -> {
					NovexCore.config.motionBlur = blur;
					NovexCore.config.motionBlurStrength = 100;
					mc.player.setXRot(10f);
				});
				ctx.waitTicks(3);
				for (int i = 0; i < 4; i++) {
					ctx.runOnClient(mc -> mc.player.setXRot(mc.player.getXRot() - 4f));
					ctx.waitTicks(1);
				}
				ctx.runOnClient(mc -> mc.player.setXRot(mc.player.getXRot() - 4f));
				ctx.takeScreenshot(blur ? "novex-motion-blur" : "novex-motion-sharp");
			}
			ctx.runOnClient(mc -> {
				NovexCore.config.motionBlur = false;
				NovexCore.config.hitboxes = false;
				NovexCore.config.minimap = false;
				NovexCore.config.hud.clear();
			});
		}
		// Fabric checks that a test ends on Minecraft's own title screen.
		ctx.runOnClient(mc -> {
			dev.novex.client.core.NovexCore.config.customHome = false;
			mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
		});
		ctx.waitTicks(2);
	}

	/**
	 * Moves the cursor to a GUI-scaled point. The input API works in window coordinates, which on a
	 * high-density display are smaller than the framebuffer, so scale by window size over GUI size.
	 */
	private static void moveTo(ClientGameTestContext ctx, double x, double y) {
		double scale = ctx.computeOnClient(mc -> (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth());
		ctx.getInput().setCursorPos(x * scale, y * scale);
	}

	private static void click(ClientGameTestContext ctx, double x, double y) {
		moveTo(ctx, x, y);
		ctx.waitTicks(1);
		ctx.getInput().pressMouse(0);
	}

	private static void drag(ClientGameTestContext ctx, double x1, double y1, double x2, double y2) {
		moveTo(ctx, x1, y1);
		ctx.waitTicks(1);
		ctx.getInput().holdMouse(0);
		for (int i = 1; i <= 5; i++) {
			moveTo(ctx, x1 + (x2 - x1) * i / 5, y1 + (y2 - y1) * i / 5);
			ctx.waitTicks(1);
		}
		ctx.getInput().releaseMouse(0);
		ctx.waitTicks(2);
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}
}
