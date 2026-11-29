package dev.novex.client.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Novex's own title screen, shown instead of Minecraft's when Custom home page is on: laid out like
 * Minecraft's, with the Novex logo over Singleplayer, Multiplayer, Novex Client, Options and Quit, over
 * the version's own menu background (the panorama where it has one). Drawn the same on every version
 * through {@link Gfx}.
 *
 * It moves: the logo drifts down into place as it fades in and the buttons follow one after another;
 * a hovered button's icon nudges over, and a click sends a
 * ripple out from the cursor before the button acts.
 */
final class HomeMenu {
	private static final int CARD = 0xE611171C, LINE = 0x1AFFFFFF, TEXT = 0xFFD5DBFF, SOFT = 0xFFB4B9D6,
			MUTED = 0xFF757883, ON = 0xFF2B4BFF;
	private static final int BUTTON = 22;
	/** The buttons' glass tint, at rest and hovered. */
	private static final int GLASS = 0x2EFFFFFF, GLASS_HOT = 0x4DFFFFFF;
	/** Seconds: the intro, each button's delay after the one before, and the ripple before a click acts. */
	private static final float INTRO = 0.75f, STAGGER = 0.07f, RIPPLE = 0.4f, ACT_AFTER = 0.16f;

	private final ClientGui owner;
	private final List<int[]> hits = new ArrayList<int[]>();
	private final List<Runnable> actions = new ArrayList<Runnable>();
	private final float[] fades = new float[8];
	private final PlayerModel player = new PlayerModel();
	/** The Novex home switch: its thumb's slide (1 is on) and whether it's been turned off. */
	private float knob = 1f;
	private boolean switchingOff;
	private final boolean[] hovered = new boolean[6];
	private long last, opened;

	/** The last click: which button, where, when; and the action waiting for its ripple. */
	private int rippleButton = -1;
	private float rippleX, rippleY;
	private long rippleAt;
	private Runnable pending;

	HomeMenu(ClientGui owner) {
		this.owner = owner;
	}

	/** Plays the intro again, e.g. coming back from the settings. */
	void replay() {
		opened = 0;
	}

	void render(Gfx g, int mx, int my) {
		long now = System.nanoTime();
		float dt = last == 0 ? 0f : Math.min(0.1f, (now - last) / 1e9f);
		last = now;
		if (opened == 0) opened = now;
		float time = (now - opened) / 1e9f;
		hits.clear();
		actions.clear();
		if (pending != null && (now - rippleAt) / 1e9f >= ACT_AFTER) {
			Runnable run = pending;
			pending = null;
			run.run();
		}

		// Minecraft's layout: the logo centred near the top, a column of buttons under it, and
		// Options and Quit side by side at the bottom of the column.
		MenuTheme theme = MenuTheme.current();
		theme.backdrop(g, 1f);
		int cx = g.width() / 2, top = g.height() / 4;

		// The Novex logo: the launcher's mark and the letter-spaced wordmark, centred together. It
		// drifts down into place as it fades in.
		float in = ease(time / INTRO);
		float big = 2f;
		int word = SettingsPanel.spacedWidth(g, "NOVEX", 1);
		float total = 16 * big + 8 + word * big;
		float lx = cx - total / 2f, ly = top - 30 - 10 * (1 - in);
		if (in > 0.05f) SettingsPanel.logo(g, lx, ly, 16 * big);
		g.push(lx + 16 * big + 8, ly + 16 * big / 2f - 4 * big, big);
		text(g, "NOVEX", 0, 0, TEXT, in, true);
		g.pop();

		int bw = 200, bx = cx - bw / 2, y = top + 24;
		y = button(g, 0, "Singleplayer", Icons.USER, bx, y, bw, mx, my, dt, time, ClientGui.Action.SINGLEPLAYER);
		y = button(g, 1, "Multiplayer", Icons.GLOBE, bx, y, bw, mx, my, dt, time, ClientGui.Action.MULTIPLAYER);
		y = button(g, 2, "Novex Client", Icons.SLIDERS, bx, y, bw, mx, my, dt, time, null);
		y += 8;
		int half = (bw - 4) / 2;
		button(g, 3, "Options", Icons.SETTINGS, bx, y, half, mx, my, dt, time, ClientGui.Action.OPTIONS);
		button(g, 4, "Quit Game", Icons.POWER, bx + bw - half, y, half, mx, my, dt, time, ClientGui.Action.QUIT);

		// The player on the right, head to waist, standing on the bottom edge. Left out when the
		// screen is too narrow to fit it beside the buttons.
		float size = Math.max(3f, Math.min(12f, g.height() * 0.6f / 21f));
		float room = g.width() - (bx + bw) - 8;
		if (room < 22 * size) size = room / 22f;
		if (size >= 3f) {
			float px = Math.max(bx + bw + 8 + 11 * size, g.width() * 0.78f);
			px = Math.min(px, g.width() - 11 * size - 2);
			player.draw(g, px, g.height() - 13 * size, size, mx, my, dt, ease((time - 0.2f) / INTRO));
		}

		homeSwitch(g, mx, my, dt, ease((time - 0.3f) / INTRO));

		text(g, Lang.tr("Novex Client"), 2, g.height() - 10, MUTED, ease((time - 0.5f) / INTRO), false);
	}

