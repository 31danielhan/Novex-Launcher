package dev.novex.client.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The HUD: a set of elements the player can move and resize in the editor. Text sits on a soft dark
 * plate so it reads on any terrain.
 */
public final class Hud {
	static final int TEXT = 0xFFF2F4F5;
	static final int DIM = 0xFFA9B2BA;
	static final int KEY_DOWN = 0xCCF2F4F5;
	static final int ACCENT = 0xFF76BA7C;
	static final int LOW = 0xFFF0766A;

	/** One movable piece of the HUD. Sizes are unscaled pixels. */
	public abstract static class Element {
		public final String id;
		public final Module module;

		Element(String id, Module module) {
			this.id = id;
			this.module = module;
		}

		abstract int width(Gfx g, Game game, boolean preview);

		abstract int height(Gfx g, Game game, boolean preview);

		/** Draws at (0, 0); the caller has already moved and scaled. */
		abstract void draw(Gfx g, Game game, boolean preview);

		/** Where it goes before the player moves it, in pixels. */
		abstract float[] defaultSpot(Gfx g, Game game, boolean preview, float scale);

		public boolean enabled() {
			return module.get(NovexCore.config);
		}
	}

	public static final List<Element> ELEMENTS = new ArrayList<Element>();
	private static final Status STATUS = new Status();
	private static final Effects EFFECTS = new Effects();
	private static final java.util.Map<Element, Long> visibleSince = new java.util.IdentityHashMap<>();

	static {
		ELEMENTS.add(new Line("fps", Module.FPS, 0) {
			String text(Game game, boolean preview) {
				return game.fps() + " FPS";
			}
		});
		ELEMENTS.add(new Line("cps", Module.CPS, 1) {
			String text(Game game, boolean preview) {
				return Clicks.left() + " | " + Clicks.right() + " CPS";
			}
		});
		ELEMENTS.add(new Line("ping", Module.PING, 2) {
			String text(Game game, boolean preview) {
				int ping = game.active() ? game.ping() : -1;
				return ping >= 0 ? ping + " ms" : preview ? "24 ms" : null;
			}
		});
		ELEMENTS.add(STATUS);
		ELEMENTS.add(new Coordinates());
		ELEMENTS.add(new Keystrokes());
		ELEMENTS.add(new Armor());
		ELEMENTS.add(EFFECTS);
		ELEMENTS.add(new Music());
		ELEMENTS.add(new Keybinds());
		ELEMENTS.add(new Minimap());
	}

	public static Layout layout(Element e, Gfx g, Game game, boolean preview) {
		Layout l = NovexCore.config.hud.get(e.id);
		if (l != null) return l;
		float scale = NovexCore.config.hudSize.getOrDefault(e.id, 1f);
		boolean font = NovexCore.uiFont;
		NovexCore.uiFont = true;
		try {
			float[] spot = e.defaultSpot(g, game, preview, scale);
			return new Layout(spot[0] / g.width(), spot[1] / g.height(), scale);
		} finally {
			NovexCore.uiFont = font;
		}
	}

	/** Pixel box of an element on screen: x, y, width, height, kept inside the screen. */
	public static float[] box(Element e, Gfx g, Game game, boolean preview) {
		boolean font = NovexCore.uiFont;
		NovexCore.uiFont = true;
		try {
			Layout l = layout(e, g, game, preview);
			float w = e.width(g, game, preview) * l.scale;
			float h = e.height(g, game, preview) * l.scale;
			float x = Math.max(0, Math.min(g.width() - w, l.x * g.width()));
			float y = Math.max(0, Math.min(g.height() - h, l.y * g.height()));
			return new float[] {x, y, w, h};
		} finally {
			NovexCore.uiFont = font;
		}
	}

