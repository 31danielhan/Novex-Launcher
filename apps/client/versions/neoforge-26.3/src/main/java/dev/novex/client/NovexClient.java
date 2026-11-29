package dev.novex.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.novex.client.core.Clicks;
import dev.novex.client.core.Game;
import dev.novex.client.core.Gfx;
import dev.novex.client.core.Hud;
import dev.novex.client.core.Module;
import dev.novex.client.core.NovexCore;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.components.Button;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Minecraft 26.3 on NeoForge. NeoForge's own events cover input, FOV and HUD layers, so no mixins. */
@Mod(value = "novex_client", dist = Dist.CLIENT)
public final class NovexClient {
	private static final KeyMapping.Category CATEGORY =
			new KeyMapping.Category(Identifier.fromNamespaceAndPath(NovexCore.ID, "main"));
	private static final EquipmentSlot[] SLOTS = {
		EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND
	};
	static final KeyMapping menuKey = new KeyMapping("key.novex-client.menu", InputConstants.KEY_RSHIFT, CATEGORY);
	private static final KeyMapping zoomKey = new KeyMapping("key.novex-client.zoom", InputConstants.KEY_C, CATEGORY);
	private static boolean smoothBeforeZoom;
	private static boolean applied;

	public NovexClient(IEventBus modBus) {
		NovexCore.init(FMLPaths.CONFIGDIR.get());
		NovexCore.modules = Module.WITH_BLUR;
		NovexCore.onChange = () -> apply(Minecraft.getInstance());
		NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post e) -> {
			Screen screen = e.getScreen();
			Minecraft mc = Minecraft.getInstance();
			int width = screen.width, height = screen.height;
			// Custom home page: Novex's own title screen instead of Minecraft's.
			if (screen instanceof TitleScreen && NovexCore.config.customHome) {
				mc.gui.setScreen(NovexScreen.home());
				return;
			}
			// A Novex Client button on the title screen, above Singleplayer.
			if (screen instanceof TitleScreen && NovexCore.config.titleButton) e.addListener(Button.builder(Component.literal(dev.novex.client.core.Lang.tr("Novex Client")),
						b -> mc.gui.setScreen(new NovexScreen(screen, true)))
						.bounds(width / 2 - 100, height / 4 + 24, 200, 20).build());
		});
		// The menu key opens the menu from any other screen too (menus, inventories, pause).
		NeoForge.EVENT_BUS.addListener((ScreenEvent.KeyPressed.Post e) -> {
			Screen s = e.getScreen();
			if (menuKey.matches(e.getKeyEvent()) && !(s instanceof NovexScreen) && !(s instanceof ChatScreen))
				Minecraft.getInstance().gui.setScreen(new NovexScreen(s, true));
		});
		modBus.addListener((RegisterKeyMappingsEvent e) -> {
			e.registerCategory(CATEGORY);
			e.register(menuKey);
			e.register(zoomKey);
		});
		modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(
				Identifier.fromNamespaceAndPath(NovexCore.ID, "hud"), (g, delta) -> Hud.draw(gfx(g), GAME)));
		NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick(Minecraft.getInstance()));
		NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Pre e) -> {
			if (e.getAction() == InputConstants.PRESS && Minecraft.getInstance().gui.screen() == null)
				Clicks.press(e.getButton());
		});
		NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> e.setFOV(NovexCore.zoomedFov(e.getFOV())));
	}

	/** Puts settings that vanilla already has (toggle sprint) into the game's options. */
	static void apply(Minecraft mc) {
		if (mc.options.toggleSprint().get() != NovexCore.config.toggleSprint)
			mc.options.toggleSprint().set(NovexCore.config.toggleSprint);
	}

	private static void tick(Minecraft mc) {
		if (NovexCore.hitboxesChanged()) {
			mc.debugEntries.setStatus(
					net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES,
					NovexCore.config.hitboxes
							? net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON
							: net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.NEVER);
		}
		if (!applied) {
			apply(mc);
			applied = true;
		}
		while (menuKey.consumeClick()) {
			if (!(mc.gui.screen() instanceof NovexScreen)) mc.gui.setScreen(new NovexScreen(mc.gui.screen(), true));
		}

		// Smooth camera while zoomed, like a spyglass; put the player's own choice back afterwards.
		boolean z = NovexCore.config.zoom && zoomKey.isDown() && mc.gui.screen() == null;
		if (z && !NovexCore.zooming) {
			smoothBeforeZoom = mc.options.smoothCamera;
			mc.options.smoothCamera = true;
		} else if (!z && NovexCore.zooming) {
			mc.options.smoothCamera = smoothBeforeZoom;
		}
		NovexCore.zooming = z;
	}

	/**
	 * The menu's smooth font (Poppins) for each GUI scale, from assets/novex-client/font/ui_N.json. Each
	 * is drawn at exactly the screen's resolution at its scale, so text stays sharp at any GUI scale.
	 */
	private static final net.minecraft.network.chat.Style[] UI_FONTS = new net.minecraft.network.chat.Style[9];
	static {
		for (int n = 1; n <= 8; n++) UI_FONTS[n] = net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath("novex-client", "ui_" + n)));
	}

	private static net.minecraft.network.chat.Style uiFont() {
		int scale = (int) Math.round(net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale() * drawScale);
		return UI_FONTS[Math.max(1, Math.min(8, scale))];
	}

	/** Line icons (core Icons), small and big, per GUI scale like the UI font: icons_N.json, icons_big_N.json. */
	private static final net.minecraft.network.chat.Style[] ICON_FONTS = new net.minecraft.network.chat.Style[9], BIG_ICON_FONTS = new net.minecraft.network.chat.Style[9];
	static {
		for (int n = 1; n <= 8; n++) {
			ICON_FONTS[n] = net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath("novex-client", "icons_" + n)));
			BIG_ICON_FONTS[n] = net.minecraft.network.chat.Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath("novex-client", "icons_big_" + n)));
		}
	}

	static net.minecraft.network.chat.Component iconText(int codepoint, boolean big) {
		int scale = Math.max(1, Math.min(8, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale() * drawScale)));
		return net.minecraft.network.chat.Component.literal(new String(Character.toChars(codepoint))).withStyle((big ? BIG_ICON_FONTS : ICON_FONTS)[scale]);
	}

	static net.minecraft.network.chat.Component ui(String s) {
		return net.minecraft.network.chat.Component.literal(s).withStyle(uiFont());
	}

	/** How much the drawing is scaled right now (Gfx.push), so text picks glyphs made for its real size. */
	static float drawScale = 1f;
	private static final java.util.ArrayDeque<Float> SCALES = new java.util.ArrayDeque<Float>();

	static Gfx gfx(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		return new Gfx() {
			public int width() { return g.guiWidth(); }
			public int height() { return g.guiHeight(); }
			public float pixels() { return (float) mc.getWindow().getGuiScale(); }
			public void fill(int x1, int y1, int x2, int y2, int color) { g.fill(x1, y1, x2, y2, color); }
			public void text(String s, int x, int y, int color, boolean shadow) {
				if (NovexCore.uiFont && SdfText.TEXT.can(s)) SdfText.TEXT.draw(g, s, x, y, color);
				else if (NovexCore.uiFont) g.text(mc.font, ui(s), x, y, color, false);
				else g.text(mc.font, s, x, y, color, shadow);
			}
			public int textWidth(String s) {
				if (NovexCore.uiFont && SdfText.TEXT.can(s)) return (int) Math.ceil(SdfText.TEXT.width(s));
				return NovexCore.uiFont ? mc.font.width(ui(s)) : mc.font.width(s);
			}
			public int lineHeight() { return mc.font.lineHeight; }
			public void item(Object stack, int x, int y) { g.item((ItemStack) stack, x, y); }

			public void push(float x, float y, float scale) {
				SCALES.push(drawScale);
				drawScale *= scale;
				g.pose().pushMatrix();
				g.pose().translate(x, y);
				g.pose().scale(scale, scale);
			}

			public void pop() {
				g.pose().popMatrix();
				drawScale = SCALES.isEmpty() ? 1f : SCALES.pop();
			}

			public boolean icon(String id, int x, int y) {
				try {
					ItemStack stack = NovexClient.icon(id);
					if (stack.isEmpty()) return false;
					g.item(stack, x, y);
					return true;
				} catch (RuntimeException e) {
					// Items can't be made before their components are bound (title screen on 1.20.5+).
					return false;
				}
			}

			public boolean symbol(int codepoint, int x, int y, boolean big, int color) {
				if (SdfText.ICONS.icon(g, codepoint, x, y, big ? dev.novex.client.core.Icons.BIG : dev.novex.client.core.Icons.SMALL, color)) return true;
				g.text(mc.font, iconText(codepoint, big), x, y, color, false);
				return true;
			}

			public boolean mask(int key, int size, Gfx.MaskSource source, float x1, float y1, float x2, float y2, boolean flipX,
					boolean flipY, int color) {
				Picture.mask(g, key, size, source, x1, y1, x2, y2, flipX, flipY, color);
				return true;
			}

			public boolean glass(float x1, float y1, float x2, float y2, float radius, int style, int color) {
				int px = Math.round((float) (radius * mc.getWindow().getGuiScale() * drawScale));
				Glass.draw(g, x1, y1, x2, y2, px, style, color);
				return true;
			}

			public boolean image(int[] argb, int w, int h, int version, float x, float y, float scale) {
				Picture.draw(g, argb, w, h, version, x, y, scale);
				return true;
			}

			public void clip(int x1, int y1, int x2, int y2) { g.enableScissor(x1, y1, x2, y2); }

			public void noClip() { g.disableScissor(); }
		};
	}


	/** Sizes only, for mouse handling outside a frame. */
	static Gfx measure(int width, int height) {
		Minecraft mc = Minecraft.getInstance();
		return new Gfx() {
			public int width() { return width; }
			public int height() { return height; }
			public void fill(int x1, int y1, int x2, int y2, int color) {}
			public void text(String s, int x, int y, int color, boolean shadow) {}
			public int textWidth(String s) { return mc.font.width(s); }
			public int lineHeight() { return mc.font.lineHeight; }
			public void item(Object stack, int x, int y) {}
			public void push(float x, float y, float scale) {}
			public void pop() {}
			public boolean icon(String id, int x, int y) { return false; }
			public void clip(int x1, int y1, int x2, int y2) {}
			public void noClip() {}
		};
	}


	private static final java.util.Map<String, ItemStack> ICONS = new java.util.HashMap<>();

	/**
	 * Item stacks for module icons, by id; empty when this version has no such item. Only kept once
	 * made, since making one fails before item components are bound.
	 */
	static ItemStack icon(String id) {
		ItemStack stack = ICONS.get(id);
		if (stack == null) {
			net.minecraft.resources.Identifier rl = net.minecraft.resources.Identifier.tryParse(id);
			stack = rl == null ? ItemStack.EMPTY : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(rl));
			ICONS.put(id, stack);
		}
		return stack;
	}

	static final Game GAME = new Game() {
		private Minecraft mc() { return Minecraft.getInstance(); }

		public boolean active() { return mc().player != null && (NovexCore.config.hitboxes || !mc().getDebugOverlay().showDebugScreen()); }
		public int fps() { return mc().getFps(); }

		public int ping() {
			Minecraft mc = mc();
			if (mc.isLocalServer() || mc.getConnection() == null) return -1;
			PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
			return info == null ? -1 : info.getLatency();
		}

		public double x() { return mc().player.getX(); }
		public double y() { return mc().player.getY(); }
		public double z() { return mc().player.getZ(); }
		public String facing() { return mc().player.getDirection().getName(); }

		public String playerName() { return mc().player.getName().getString(); }

		public String menuBinding() { return menuKey.getTranslatedKeyMessage().getString(); }
		public String zoomBinding() { return zoomKey.getTranslatedKeyMessage().getString(); }

		public Object mapWorld() { return mc().level; }

		public int surfaceColor(int x, int z) {
			var level = mc().level;
			if (!level.getChunkSource().hasChunk(x >> 4, z >> 4)) return 0;
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
			var pos = new net.minecraft.core.BlockPos(x, y, z);
			return 0xFF000000 | level.getBlockState(pos).getMapColor(level, pos).col;
		}

		public float mapYaw() { return mc().player.getYRot(); }

		public boolean down(Key key) {
			var o = mc().options;
			return switch (key) {
				case UP -> o.keyUp.isDown();
				case LEFT -> o.keyLeft.isDown();
				case DOWN -> o.keyDown.isDown();
				case RIGHT -> o.keyRight.isDown();
				case JUMP -> o.keyJump.isDown();
				case ATTACK -> o.keyAttack.isDown();
				case USE -> o.keyUse.isDown();
			};
		}

		public List<Piece> armor() {
			List<Piece> out = new ArrayList<>();
			for (EquipmentSlot slot : SLOTS) {
				ItemStack s = mc().player.getItemBySlot(slot);
				if (!s.isEmpty())
					out.add(Hud.piece(s, s.isDamageableItem(), s.getMaxDamage(), s.getDamageValue(), s.getCount()));
			}
			return out;
		}

		public List<Effect> effects() {
			List<Effect> out = new ArrayList<>();
			for (MobEffectInstance e : mc().player.getActiveEffects())
				out.add(new Effect(e.getEffect().value().getDescriptionId(), e.getEffect().value().getDisplayName().getString(), e.getAmplifier(),
						e.getDuration(), e.isInfiniteDuration()));
			return out;
		}

		public int blocksToBuildLimit() { return -1; }
	};
}