	private int button(Gfx g, int i, String label, int icon, int x, int y0, int w, int mx, int my, float dt, float time, final ClientGui.Action action) {
		label = Lang.tr(label);
		// Each button rises into place a moment after the one before.
		float in = ease((time - 0.12f - i * STAGGER) / INTRO);
		int y = y0 + Math.round(12 * (1 - in));
		boolean hot = in > 0.9f && mx >= x && mx < x + w && my >= y && my < y + BUTTON;
		hover(i, hot);
		fades[i] += ((hot ? 1f : 0f) - fades[i]) * Math.min(1f, dt * 16f);
		float f = fades[i];
		if (in > 0.01f) {
			// Glass, like the settings menu: a frosted tint that brightens and lifts a little on hover,
			// with a soft glow under it.
			float lift = 1.5f * f;
			float top = y - lift;
			if (f > 0.02f) Shapes.shadow(g, x, top + 1, x + w, top + BUTTON + 1, 6, 4, SettingsPanel.alpha(0x40000000, f * in));
			int tint = SettingsPanel.alpha(SettingsPanel.mix(GLASS, GLASS_HOT, f), in);
			if (!g.glass(x, top, x + w, top + BUTTON, 6, 1, tint)) {
				Shapes.round(g, x, top, x + w, top + BUTTON, 6, tint);
				Shapes.outline(g, x, top, x + w, top + BUTTON, 6, 1, SettingsPanel.alpha(SettingsPanel.mix(LINE, 0x55FFFFFF, f), in));
			}
			y = Math.round(top);
			ripple(g, i, x, y, w);
			int color = SettingsPanel.mix(SOFT, 0xFFFFFFFF, f);
			int tw = g.textWidth(label), iw = Icons.SMALL + 6;
			int left = x + (w - tw - iw) / 2;
			// The icon slides over a little toward the label when hovered.
			boolean drew = in > 0.3f && g.symbol(icon, left + Math.round(2 * f), y + (BUTTON - Icons.SMALL) / 2, false,
					SettingsPanel.alpha(color, in));
			text(g, label, drew ? left + iw : x + (w - tw) / 2, y + (BUTTON - 8) / 2, color, in, false);
		}
		hits.add(new int[] {x, y, w, BUTTON, i});
		actions.add(new Runnable() {
			public void run() {
				if (action == null) owner.homeSettings();
				else owner.act(action);
			}
		});
		return y0 + BUTTON + 6;
	}