	static void drawElement(Gfx g, Game game, Element e, boolean preview) {
		float[] b = box(e, g, game, preview);
		float scale = layout(e, g, game, preview).scale;
		boolean font = NovexCore.uiFont;
		Shapes.density(g.pixels() * scale);
		Long since = preview ? null : visibleSince.get(e);
		float in = since == null ? 1 : Motion.ease((System.nanoTime() - since) / 2.6e8f);
		float shrink = scale * 0.035f * (1 - in);
		g.push(b[0] + b[2] * 0.0175f * (1 - in), b[1] + 6 * (1 - in), scale - shrink);
		NovexCore.uiFont = true;
		try {
			e.draw(g, game, preview);
		} finally {
			NovexCore.uiFont = font;
			g.pop();
			Shapes.density(g.pixels());
		}
	}

	/** Keeps the minimap clear of the status strip in narrow GUI layouts. */
	static float statusBottom(Gfx g, Game game, boolean preview, float leftWidth) {
		if (!STATUS.enabled() || NovexCore.config.hud.containsKey(STATUS.id)) return 8;
		float[] status = box(STATUS, g, game, preview);
		return leftWidth + 14 > status[0] ? status[1] + status[3] + 6 : 8;
	}

	public static void draw(Gfx g, Game game) {
		NowPlaying.keep(NovexCore.config.music);
		// The editor draws its own copy, so it can show elements even on the title screen.
		if (!NovexCore.config.minimap || !game.active()) Minimap.release();
		if (!game.active()) {
			visibleSince.clear();
			return;
		}
		if (NovexCore.editing) return;
		drawWidgets(g, game);
	}

	static void drawWidgets(Gfx g, Game game) {
		EFFECTS.update(game);
		long now = System.nanoTime();
		for (Element e : ELEMENTS) {
			if (e.enabled() && e.height(g, game, false) > 0) {
				visibleSince.putIfAbsent(e, now);
				drawElement(g, game, e, false);
			} else {
				visibleSince.remove(e);
			}
		}
		Config c = NovexCore.config;
		if (c.buildLimit) buildLimit(g, game);
		if (NovexCore.zooming) {
			String z = Lang.tr("Zoom {n}x", "n", Math.round(c.zoomFactor));
			g.text(z, (g.width() - g.textWidth(z)) / 2, g.height() / 2 + 12, ACCENT, true);
		}
	}

	/** Warns under the crosshair once the player is within 10 blocks of the limit. */
	private static void buildLimit(Gfx g, Game game) {
		int left = game.blocksToBuildLimit();
		if (left < 0 || left > 10) return;
		String s = left == 0 ? Lang.tr("Build limit reached") : left == 1 ? Lang.tr("1 block to build limit") : Lang.tr("{n} blocks to build limit", "n", left);
		g.text(s, (g.width() - g.textWidth(s)) / 2, g.height() / 2 + 24, left <= 3 ? LOW : TEXT, true);
	}

	static int textColor() {
		return 0xFF000000 | NovexCore.config.hudTextColor;
	}

	private static int plateColor() {
		return Math.round(NovexCore.config.hudPlateOpacity * 2.55f) << 24;
	}

	private static boolean shadow() {
		return NovexCore.config.hudShadow;
	}

	static void label(Gfx g, String value, int x, int y, int tint, boolean shadow) {
		if (shadow) g.text(value, x + 1, y + 1, 0xB8000000, false);
		g.text(value, x, y, tint, false);
	}

	/** The same rounded glass surface used by the Novex menu, with a cross-version fallback. */
	static void card(Gfx g, int x, int y, int w, int h) {
		if (!NovexCore.config.hudPlates || NovexCore.config.hudPlateOpacity == 0) return;
		int tint = plateColor() | 0x101820;
		if (!g.glass(x, y, x + w, y + h, 5, 1, tint)) {
			Shapes.round(g, x, y, x + w, y + h, 5, tint);
		}
	}

	private static void glyph(Gfx g, int glyph, int x, int y, int color) {
		if (!g.symbol(glyph, x, y, false, color)) g.fill(x + 4, y + 4, x + 8, y + 8, color);
	}

	private static String liveName(Game game) {
		return game.active() ? game.playerName() : Lang.tr("Player");
	}

	private static boolean individual(String id) {
		Config c = NovexCore.config;
		return c.hud.containsKey(id) || c.hudSize.getOrDefault(id, 1f) != 1f;
	}

	/** Metric with its own position or size saved by the player. */
	private abstract static class Line extends Element {
		private final int slot;

		Line(String id, Module m, int slot) {
			super(id, m);
			this.slot = slot;
		}

		abstract String text(Game game, boolean preview);

		public boolean enabled() {
			return super.enabled() && individual(id);
		}

		int width(Gfx g, Game game, boolean preview) {
			String t = text(game, preview);
			return t == null ? 0 : 23 + g.textWidth(t);
		}

		int height(Gfx g, Game game, boolean preview) {
			return text(game, preview) == null ? 0 : g.lineHeight() + 9;
		}

		void draw(Gfx g, Game game, boolean preview) {
			String t = text(game, preview);
			if (t == null) return;
			card(g, 0, 0, width(g, game, preview), height(g, game, preview));
			glyph(g, module.glyph, 5, 3, DIM);
			label(g, t, 18, 5, textColor(), shadow());
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			return new float[] {8, 8 + slot * (g.lineHeight() + 11) * scale};
		}
	}

	private static final class Status extends Element {
		Status() { super("status", Module.FPS); }

		private String[] labels(Gfx g, Game game, boolean preview) {
			Config c = NovexCore.config;
			int ping = game.active() && c.ping && !individual("ping") ? game.ping() : -1;
			return new String[] {
				"Novex",
				c.fps && !individual("fps") ? game.fps() + " FPS" : null,
				c.cps && !individual("cps") ? Clicks.left() + " / " + Clicks.right() + " CPS" : null,
				c.ping && !individual("ping") && (ping >= 0 || preview) ? (ping < 0 ? 24 : ping) + " ms" : null,
				ClientGui.fit(g, liveName(game), 96),
			};
		}

		public boolean enabled() {
			Config c = NovexCore.config;
			return c.fps && !individual("fps") || c.cps && !individual("cps") || c.ping && !individual("ping");
		}

		int width(Gfx g, Game game, boolean preview) {
			int w = 6;
			for (String label : labels(g, game, preview)) if (label != null) w += 23 + g.textWidth(label);
			return w;
		}

		int height(Gfx g, Game game, boolean preview) { return g.lineHeight() + 10; }

		void draw(Gfx g, Game game, boolean preview) {
			int h = height(g, game, preview);
			String[] labels = labels(g, game, preview);
			int[] icons = {Icons.LOGO, Icons.GAUGE, Icons.MOUSE_CLICK, Icons.WIFI, Icons.USER};
			card(g, 0, 0, width(g, game, preview), h);
			int x = 6;
			for (int i = 0; i < labels.length; i++) {
				String label = labels[i];
				if (label == null) continue;
				if (i > 0) g.fill(x - 4, 5, x - 3, h - 5, 0x40FFFFFF);
				glyph(g, icons[i], x, (h - Icons.SMALL) / 2, i == 0 ? ACCENT : DIM);
				label(g, label, x + 15, 5, textColor(), shadow());
				x += 23 + g.textWidth(label);
			}
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			return new float[] {(g.width() - width(g, game, preview) * scale) / 2, 8};
		}
	}

	private static final class Coordinates extends Element {
		Coordinates() { super("coordinates", Module.COORDINATES); }

		private String text(Game game) {
			Config c = NovexCore.config;
			String f = "%." + c.coordinatesDecimals + "f";
			String at = game.active()
					? String.format(java.util.Locale.ROOT, f + " X   " + f + " Y   " + f + " Z", game.x(), game.y(), game.z())
					: "128 X   64 Y   -256 Z";
			return c.coordinatesFacing ? at + "   |   " + Lang.tr(game.active() ? game.facing() : "north") : at;
		}