	/**
	 * Top right: "Novex home" with a switch. Turning it off goes to Minecraft's own title screen,
	 * where the Novex Client button's settings can turn it back on.
	 */
	private void homeSwitch(Gfx g, int mx, int my, float dt, float in) {
		if (in < 0.02f) return;
		String label = Lang.tr("Novex home");
		int sw = 18, sh = 10, pad = 6;
		int w = g.textWidth(label) + sw + pad * 3, h = 18;
		int x = g.width() - w - 6, y = 6;
		boolean hot = mx >= x && mx < x + w && my >= y && my < y + h;
		hover(5, hot);
		fades[5] += ((hot ? 1f : 0f) - fades[5]) * Math.min(1f, dt * 10f);
		knob += ((switchingOff ? 0f : 1f) - knob) * Math.min(1f, dt * 14f);
		float t = knob * knob * (3 - 2 * knob);
		int tint = SettingsPanel.alpha(SettingsPanel.mix(GLASS, GLASS_HOT, fades[5]), in);
		if (!g.glass(x, y, x + w, y + h, h / 2f, 1, tint)) {
			Shapes.round(g, x, y, x + w, y + h, h / 2f, tint);
			Shapes.outline(g, x, y, x + w, y + h, h / 2f, 1, SettingsPanel.alpha(SettingsPanel.mix(LINE, 0x40FFFFFF, fades[5]), in));
		}
		text(g, label, x + pad + 2, y + (h - 8) / 2, SettingsPanel.mix(SOFT, 0xFFFFFFFF, fades[5]), in, false);
		int bx = x + w - sw - pad, by = y + (h - sh) / 2;
		Shapes.round(g, bx, by, bx + sw, by + sh, sh / 2f, SettingsPanel.alpha(SettingsPanel.mix(0xFF232D32, ON, t), in));
		float kx = bx + 2 + (sw - sh) * t;
		Shapes.round(g, kx, by + 2, kx + sh - 4, by + sh - 2, (sh - 4) / 2f, SettingsPanel.alpha(0xFFFFFFFF, in));
		hits.add(new int[] {x, y, w, h, -1});
		actions.add(new Runnable() {
			public void run() {
				NovexCore.config.customHome = false;
				NovexCore.config.save();
				owner.act(ClientGui.Action.TITLE);
			}
		});
	}

	/** A circle that grows from where the button was clicked and fades, kept inside the button. */
	private void ripple(Gfx g, int i, int x, int y, int w) {
		if (rippleButton != i) return;
		float t = (System.nanoTime() - rippleAt) / 1e9f / RIPPLE;
		if (t >= 1f) {
			rippleButton = -1;
			return;
		}
		float r = 4 + w * ease(t);
		g.clip(x, y, x + w, y + BUTTON);
		Shapes.round(g, rippleX - r, rippleY - r, rippleX + r, rippleY + r, r, SettingsPanel.alpha(0x55FFFFFF, 1 - t));
		g.noClip();
	}

	private void hover(int index, boolean hot) {
		if (hot && !hovered[index] && pending == null) MenuSound.play(MenuSound.Cue.HOVER);
		hovered[index] = hot;
	}

	void mouseDown(double mx, double my) {
		if (pending != null) return;
		for (int i = 0; i < hits.size(); i++) {
			int[] r = hits.get(i);
			if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
				MenuSound.play(MenuSound.Cue.CLICK);
				// The switch slides off before the menu changes; buttons get a ripple.
				if (r[4] < 0) switchingOff = true;
				rippleButton = r[4];
				rippleX = (float) mx;
				rippleY = (float) my;
				rippleAt = System.nanoTime();
				// The button acts once the ripple has started to show.
				pending = actions.get(i);
				return;
			}
		}
	}

	/** Text faded in by `in` (0 to 1); skipped while nearly invisible, where Minecraft would draw it opaque. */
	private static void text(Gfx g, String s, int x, int y, int color, float in, boolean spaced) {
		if (in < 0.05f) return;
		int c = SettingsPanel.alpha(color, in);
		if (spaced) SettingsPanel.spaced(g, s, x, y, c, 1, false);
		else g.text(s, x, y, c, false);
	}

	private static float ease(float t) {
		return Motion.ease(t);
	}
}