		int width(Gfx g, Game game, boolean preview) { return 24 + g.textWidth(text(game)); }
		int height(Gfx g, Game game, boolean preview) { return g.lineHeight() + 10; }

		void draw(Gfx g, Game game, boolean preview) {
			int h = height(g, game, preview);
			card(g, 0, 0, width(g, game, preview), h);
			glyph(g, Icons.COMPASS, 5, (h - Icons.SMALL) / 2, DIM);
			label(g, text(game), 19, 5, textColor(), shadow());
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			// The vanilla hotbar is 182 GUI pixels wide and centered at the bottom.
			boolean clearsHotbar = width(g, game, preview) * scale + 16 < (g.width() - 182) / 2f;
			int bottom = clearsHotbar ? 8 : 43;
			return new float[] {8, g.height() - bottom - height(g, game, preview) * scale};
		}
	}

	private static final class Keybinds extends Element {
		private static final int W = 134;

		Keybinds() { super("keybinds", Module.KEYBINDS); }

		int width(Gfx g, Game game, boolean preview) { return W; }

		int height(Gfx g, Game game, boolean preview) {
			return 9 + (NovexCore.config.zoom ? 3 : 2) * (g.lineHeight() + 5);
		}

		void draw(Gfx g, Game game, boolean preview) {
			int row = g.lineHeight() + 5;
			card(g, 0, 0, W, height(g, game, preview));
			glyph(g, Icons.KEYBOARD, 6, 3, ACCENT);
			label(g, Lang.tr("Keybinds"), 21, 5, textColor(), shadow());
			g.fill(6, row + 3, W - 6, row + 4, 0x40FFFFFF);
			binding(g, "Novex menu", game.menuBinding(), row + 7);
			if (NovexCore.config.zoom) binding(g, "Zoom", game.zoomBinding(), 2 * row + 7);
		}

		private void binding(Gfx g, String action, String key, int y) {
			String value = ClientGui.fit(g, key, 66);
			int left = W - 6 - g.textWidth(value);
			label(g, ClientGui.fit(g, Lang.tr(action), left - 16), 7, y, DIM, shadow());
			label(g, value, left, y, textColor(), shadow());
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			return new float[] {g.width() - W * scale - 8, 34};
		}
	}

	private static void track(Gfx g, int x, int y, int w, float fraction, int color) {
		g.fill(x, y, x + w, y + 1, 0x40FFFFFF);
		int filled = Math.round(w * Math.max(0f, Math.min(1f, fraction)));
		if (filled > 0) g.fill(x, y, x + filled, y + 1, color);
	}

	/**
	 * Now playing: an equaliser that dances while music plays (and settles when it's paused), the
	 * title, the artist and which app it's in, and how far through it is. Hidden while nothing's loaded.
	 */
	private static final class Music extends Element {
		private static final int W = 150, H = 32;
		private static final int BAR = 0xFF8B66F0;
		private final float[] bars = new float[3];
		private long last;

		Music() {
			super("music", Module.MUSIC);
		}

		int width(Gfx g, Game game, boolean preview) {
			return W;
		}

		int height(Gfx g, Game game, boolean preview) {
			return preview || NowPlaying.present() ? H : 0;
		}

		void draw(Gfx g, Game game, boolean preview) {
			boolean real = NowPlaying.present();
			String title = real ? NowPlaying.title : Lang.tr("Nothing playing");
			String by = !real ? (NowPlaying.problem() == null ? Lang.tr("Play something in any app") : Lang.tr(NowPlaying.problem()))
					: NowPlaying.artist.isEmpty() ? NowPlaying.app : NowPlaying.artist + " \u00b7 " + NowPlaying.app;
			card(g, 0, 0, W, H);

			// The equaliser: each bar eases toward its own wave while playing, and down when paused.
			long now = System.nanoTime();
			float dt = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1e9f);
			last = now;
			double t = now / 1e9;
			for (int i = 0; i < bars.length; i++) {
				float target = NowPlaying.playing ? 0.35f + 0.65f * (float) Math.abs(Math.sin(t * (3.1 + i * 1.7) + i * 1.3)) : 0.2f;
				bars[i] += (target - bars[i]) * Math.min(1f, dt * 9f);
				int bh = Math.max(2, Math.round(14 * bars[i]));
				Shapes.round(g, 7 + i * 5, 16 + 7 - bh, 10 + i * 5, 16 + 7, 1.5f, BAR);
			}

			label(g, ClientGui.fit(g, title, W - 32), 26, 5, textColor(), NovexCore.config.hudShadow);
			double d = NowPlaying.duration(), position = NowPlaying.position();
			String time = d > 0 ? formatTime((int) position) + " / " + formatTime((int) d) : "";
			int timeX = W - 6 - g.textWidth(time);
			label(g, ClientGui.fit(g, by, timeX - 31), 26, 15, DIM, shadow());
			if (d > 0) label(g, time, timeX, 15, DIM, shadow());
			float f = d > 0 ? (float) (position / d) : 0f;
			track(g, 26, H - 5, W - 32, f, BAR);
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			Layout status = NovexCore.config.hud.get("status");
			boolean centeredStatus = status == null && STATUS.enabled();
			return new float[] {(g.width() - W * scale) / 2, centeredStatus ? g.lineHeight() + 23 : 8};
		}
	}

	private static final class Keystrokes extends Element {
		private static final int S = 18, GAP = 2;

		Keystrokes() {
			super("keystrokes", Module.KEYSTROKES);
		}

		int width(Gfx g, Game game, boolean preview) {
			return 3 * S + 2 * GAP;
		}

		int height(Gfx g, Game game, boolean preview) {
			Config c = NovexCore.config;
			return 2 * S + GAP + (c.keystrokesMouse ? S + GAP : 0) + (c.keystrokesJump ? 12 + GAP : 0);
		}

		void draw(Gfx g, Game game, boolean preview) {
			boolean live = game.active();
			key(g, live && game.down(Game.Key.UP), "W", S + GAP, 0, S, S);
			key(g, live && game.down(Game.Key.LEFT), "A", 0, S + GAP, S, S);
			key(g, live && game.down(Game.Key.DOWN), "S", S + GAP, S + GAP, S, S);
			key(g, live && game.down(Game.Key.RIGHT), "D", 2 * (S + GAP), S + GAP, S, S);
			Config c = NovexCore.config;
			int row = 2 * (S + GAP);
			if (c.keystrokesMouse) {
				int half = (3 * S + GAP) / 2;
				key(g, live && game.down(Game.Key.ATTACK), String.valueOf(Clicks.left()), 0, row, half, S);
				key(g, live && game.down(Game.Key.USE), String.valueOf(Clicks.right()), half + GAP, row, half, S);
				row += S + GAP;
			}
			if (c.keystrokesJump) key(g, live && game.down(Game.Key.JUMP), Lang.tr("Jump"), 0, row, 3 * S + 2 * GAP, 12);
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			return new float[] {g.width() - width(g, game, preview) * scale - 8, g.height() - 12 - height(g, game, preview) * scale};
		}

		private final java.util.Map<Integer, KeyMotion> keys = new java.util.HashMap<>();
		private static final class KeyMotion {
			boolean down;
			float from;
			long started;
			float at(long now) {
				return from + ((down ? 1f : 0f) - from) * Motion.ease((now - started) / 1.7e8f);
			}
		}

		private void key(Gfx g, boolean down, String label, int x, int y, int w, int h) {
			long now = System.nanoTime();
			KeyMotion motion = keys.computeIfAbsent(y * 100 + x, ignored -> new KeyMotion());
			float step = motion.at(now);
			if (motion.down != down) {
				motion.down = down;
				motion.from = step;
				motion.started = now;
			}
			int base = NovexCore.config.hudPlates ? plateColor() : 0;
			int plate = SettingsPanel.mix(base, KEY_DOWN, step);
			if ((plate >>> 24) != 0) Shapes.plate(g, x, y, x + w, y + h, plate);
			int color = SettingsPanel.mix(textColor(), 0xFF15181B, step);
			label(g, label, x + (w - g.textWidth(label)) / 2, y + (h - g.lineHeight()) / 2 + 1, color, step < 0.5f && shadow());
		}
	}

	/** Durability next to each piece, right-aligned so it hugs the right edge by default. */
	private static final class Armor extends Element {
		private static final int W = 64, ROW = 18;

		Armor() {
			super("armor", Module.ARMOR);
		}

		private List<Game.Piece> pieces(Game game, boolean preview) {
			List<Game.Piece> p = game.active() ? game.armor() : new ArrayList<Game.Piece>();
			if (p.isEmpty() && preview) {
				// Placeholder rows so the element can be placed with empty slots.
				for (String s : new String[] {"363", "528", "495", "429"}) p.add(new Game.Piece(null, s, false));
			}
			return p;
		}

		int width(Gfx g, Game game, boolean preview) {
			return W;
		}

		int height(Gfx g, Game game, boolean preview) {
			return pieces(game, preview).size() * ROW;
		}

		void draw(Gfx g, Game game, boolean preview) {
			int y = 0;
			for (Game.Piece p : pieces(game, preview)) {
				if (p.stack != null) g.item(p.stack, W - 16, y);
				else Shapes.plate(g, W - 15, y + 1, W - 1, y + 15, plateColor());
				label(g, p.text, W - 20 - g.textWidth(p.text), y + 4, p.low ? LOW : textColor(), true);
				y += ROW;
			}
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			return new float[] {g.width() - W * scale - 8, g.height() / 2f};
		}
	}

	private static final class Effects extends Element {
		private final java.util.Map<String, Integer> totals = new java.util.HashMap<>();

		Effects() { super("effects", Module.EFFECTS); }

		private final java.util.Map<String, EffectMotion> rows = new java.util.LinkedHashMap<>();
		private static final class EffectMotion {
			Game.Effect effect;
			final long entered;
			long left;
			EffectMotion(Game.Effect effect, long entered) {
				this.effect = effect;
				this.entered = entered;
			}
			float amount(long now) {
				return Motion.ease((now - entered) / 2.4e8f)
						* (left == 0 ? 1f : 1 - Motion.ease((now - left) / 2.4e8f));
			}
		}
		private java.lang.ref.WeakReference<Object> world = new java.lang.ref.WeakReference<>(null);

		void update(Game game) {
			Object current = game.mapWorld();
			if (world.get() != current) {
				world = new java.lang.ref.WeakReference<>(current);
				totals.clear();
				rows.clear();
			}
			List<Game.Effect> live = enabled() ? game.effects() : java.util.Collections.emptyList();
			long now = System.nanoTime();
			java.util.Set<String> active = new java.util.HashSet<>();
			for (Game.Effect effect : live) {
				active.add(effect.id);
				EffectMotion motion = rows.computeIfAbsent(effect.id, ignored -> new EffectMotion(effect, now));
				motion.effect = effect;
				motion.left = 0;
				totals.merge(effect.id, effect.ticks, Math::max);
			}
			for (EffectMotion motion : rows.values()) {
				if (!active.contains(motion.effect.id) && motion.left == 0) motion.left = now;
			}
			rows.values().removeIf(motion -> motion.left != 0 && now - motion.left >= 240_000_000L);
			totals.keySet().retainAll(rows.keySet());
		}

		private List<Game.Effect> list(Game game, boolean preview) {
			if (!preview) {
				List<Game.Effect> result = new ArrayList<>(rows.size());
				for (EffectMotion motion : rows.values()) result.add(motion.effect);
				return result;
			}
			List<Game.Effect> effects = game.active() ? game.effects() : java.util.Collections.emptyList();
			return effects.isEmpty() ? java.util.Collections.singletonList(new Game.Effect("effect.minecraft.speed", Lang.tr("Speed"), 1, 660, false)) : effects;
		}

		private String name(Game.Effect effect) {
			return effect.amplifier > 0 ? effect.name + " " + (effect.amplifier + 1) : effect.name;
		}

		private int icon(Game.Effect effect) {
			String id = effect.id.substring(effect.id.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
			switch (id) {
				case "speed": case "movespeed": case "slowness": case "moveslowdown": return Icons.FOOTPRINTS;
				case "haste": case "digspeed": case "mining_fatigue": case "digslowdown": return Icons.GAUGE;
				case "strength": case "damageboost": case "weakness": return Icons.SWORDS;
				case "instant_health": case "heal": case "regeneration": case "health_boost": return Icons.HEART_CRACK;
				case "fire_resistance": case "fireresistance": return Icons.SUN;
				case "resistance": case "damageresistance": case "absorption": return Icons.SHIELD;
				case "water_breathing": case "waterbreathing": case "slow_falling": return Icons.WIND;
				case "night_vision": case "nightvision": case "blindness": case "darkness": case "invisibility": return Icons.SCAN_EYE;
				case "jump_boost": case "jump": case "levitation": return Icons.ARROW_UP_TO_LINE;
				case "hunger": case "saturation": return Icons.UTENSILS;
				case "poison": case "wither": case "instant_damage": case "harm": return Icons.HEART_CRACK;
				case "glowing": return Icons.LAYOUT_DASHBOARD;
				default: return Icons.FLASK;
			}
		}

		private String time(Game.Effect effect) { return effect.infinite ? "∞" : formatTicks(effect.ticks); }

		int width(Gfx g, Game game, boolean preview) {
			int w = 0;
			for (Game.Effect effect : list(game, preview)) {
				w = Math.max(w, 33 + g.textWidth(name(effect)) + g.textWidth(time(effect)));
			}
			return w;
		}

		int height(Gfx g, Game game, boolean preview) {
			int row = g.lineHeight() + 14;
			if (preview) return list(game, true).size() * row;
			float height = 0;
			long now = System.nanoTime();
			for (EffectMotion motion : rows.values()) height += row * motion.amount(now);
			return (int) Math.ceil(height);
		}

		void draw(Gfx g, Game game, boolean preview) {
			int row = g.lineHeight() + 14;
			float y = 0;
			long now = System.nanoTime();
			for (Game.Effect effect : list(game, preview)) {
				float presence = preview ? 1 : rows.get(effect.id).amount(now);
				if (presence < 0.01f) continue;
				g.push(-8 * (1 - presence), y, 0.88f + 0.12f * presence);
				String name = name(effect), time = time(effect);
				int timeX = 25 + g.textWidth(name);
				int w = timeX + g.textWidth(time) + 8;
				card(g, 0, 0, w, row - 3);
				glyph(g, icon(effect), 5, 3, MenuTheme.current().accent);
				label(g, name, 19, 4, textColor(), shadow());
				label(g, time, timeX, 4, DIM, shadow());
				int duration = preview ? Math.max(1200, effect.ticks) : totals.getOrDefault(effect.id, effect.ticks);
				float remaining = effect.infinite ? 1f : (float) effect.ticks / Math.max(1, duration);
				track(g, 19, row - 7, w - 27, remaining, ACCENT);
				g.pop();
				y += row * presence;
			}
		}

		float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
			return new float[] {8, (g.height() - height(g, game, preview) * scale) / 2};
		}
	}

	private static String formatTicks(int ticks) {
		return formatTime(ticks / 20);
	}

	private static String formatTime(int seconds) {
		int remainder = seconds % 60;
		return seconds / 60 + ":" + (remainder < 10 ? "0" : "") + remainder;
	}

	/** Armor durability text and whether it's nearly broken. */
	public static Game.Piece piece(Object stack, boolean damageable, int max, int damage, int count) {
		String text = damageable ? String.valueOf(max - damage) : (count > 1 ? String.valueOf(count) : "");
		return new Game.Piece(stack, text, damageable && damage * 4 > max * 3);
	}
}
