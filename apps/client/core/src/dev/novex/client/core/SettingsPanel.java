package dev.novex.client.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings window, in a frosted-glass style: an inset sidebar of pages with icons, a large page
 * title with Reset and Search beside it, and below it each module as a section of grouped rows with
 * thin dividers (a switch with its description, then its options: switches, sliders with a value
 * box, choice pills and steppers). Light and dark variants. Drawn at a fixed size and scaled to fit.
 *
 * <p>The layout follows the style of WalksyLib by Walksy (MIT): grouped rounded lists on a translucent
 * panel, blue switches, sliders with value boxes and pill-shaped choices.
 */
final class SettingsPanel {
	static final int W = 560, H = 300;
	private static final int PAD = 6, SIDE = 126, X = SIDE + PAD + 10, TOP = 38, ROW = 22, SUB = 10;
	private static final float R_PANEL = 14, R_INSET = 10, R_CARD = 7, R_CTL = 4;
	private static final int ACCENT = 0xFF0A84FF, ACCENT_HOT = 0xFF3B9BFF;

	/** The launcher logo's purple. */
	static final int LOGO = 0xFF6D3FD9;

	/** Colours for the light and dark variants. */
	private static final class Theme {
		final int panel, dim, inset, insetLine, card, divider, selected, hover, text, soft, muted, off, field, fieldLine, line;

		Theme(int panel, int dim, int inset, int insetLine, int card, int divider, int selected, int hover, int text, int soft,
				int muted, int off, int field, int fieldLine, int line) {
			this.panel = panel;
			this.dim = dim;
			this.inset = inset;
			this.insetLine = insetLine;
			this.card = card;
			this.divider = divider;
			this.selected = selected;
			this.hover = hover;
			this.text = text;
			this.soft = soft;
			this.muted = muted;
			this.off = off;
			this.field = field;
			this.fieldLine = fieldLine;
			this.line = line;
		}
	}

	private static final Theme LIGHT = new Theme(0xEBD3D3D5, 0x30000000, 0x0B000000, 0x8CFFFFFF, 0x0F000000, 0x12000000,
			0x1A000000, 0x0B000000, 0xFF19191B, 0xFF333336, 0xFF707074, 0x24000000, 0x08000000, 0x99FFFFFF, 0x8CFFFFFF);
	private static final Theme DARK = new Theme(0xEB222326, 0x50000000, 0x0FFFFFFF, 0x1CFFFFFF, 0x0DFFFFFF, 0x10FFFFFF,
			0x1FFFFFFF, 0x0EFFFFFF, 0xFFF4F4F5, 0xFFD2D2D5, 0xFF8E8E93, 0x33FFFFFF, 0x0DFFFFFF, 0x24FFFFFF, 0x24FFFFFF);

	private static Theme tinted(MenuTheme tint) {
		return new Theme(SettingsPanel.alpha(tint.bottom, 0.91f), DARK.dim, DARK.inset, DARK.insetLine,
				DARK.card, DARK.divider, SettingsPanel.alpha(tint.accent, 0.23f), DARK.hover,
				DARK.text, DARK.soft, tint.accent, DARK.off, DARK.field, DARK.fieldLine, DARK.line);
	}

	private static final Theme LAVENDER = tinted(MenuTheme.LAVENDER);
	private static final Theme FOREST = tinted(MenuTheme.FOREST);
	private static final Theme OCEAN = tinted(MenuTheme.OCEAN);

	private static Theme theme(MenuTheme tint) {
		switch (tint) {
			case LAVENDER: return LAVENDER;
			case FOREST: return FOREST;
			case OCEAN: return OCEAN;
			case DARK: return DARK;
			default: return LIGHT;
		}
	}

	/** A page in the sidebar: all modules, one category, or the client's own settings. */
	private enum Page { ALL, HUD, VISUAL, GAMEPLAY, SETUP, SETTINGS, SOUNDS }

	private final ClientGui owner;
	private long previewStarted;
	private Page page = Page.ALL;
	/** The module whose page is open, over the grid; null shows the grid. */
	private Module open;
	/** Where the scrolling body starts: lower on a module page, under its description. */
	private int top = TOP;
	private static final int COLS = 4, GAP = 7, CARD_H = 62;
	private String search = "";
	private float scroll, scrollTarget, scrollFrom, scrollGoal, contentH;
	private long scrollAt;
	private String hoverRegion = "";
	private long opened = System.nanoTime(), last = System.nanoTime(), pageAt = System.nanoTime();
	/** Which way the current page came in: 1 from the right (a module's page), -1 from the left (back), 0 up. */
	private int pageDir;
	private final Map<String, Float> fades = new HashMap<String, Float>();
	private SliderDrag sliderDrag;
	private final List<Hit> hits = new ArrayList<Hit>();
	private float px, py, ps = 1f;
	private Theme th = LIGHT;
	/** The sidebar's highlight glides to the selected item: where it is now, and where it's going. */
	private float navShown = -1, navTarget = -1, navFrom = -1;
	private long navAt;
	private float navGoal = -1;

	/** While laying out the scrolling body: its scroll offset, and the y the next row goes at. */
	private boolean inBody;
	private int rowY;
	/** Where the current card's rows start: rows below the first get a hairline above them. */
	private int cardStart;

	SettingsPanel(ClientGui owner) {
		this.owner = owner;
	}

	// ---- Drawing ------------------------------------------------------------------------------

	void render(Gfx g, Game game, int mouseX, int mouseY) {
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - last) / 1e9f);
		last = now;
		float open = Motion.ease((now - opened) / 2.8e8f) * owner.visibility();
		if (scrollTarget != scrollGoal) {
			scrollFrom = scroll;
			scrollGoal = scrollTarget;
			scrollAt = now;
		}
		scroll = scrollFrom + (scrollGoal - scrollFrom) * Motion.ease((now - scrollAt) / 2.2e8f);
		MenuTheme selected = MenuTheme.current();
		th = theme(selected);

		selected.backdrop(g, (game.active() ? 0.32f : 0.93f) * open);
		float fit = Math.min(1f, Math.min((g.width() - 12f) / W, (g.height() - 12f) / H));
		ps = fit * (0.96f + 0.04f * open);
		px = (g.width() - W * ps) / 2f;
		py = (g.height() - H * ps) / 2f + (1 - open) * 6;
		int mx = (int) Math.floor((mouseX - px) / ps), my = (int) Math.floor((mouseY - py) / ps);
		hits.clear();

		Shapes.density(g.pixels() * ps);
		g.push(px, py, ps);
		Shapes.shadow(g, 0, 0, W, H, R_PANEL, 10, alpha(0x30000000, open));
		if (!g.glass(0, 0, W, H, R_PANEL, 0, alpha(th.panel, open))) {
			Shapes.round(g, 0, 0, W, H, R_PANEL, alpha(th.panel, open));
			Shapes.outline(g, 0, 0, W, H, R_PANEL, 1, alpha(th.line, open));
		}
		sidebar(g, mx, my, dt);
		header(g, mx, my, dt);
		g.pop();

		body(g, game, mx, my, dt);
		String region = "";
		for (Hit hit : hits) {
			if (hot(mx, my, hit.x, hit.y, hit.w, hit.h)) {
				region = hit.x + ":" + hit.y / 12 + ":" + hit.w;
				break;
			}
		}
		if (!region.isEmpty() && !region.equals(hoverRegion) && scroll == scrollGoal && open > 0.9f)
			MenuSound.play(MenuSound.Cue.HOVER);
		hoverRegion = region;
	}

	private void sidebar(Gfx g, int mx, int my, float dt) {
		if (!g.glass(PAD, PAD, SIDE, H - PAD, R_INSET, 1, th.inset)) {
			Shapes.round(g, PAD, PAD, SIDE, H - PAD, R_INSET, th.inset);
			Shapes.outline(g, PAD, PAD, SIDE, H - PAD, R_INSET, 1, th.insetLine);
		}

		logo(g, PAD + 10, PAD + 9, 13);
		g.push(PAD + 28, PAD + 12, 1.1f);
		g.text(Lang.tr("Novex Client"), 0, 0, th.text, false);
		g.pop();

		// The highlight first, gliding toward the selected item found while laying out last frame.
		if (navTarget >= 0) {
			// It springs to the new item: a touch past, then back.
			if (navShown < 0) navShown = navFrom = navTarget;
			if (navTarget != navGoal) {
				navFrom = navShown;
				navGoal = navTarget;
				navAt = System.nanoTime();
			}
			float np = Math.min(1f, (System.nanoTime() - navAt) / 1e9f / 0.32f);
			navShown = navFrom + (navGoal - navFrom) * ease(np);
			Shapes.round(g, PAD + 5, navShown, SIDE - 5, navShown + 19, 5, th.selected);
		}
		int y = PAD + 32;
		y = sectionLabel(g, "Modules", y);
		y = nav(g, Page.ALL, "All modules", Icons.LAYOUT_GRID, y, mx, my, dt);
		y = nav(g, Page.HUD, Module.Category.HUD.label, Icons.MONITOR, y, mx, my, dt);
		y = nav(g, Page.VISUAL, Module.Category.VISUAL.label, Icons.SUN, y, mx, my, dt);
		y = nav(g, Page.GAMEPLAY, Module.Category.GAMEPLAY.label, Icons.SWORDS, y, mx, my, dt);
		y += 6;
		y = sectionLabel(g, "Client", y);
		y = nav(g, Page.SETUP, "Setup", Icons.SETTINGS, y, mx, my, dt);
		y = nav(g, Page.SETTINGS, "Settings", Icons.SETTINGS, y, mx, my, dt);
		y = nav(g, Page.SOUNDS, "Sounds", Icons.MUSIC, y, mx, my, dt);
		navButton(g, "Edit HUD", Icons.PANEL_RIGHT, y, mx, my, dt, new Runnable() {
			public void run() {
				owner.editHud();
			}
		});

		g.text(Lang.tr("Right Shift"), PAD + 10, H - PAD - 14, th.muted, false);
	}

	private int sectionLabel(Gfx g, String label, int y) {
		g.text(Lang.tr(label), PAD + 10, y + 3, th.muted, false);
		return y + 15;
	}

	private int nav(Gfx g, final Page p, String label, int glyph, int y, int mx, int my, float dt) {
		return navItem(g, label, glyph, page == p, y, mx, my, dt, new Runnable() {
			public void run() {
				if (page != p || open != null) {
					pageAt = System.nanoTime();
					pageDir = open != null ? -1 : 0;
				}
				page = p;
				previewStarted = 0;
				open = null;
				scrollTarget = 0;
			}
		});
	}

	private int navButton(Gfx g, String label, int glyph, int y, int mx, int my, float dt, Runnable action) {
		return navItem(g, label, glyph, false, y, mx, my, dt, action);
	}

	private int navItem(Gfx g, String label, int glyph, boolean on, int y, int mx, int my, float dt, Runnable action) {
		int x1 = PAD + 5, x2 = SIDE - 5, h = 19;
		float f = fade("nav" + label, hot(mx, my, x1, y, x2 - x1, h), dt);
		if (on) navTarget = y;
		else if (f > 0.02f) Shapes.round(g, x1, y, x2, y + h, 5, alpha(th.hover, f));
		g.symbol(glyph, x1 + 6, y + (h - Icons.SMALL) / 2, false, on ? th.text : th.soft);
		g.text(Lang.tr(label), x1 + 23, y + 6, on ? th.text : th.soft, false);
		hits.add(new Hit(x1, y, x2 - x1, h, action));
		return y + h + 2;
	}

	/** The page title, then Reset and Search at the right. */
	private void header(Gfx g, int mx, int my, float dt) {
		int tx = X;
		if (open != null) {
			// Back to the grid.
			float fb = fade("back", hot(mx, my, tx - 3, 9, 17, 19), dt);
			pill(g, tx - 2, 10, 15, 17, fb);
			backChevron(g, tx + 5, 18, th.text);
			hits.add(new Hit(tx - 3, 9, 17, 19, new Runnable() {
				public void run() {
					open = null;
					pageAt = System.nanoTime();
					pageDir = -1;
				}
			}));
			tx += 20;
		}
		float in = ease(Math.min(1f, (System.nanoTime() - pageAt) / 2.8e8f));
		g.push(tx, 12 + 3 * (1 - in), 1.45f);
		g.text(open != null ? open.title() : pageTitle(), 0, 0, alpha(th.text, 0.25f + 0.75f * in), false);
		g.pop();
		if (open != null) {
			int tw = Math.round(g.textWidth(open.title()) * 1.45f);
			g.text(open.category.title(), tx + tw + 6, 16, th.muted, false);
			g.text(ClientGui.fit(g, open.about(), W - X - 170), X, 31, th.muted, false);
		}
		top = open != null ? TOP + 10 : TOP;

		int sw = 132, sx = W - 12 - sw, sy = 10, sh = 17;
		pill(g, sx, sy, sw, sh, 0);
		lens(g, sx + 11, sy + 8, th.soft);
		boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
		if (search.isEmpty()) g.text(Lang.tr("Search"), sx + 20, sy + 5, th.muted, false);
		else g.text(ClientGui.fit(g, search, sw - 28) + (caret ? "|" : ""), sx + 20, sy + 5, th.text, false);

		// Reset: back to defaults for what this page shows. Faint until there's something to reset.
		String reset = Lang.tr("Reset");
		int rw = g.textWidth(reset) + 18, rx = sx - 6 - rw;
		final boolean can = (page != Page.SETTINGS && page != Page.SOUNDS && (page != Page.SETUP || !search.isEmpty())) || open != null;
		float f = fade("reset", can && hot(mx, my, rx, sy, rw, sh), dt);
		pill(g, rx, sy, rw, sh, f);
		g.text(reset, rx + 9, sy + 5, can ? mix(th.muted, th.text, f) : alpha(th.muted, 0.5f), false);
		if (can) hits.add(new Hit(rx, sy, rw, sh, saving(new Runnable() {
			public void run() {
				resetShown();
			}
		})));

	}

	private String pageTitle() {
		if (!search.isEmpty()) return Lang.tr("Search");
		switch (page) {
			case HUD:
				return Module.Category.HUD.title();
			case VISUAL:
				return Module.Category.VISUAL.title();
			case GAMEPLAY:
				return Module.Category.GAMEPLAY.title();
			case SETUP: return Lang.tr("Setup");
			case SOUNDS: return Lang.tr("Sounds");
			case SETTINGS:
				return Lang.tr("Settings");
			default:
				return Lang.tr("All modules");
		}
	}

	/** Turns off every module the page shows and puts their options back to the defaults. */
	private void resetShown() {
		Config c = NovexCore.config, d = new Config();
		List<Module> targets = new ArrayList<Module>();
		if (open != null) targets.add(open);
		else targets.addAll(shown());
		for (Module m : targets) {
			m.set(c, m.get(d));
			for (Hud.Element e : Hud.ELEMENTS) if (e.module == m) c.hud.remove(e.id);
			switch (m) {
				case HITBOXES:
					c.hitboxColor = d.hitboxColor;
					c.hitboxOpacity = d.hitboxOpacity;
					break;
				case ZOOM:
					c.zoomFactor = d.zoomFactor;
					break;
				case MOTION_BLUR:
					c.motionBlurStrength = d.motionBlurStrength;
					break;
				case CAMERA_STABILIZE:
					c.cameraStabilizeStrength = d.cameraStabilizeStrength;
					break;
				case SMOOTH_EATING:
					c.eatingStyle = d.eatingStyle;
					break;
				case SIDEBAR:
					c.sidebarNumbers = d.sidebarNumbers;
					break;
				case BUILD_LIMIT:
					c.buildHeight = d.buildHeight;
					break;
				default:
			}
		}
	}

	/** A rounded pill button: a soft shadow, a faint fill and a bright rim, darker when hot. */
	private void pill(Gfx g, float x, float y, float w, float h, float hotness) {
		Shapes.shadow(g, x, y + 0.5f, x + w, y + h + 0.5f, h / 2f, 2, 0x14000000);
		Shapes.round(g, x, y, x + w, y + h, h / 2f, mix(th.field, th.selected, hotness));
		Shapes.outline(g, x, y, x + w, y + h, h / 2f, 1, th.fieldLine);
	}

	/** A small left-pointing chevron. */
	private static void backChevron(Gfx g, int cx, int cy, int color) {
		g.fill(cx + 1, cy - 4, cx + 2, cy - 3, color);
		g.fill(cx, cy - 3, cx + 1, cy - 2, color);
		g.fill(cx - 1, cy - 2, cx, cy - 1, color);
		g.fill(cx - 2, cy - 1, cx - 1, cy + 1, color);
		g.fill(cx - 1, cy + 1, cx, cy + 2, color);
		g.fill(cx, cy + 2, cx + 1, cy + 3, color);
		g.fill(cx + 1, cy + 3, cx + 2, cy + 4, color);
	}

	/** A small magnifying glass. */
	private static void lens(Gfx g, int cx, int cy, int color) {
		g.fill(cx - 3, cy - 4, cx + 2, cy - 3, color);
		g.fill(cx - 3, cy + 1, cx + 2, cy + 2, color);
		g.fill(cx - 4, cy - 3, cx - 3, cy + 1, color);
		g.fill(cx + 2, cy - 3, cx + 3, cy + 1, color);
		g.fill(cx + 2, cy + 2, cx + 3, cy + 3, color);
		g.fill(cx + 3, cy + 3, cx + 4, cy + 4, color);
	}

	/**
	 * The Novex logo in a box `size` pixels square: the launcher's mark, two rounded triangles. Where
	 * the version can't draw icons, the older N tile.
	 */
	static void logo(Gfx g, float x, float y, float size) {
		g.push(x, y, size / Icons.BIG);
		// The mark is a little shorter than its box, so it's nudged down to sit centred.
		boolean drawn = g.symbol(Icons.LOGO, 0, -1, true, LOGO);
		g.pop();
		if (drawn) return;
		g.push(x, y, size / 16f);
		Shapes.round(g, 0, 0, 16, 16, 5, LOGO);
		for (int i = 0; i < 10; i++) {
			g.fill(3, 3 + i, 6, 4 + i, 0xFFFFFFFF);
			g.fill(10, 3 + i, 13, 4 + i, 0xFFFFFFFF);
			g.fill(5 + i * 6 / 10, 3 + i, 8 + i * 6 / 10, 4 + i, 0xFFFFFFFF);
		}
		g.pop();
	}

	// ---- The scrolling body -------------------------------------------------------------------

	private List<Module> shown() {
		List<Module> list = new ArrayList<Module>();
		String q = search.trim().toLowerCase();
		for (Module m : NovexCore.modules) {
			if (q.isEmpty()) {
				if (page == Page.SETTINGS || page == Page.SOUNDS) continue;
				if (page == Page.HUD && m.category != Module.Category.HUD) continue;
				if (page == Page.VISUAL && m.category != Module.Category.VISUAL) continue;
				if (page == Page.GAMEPLAY && m.category != Module.Category.GAMEPLAY) continue;
			} else if (!m.label.toLowerCase().contains(q) && !m.description.toLowerCase().contains(q)
					&& !m.title().toLowerCase().contains(q) && !m.about().toLowerCase().contains(q)) {
				continue;
			}
			list.add(m);
		}
		return list;
	}

	private void body(Gfx g, Game game, int mx, int my, float dt) {
		int bottom = H - PAD;
		float max = Math.max(0, contentH - (bottom - top));
		scrollTarget = Math.max(0, Math.min(max, scrollTarget));
		scroll = Math.max(0, Math.min(max, scroll));

		g.clip((int) Math.floor(px + (X - 4) * ps), (int) Math.floor(py + top * ps), (int) Math.ceil(px + (W - 8) * ps),
				(int) Math.ceil(py + bottom * ps));
		g.push(px, py, ps);
		// A new page drifts up a little as it fades in.
		float in = ease(Math.min(1f, (System.nanoTime() - pageAt) / 2.8e8f));
		// A module's page slides in from the side it comes from; other pages rise a little.
		g.push(Math.round(pageDir * 18 * (1 - in)), Math.round(-scroll + (pageDir == 0 ? 5 : 0) * (1 - in)), 1);
		inBody = true;
		int bmx = my >= top && my < bottom ? mx : -1000;
		int bmy = my + Math.round(scroll);
		rowY = top + 4;
		int w = W - X - 14;
		if (open != null) {
			modulePage(g, open, w, bmx, bmy, dt);
			if (open == Module.MOTION_BLUR || open == Module.CAMERA_STABILIZE || open == Module.HITBOXES) {
				cameraPreview(g, game, w, bmx, bmy, dt);
			}
		}
		else if (page == Page.SETUP && search.isEmpty()) setupPage(g, game, w, bmx, bmy, dt);
		else if (page == Page.SETTINGS && search.isEmpty()) clientSettings(g, w, bmx, bmy, dt);
		else if (page == Page.SOUNDS && search.isEmpty()) soundSettings(g, w, bmx, bmy, dt);
		else {
			List<Module> list = shown();
			if (list.isEmpty()) {
				ClientGui.centered(g, Lang.tr("No modules match \"{query}\"", "query", search), X + w / 2, rowY + 30, th.muted, false);
				rowY += 60;
			}
			grid(g, list, w, bmx, bmy, dt);
		}
		contentH = rowY - top + 6;
		inBody = false;
		g.pop();

		// Scroll bar, when the page is taller than the window.
		if (max > 0) {
			int track = bottom - top - 8, bar = Math.max(24, Math.round(track * (bottom - top) / contentH));
			int by = top + 4 + Math.round((track - bar) * (scroll / max));
			Shapes.round(g, W - 9, by, W - 6, by + bar, 1.5f, alpha(th.text, 0.25f));
		}
		g.pop();
		g.noClip();
	}

	boolean previewsHud() {
		return page == Page.SETUP && open == null && search.isEmpty();
	}

	private void setupPage(Gfx g, Game game, int w, int mx, int my, float dt) {
		cameraPreview(g, game, w, mx, my, dt);

		List<Module> effects = new ArrayList<>();
		for (Module module : NovexCore.modules) {
			if (module == Module.MOTION_BLUR || module == Module.CAMERA_STABILIZE || module == Module.HITBOXES) {
				effects.add(module);
			}
		}
		heading(g, Lang.tr("Effects"), rowY);
		rowY += 17;
		grid(g, effects, w, mx, my, dt);

		heading(g, Lang.tr("HUD"), rowY);
		rowY += 16;
		previewButton(g, "Edit HUD", X, rowY, w, mx, my, dt, owner::editHud);
		rowY += 33;

		heading(g, Lang.tr("How to use Novex Client"), rowY);
		rowY += 18;
		tutorialLine(g, "Press Right Shift to open the HUD editor.", w);
		tutorialLine(g, "Drag widgets to move them. Scroll or drag a corner to resize.", w);
		tutorialLine(g, "Open Settings for modules. Hold C to zoom when Zoom is enabled.", w);
	}

	private void tutorialLine(Gfx g, String text, int w) {
		g.text(ClientGui.fit(g, Lang.tr(text), w - 12), X + 6, rowY, th.muted, false);
		rowY += g.lineHeight() + 6;
	}

	private void cameraPreview(Gfx g, Game game, int w, int mx, int my, float dt) {
		heading(g, Lang.tr("Effects preview"), rowY);
		rowY += 17;
		int y = rowY, h = 59, cx = X + w / 2;
		Config cfg = NovexCore.config;
		float elapsed = previewStarted == 0 ? 0 : (System.nanoTime() - previewStarted) / 1e9f;
		boolean moving = previewStarted != 0 && elapsed < 4;
		if (!moving) previewStarted = 0;

		Shapes.round(g, X, y, X + w, y + h, 6, 0xFF283D50);
		g.fill(X + 4, y + 38, X + w - 4, y + h - 4, 0xFF264738);
		float sway = cfg.cameraStabilize ? 1 - cfg.cameraStabilizeStrength / 100f : 1;
		int entityY = y + 34 + (moving ? Math.round((float) Math.sin(elapsed * 11) * 7 * sway) : 0);
		int entityX = cx + (moving ? Math.round((float) Math.sin(elapsed * 4) * Math.min(35, w / 6)) : 0);
		if (moving && cfg.motionBlur && cfg.motionBlurStrength > 0) {
			for (int i = 3; i > 0; i--) {
				int previousX = cx + Math.round((float) Math.sin(Math.max(0, elapsed - i * 0.055f) * 4) * Math.min(35, w / 6));
				sampleEntity(g, previousX, entityY, alpha(0xFF8DB7B0, cfg.motionBlurStrength / (350f + i * 125)));
			}
		}
		sampleEntity(g, entityX, entityY, 0xFFB3D9CB);
		if (cfg.hitboxes) {
			Shapes.outline(g, entityX - 8, entityY - 23, entityX + 8, entityY + 15, 0, 1, NovexCore.hitboxArgb());
		}
		g.fill(cx - 4, y + 29, cx + 5, y + 30, 0xCCFFFFFF);
		g.fill(cx, y + 25, cx + 1, y + 34, 0xCCFFFFFF);

		rowY += h + 6;
		int bw = game.active() ? (w - 6) / 2 : w;
		previewButton(g, moving ? "Stop camera demo" : "Play camera demo", X, rowY, bw, mx, my, dt,
				() -> previewStarted = moving ? 0 : System.nanoTime());
		if (game.active()) {
			previewButton(g, "Preview in world", X + bw + 6, rowY, w - bw - 6, mx, my, dt, owner::requestClose);
		}
		rowY += 28;
		tutorialLine(g, game.active() ? "Try moving in the world. Right Shift reopens the HUD editor."
				: "Join a world to try the actual camera effects.", w);
		rowY += 5;
	}

	private void previewButton(Gfx g, String label, int x, int y, int w, int mx, int my, float dt, Runnable action) {
		pill(g, x, y, w, 23, fade(label, hot(mx, my, x, y, w, 23), dt));
		ClientGui.centered(g, ClientGui.fit(g, Lang.tr(label), w - 12), x + w / 2, y + 7, th.text, false);
		hit(x, y, w, 23, action);
	}

	private static void sampleEntity(Gfx g, int x, int y, int color) {
		g.fill(x - 5, y - 20, x + 5, y - 10, color);
		g.fill(x - 7, y - 9, x + 7, y + 5, color);
		g.fill(x - 6, y + 6, x - 1, y + 13, color);
		g.fill(x + 1, y + 6, x + 6, y + 13, color);
	}

	/** A hit area inside the scrolling body: moved by the scroll, and only where it shows. */
	private void hit(int x, int y, int w, int h, Runnable action) {
		hit(x, y, w, h, action, null);
	}

	private void hit(int x, int y, int w, int h, Runnable action, SliderDrag slider) {
		if (!inBody) {
			hits.add(new Hit(x, y, w, h, action, slider));
			return;
		}
		int sy = y - Math.round(scroll);
		int t = Math.max(sy, top), bottom = Math.min(sy + h, H - PAD);
		if (bottom > t) hits.add(new Hit(x, t, w, bottom - t, action, slider));
	}

	/** The grid's cards as last shown, and when the set changed, so old cards can leave as new ones arrive. */
	private List<Module> gridShown = new ArrayList<Module>(), gridLeaving = new ArrayList<Module>();
	/** Where each leaving card sat in the old grid, so it leaves from its own spot. */
	private List<Integer> gridLeavingAt = new ArrayList<Integer>();
	/** Where cards that stay sat before the change, so they glide to their new spot. */
	private Map<Module, Integer> gridFrom = new HashMap<Module, Integer>();
	private long gridChanged;
	private static final float ENTER = 0.42f, LEAVE = 0.22f;

	/**
	 * The module grid: one card per module with its icon, name and switch. A click on the card opens
	 * its page; the switch turns it on or off.
	 *
	 * <p>When the set changes (a category, a search), the old cards slide out toward their own side and
	 * fade, and the new ones come in from the sides: left-hand columns from the left, right-hand from
	 * the right, growing from a little smaller, the middle first and then outward, row by row.
	 */
	private void grid(Gfx g, List<Module> list, int w, int mx, int my, float dt) {
		final Config c = NovexCore.config;
		int cw = (w - (COLS - 1) * GAP) / COLS;
		long now = System.nanoTime();
		if (!list.equals(gridShown)) {
			gridLeaving = new ArrayList<Module>();
			gridLeavingAt = new ArrayList<Integer>();
			gridFrom = new HashMap<Module, Integer>();
			for (int i = 0; i < gridShown.size(); i++) if (list.contains(gridShown.get(i))) gridFrom.put(gridShown.get(i), i);
			for (int i = 0; i < gridShown.size(); i++) {
				Module m = gridShown.get(i);
				if (!list.contains(m)) {
					gridLeaving.add(m);
					gridLeavingAt.add(i);
				}
			}
			// Only cards leaving within the last page change are worth animating out.
			if (pageAt > gridChanged && now - pageAt > 50_000_000L) {
				gridLeaving.clear();
				gridLeavingAt.clear();
				gridFrom.clear();
			}
			gridShown = new ArrayList<Module>(list);
			gridChanged = now;
		}
		float since = (now - Math.max(gridChanged, pageAt)) / 1e9f;
		int top = rowY;

		// Cards on their way out first, under the new ones.
		float out = Math.min(1f, (now - gridChanged) / 1e9f / LEAVE);
		if (out < 1f) {
			List<Module> before = new ArrayList<Module>(gridLeaving);
			for (int k = 0; k < before.size(); k++) {
				int i = gridLeavingAt.get(k);
				int col = i % COLS, row = i / COLS;
				float side = col < COLS / 2f ? -1 : 1;
				float e = out * out;
				card(g, before.get(k), X + col * (cw + GAP) + side * 46 * e, top + row * (CARD_H + GAP), cw, 1 - e, 1 - 0.06f * e, -1, -1, dt, false);
			}
		}

		// The delay before the new cards start, so they arrive as the old ones clear.
		float delay = gridLeaving.isEmpty() ? 0f : LEAVE * 0.45f;
		float glide = ease(Math.min(1f, (now - gridChanged) / 1e9f / 0.42f));
		for (int i = 0; i < list.size(); i++) {
			int col = i % COLS, row = i / COLS;
			Integer from = gridFrom.get(list.get(i));
			if (from != null) {
				// A card that stays glides from its old spot to its new one.
				float x0 = X + (from % COLS) * (cw + GAP), y0 = top + (from / COLS) * (CARD_H + GAP);
				float x1 = X + col * (cw + GAP), y1 = top + row * (CARD_H + GAP);
				card(g, list.get(i), x0 + (x1 - x0) * glide, y0 + (y1 - y0) * glide, cw, 1f, 1f, mx, my, dt, glide > 0.85f);
				continue;
			}
			// The middle columns first, then the outer ones; each row a beat after the one above.
			float order = Math.abs(col - (COLS - 1) / 2f) * 0.045f + row * 0.05f;
			float t = Math.max(0f, Math.min(1f, (since - delay - order) / ENTER));
			float side = col < COLS / 2f ? -1 : 1;
			float slide = 1 - ease(t);
			float x = X + col * (cw + GAP) + side * 38 * slide;
			card(g, list.get(i), x, top + row * (CARD_H + GAP), cw, Math.min(1f, t * 2.2f), 0.9f + 0.1f * ease(t), mx, my, dt, t > 0.6f);
		}
		rowY += ((list.size() + COLS - 1) / COLS) * (CARD_H + GAP);
	}

	/** One module card at (x, y), faded to `a` and scaled about its centre; `live` cards can be clicked. */
	private void card(Gfx g, final Module m, float x, float y, int cw, float a, float scale, int mx, int my, float dt, boolean live) {
		if (a <= 0.01f) return;
		final Config c = NovexCore.config;
		boolean on = m.get(c);
		float f = live ? fade("card" + m, hot(mx, my, Math.round(x), Math.round(y), cw, CARD_H), dt) : 0f;
		final int hitY = Math.round(y);
		// Hovered cards lift a little and catch more light. No shadow: the glass is see-through,
		// so one under it would show through as a dark ring.
		float lift = 2 * f;
		g.push(x + cw / 2f * (1 - scale), y - lift + CARD_H / 2f * (1 - scale), scale);
		int fillC = alpha(mix(th.card, NovexCore.config.menuLight ? 0x33FFFFFF : 0x1FFFFFFF, f), a);
		if (!g.glass(0, 0, cw, CARD_H, R_CARD, 1, fillC)) {
			Shapes.round(g, 0, 0, cw, CARD_H, R_CARD, fillC);
			Shapes.outline(g, 0, 0, cw, CARD_H, R_CARD, 1, alpha(th.line, (0.6f + 0.4f * f) * a));
		}
		int ic = alpha(on ? th.text : th.muted, a);
		// The icon grows a touch on hover.
		float grow = 1f + 0.08f * f;
		g.push(10 + Icons.BIG / 2f * (1 - grow), 9 + Icons.BIG / 2f * (1 - grow), grow);
		if (!g.symbol(m.glyph, 0, 0, true, ic)) {
			g.push(0, 0, 1.4f);
			g.icon(m.icon, 0, 0);
			g.pop();
		}
		g.pop();
		if (a > 0.05f) g.text(ClientGui.fit(g, m.title(), cw - 18), 10, CARD_H - 16, alpha(on ? th.text : th.soft, a), false);
		// The switch, top right.
		int bw = 20, bh = 11, bx = cw - bw - 9, by = 10;
		float fs = live ? fade("sw" + m, hot(mx, my, Math.round(x) + bx - 3, hitY + by - 3, bw + 6, bh + 6), dt) : 0f;
		toggleSwitch(g, "card" + m, on, bx, by, bw, bh, fs, a);
		g.pop();
		if (!live) return;
		// The switch is first, so it wins over the card behind it.
		hit(Math.round(x) + bx - 4, hitY + by - 4, bw + 8, bh + 8, saving(new Runnable() {
			public void run() {
				m.set(c, !m.get(c));
			}
		}));
		hit(Math.round(x), hitY, cw, CARD_H, new Runnable() {
			public void run() {
				open = m;
				pageAt = System.nanoTime();
				pageDir = 1;
				scrollTarget = scroll = 0;
			}
		});
	}

	/** When each switch last flipped, and to which side, for its spring. */
	private final Map<String, Long> flippedAt = new HashMap<String, Long>();
	private final Map<String, Boolean> flippedTo = new HashMap<String, Boolean>();

	/**
	 * A switch whose knob springs across when it flips, stretching a little mid-way like a drop of
	 * liquid, while the track fades to blue. `hotness` is the hover; `a` fades the whole switch.
	 */
	private void toggleSwitch(Gfx g, String key, boolean on, float bx, float by, float bw, float bh, float hotness, float a) {
		Boolean was = flippedTo.get(key);
		long now = System.nanoTime();
		if (was == null) {
			flippedTo.put(key, on);
			flippedAt.put(key, 0L);
		} else if (was != on) {
			flippedTo.put(key, on);
			flippedAt.put(key, now);
		}
		float p = Math.min(1f, (now - flippedAt.get(key)) / 1e9f / 0.34f);
		float t = on ? ease(p) : 1 - ease(p);
		float color = Math.max(0f, Math.min(1f, on ? ease(p) : 1 - ease(p)));
		Shapes.round(g, bx, by, bx + bw, by + bh, bh / 2f,
				alpha(mix(mix(th.off, th.selected, hotness * 0.4f), mix(ACCENT, ACCENT_HOT, hotness), color), a));
		float knob = bh - 3, stretch = knob * 0.45f * (float) Math.sin(Math.PI * Math.min(1f, p * 1.4f));
		float kx = bx + 1.5f + (bw - bh) * Math.max(0f, Math.min(1f, t)) - (on ? stretch : 0);
		Shapes.shadow(g, kx, by + 1.5f, kx + knob + stretch, by + bh - 1.5f, knob / 2f, 1.5f, alpha(0x30000000, a));
		Shapes.round(g, kx, by + 1.5f, kx + knob + stretch, by + bh - 1.5f, knob / 2f, alpha(0xFFFFFFFF, a));
	}

	/** A module's page: its switch and options as one grouped list. */
	private void modulePage(Gfx g, final Module m, int w, int mx, int my, float dt) {
		final Config c = NovexCore.config;
		heading(g, Lang.tr("General"), rowY);
		rowY += 18;
		int cardTop = rowY;
		cardStart = rowY;
		// Rows are drawn into a list first, so the card can be drawn behind them at its full height.
		List<Runnable> rows = new ArrayList<Runnable>();
		final int x = X;
		rows.add(toggle(g, "Enabled", null, m.get(c), x, w, mx, my, dt, new Runnable() {
			public void run() {
				m.set(c, !m.get(c));
			}
		}));
		switch (m) {
			case HITBOXES:
				int[] colors = {0xFFFFFF, 0x76BA7C, 0xF0766A, 0x55D6F5, 0xF5D055, 0xC39BF5};
				String[] names = {"White", "Green", "Red", "Aqua", "Gold", "Purple"};
				int color = 0;
				for (int j = 0; j < colors.length; j++) if (c.hitboxColor == colors[j]) color = j;
				final int next = (color + 1) % colors.length;
				rows.add(choice(g, "Outline color", null, Lang.tr(names[color]), x, w, mx, my, dt,
						() -> c.hitboxColor = colors[next]));
				rows.add(slider(g, "Outline opacity", null, c.hitboxOpacity, x, w, mx, my,
						v -> c.hitboxOpacity = v));
				break;
			case ZOOM:
				rows.add(slider(g, "Zoom strength", null, Math.round(c.zoomFactor), x, w, 2, 8, "x",
						v -> c.zoomFactor = v));
				break;
			case MOTION_BLUR:
				rows.add(slider(g, "Strength", null, c.motionBlurStrength, x, w, mx, my, new java.util.function.IntConsumer() {
					public void accept(int v) {
						c.motionBlurStrength = v;
					}
				}));
				break;
			case CAMERA_STABILIZE:
				rows.add(slider(g, "Strength", null, c.cameraStabilizeStrength, x, w, mx, my, new java.util.function.IntConsumer() {
					public void accept(int v) {
						c.cameraStabilizeStrength = v;
					}
				}));
				break;
			case SMOOTH_EATING:
				rows.add(choice(g, "Style", null, c.eatingStyle == 1 ? "Ripping" : "Smooth", x, w, mx, my, dt, new Runnable() {
					public void run() {
						c.eatingStyle = c.eatingStyle == 1 ? 0 : 1;
					}
				}));
				break;
			case MUSIC:
				if (c.music) rows.add(nowPlaying(g, x, w, mx, my, dt));
				break;
			case SIDEBAR:
				rows.add(toggle(g, "Score numbers", null, c.sidebarNumbers, x, w, mx, my, dt, new Runnable() {
					public void run() {
						c.sidebarNumbers = !c.sidebarNumbers;
					}
				}));
				break;
			case BUILD_LIMIT:
				rows.add(stepper(g, "Build height", null, String.valueOf(c.buildHeight), x, w, mx, my, dt, new Runnable() {
					public void run() {
						c.buildHeight = Math.max(1, c.buildHeight - 1);
					}
				}, new Runnable() {
					public void run() {
						c.buildHeight = Math.min(255, c.buildHeight + 1);
					}
				}));
				break;
			default:
		}
		for (final Hud.Element e : Hud.ELEMENTS) {
			if (e.module != m || e.id.equals("status")) continue;
			Layout l = c.hud.get(e.id);
			final float scale = l == null ? 1f : l.scale;
			rows.add(stepper(g, "Size", null, Math.round(scale * 100) + "%", x, w, mx, my, dt, new Runnable() {
				public void run() {
					resize(e, -0.1f);
				}
			}, new Runnable() {
				public void run() {
					resize(e, 0.1f);
				}
			}));
			rows.add(choice(g, "Position", null, "Reset", x, w, mx, my, dt, new Runnable() {
				public void run() {
					c.hud.remove(e.id);
				}
			}));
		}
		card(g, x, cardTop, w, rowY - cardTop, rows);
		rowY += 14;
	}

	private void heading(Gfx g, String text, int y) {
		g.push(X, y + 3, 1.2f);
		g.text(text, 0, 0, th.text, false);
		g.pop();
	}

	/** The card behind a section's rows, then the rows, with a hairline between each. */
	private void card(Gfx g, int x, int y, int w, int h, List<Runnable> rows) {
		if (!g.glass(x, y, x + w, y + h, R_CARD, 1, th.card)) {
			Shapes.round(g, x, y, x + w, y + h, R_CARD, th.card);
			Shapes.outline(g, x, y, x + w, y + h, R_CARD, 1, alpha(th.line, 0.6f));
		}
		for (int i = 0; i < rows.size(); i++) rows.get(i).run();
	}

	/**
	 * Lays out one row: label (and a description under it) on the left, the control on the right.
	 * Returns what draws it, so the card behind can be drawn first.
	 */
	private interface Control {
		void draw(int y, int h);
	}

	private Runnable row(final Gfx g, final String label, final String description, final int x, final int w, final Control control) {
		final boolean divider = rowY > cardStart;
		final int y = rowY, h = ROW + (description != null && !description.isEmpty() ? SUB : 0);
		rowY += h;
		return new Runnable() {
			public void run() {
				if (divider) g.fill(x + 10, y, x + w - 10, y + 1, th.divider);
				// Rows rise into place one after another as the page comes in.
				float since = (System.nanoTime() - pageAt) / 1e9f;
				float rise = ease(Math.max(0f, Math.min(1f, (since - (y - top) * 0.0012f) / 0.2f)));
				g.push(0, 4 * (1 - rise), 1);
				g.text(Lang.tr(label), x + 10, y + 7, th.text, false);
				if (description != null && !description.isEmpty())
					g.text(ClientGui.fit(g, description, w - 150), x + 10, y + 18, th.muted, false);
				control.draw(y, h);
				g.pop();
			}
		};
	}

	/** A switch: blue with the thumb on the right when on. */
	private Runnable toggle(final Gfx g, final String label, String description, final boolean on, final int x, final int w, final int mx,
			final int my, final float dt, final Runnable action) {
		final int bw = 22, bh = 12;
		final String key = label + rowY;
		Runnable r = row(g, label, description, x, w, new Control() {
			public void draw(int y, int h) {
				int bx = x + w - bw - 10, by = y + (h - bh) / 2;
				float f = fade("tg" + key, hot(mx, my, bx - 2, by - 2, bw + 4, bh + 4), dt);
				toggleSwitch(g, "row" + key, on, bx, by, bw, bh, f, 1f);
				hit(bx - 4, by - 4, bw + 8, bh + 8, saving(action));
			}
		});
		return r;
	}

	/** A pill showing the current choice with a chevron; a click moves to the next one. */
	private Runnable choice(final Gfx g, String label, String description, final String value, final int x, final int w, final int mx,
			final int my, final float dt, final Runnable action) {
		final String key = label + rowY;
		return row(g, label, description, x, w, new Control() {
			public void draw(int y, int h) {
				String v = Lang.tr(value);
				int pw = g.textWidth(v) + 26, ph = 15, bx = x + w - pw - 10, by = y + (h - ph) / 2;
				float f = fade("ch" + key, hot(mx, my, bx, by, pw, ph), dt);
				pill(g, bx, by, pw, ph, f);
				g.text(v, bx + 9, by + 4, th.text, false);
				chevron(g, bx + pw - 11, by + 7, th.soft);
				hit(bx, by, pw, ph, saving(action));
			}
		});
	}

	/** A choice pill whose value is shown as is (language names are already in their own language). */
	private Runnable choiceRaw(final Gfx g, String label, String description, final String value, final int x, final int w, final int mx,
			final int my, final float dt, final Runnable action) {
		final String key = label + rowY;
		return row(g, label, description, x, w, new Control() {
			public void draw(int y, int h) {
				int pw = g.textWidth(value) + 26, ph = 15, bx = x + w - pw - 10, by = y + (h - ph) / 2;
				float f = fade("ch" + key, hot(mx, my, bx, by, pw, ph), dt);
				pill(g, bx, by, pw, ph, f);
				g.text(value, bx + 9, by + 4, th.text, false);
				chevron(g, bx + pw - 11, by + 7, th.soft);
				hit(bx, by, pw, ph, saving(action));
			}
		});
	}

	/** A small downward chevron. */
	private static void chevron(Gfx g, int cx, int cy, int color) {
		g.fill(cx - 3, cy - 1, cx - 2, cy, color);
		g.fill(cx - 2, cy, cx - 1, cy + 1, color);
		g.fill(cx - 1, cy + 1, cx + 1, cy + 2, color);
		g.fill(cx + 1, cy, cx + 2, cy + 1, color);
		g.fill(cx + 2, cy - 1, cx + 3, cy, color);
	}

	/** A 0-100 track with a pill thumb and the value in a box; clicking sets the nearest 5. */
	private Runnable slider(final Gfx g, String label, String description, final int value, final int x, final int w, final int mx,
			final int my, final java.util.function.IntConsumer set) {
		return slider(g, label, description, value, x, w, 0, 100, "", set);
	}

	private Runnable slider(final Gfx g, String label, String description, final int value, final int x, final int w,
			final int min, final int max, final String suffix, final java.util.function.IntConsumer set) {
		return row(g, label, description, x, w, new Control() {
			public void draw(int y, int h) {
				int box = 26, tw = 130, bx = x + w - 10 - box - 8 - tw, cy = y + h / 2;
				Shapes.round(g, bx, cy - 1.5f, bx + tw, cy + 1.5f, 1.5f, th.off);
				float kx = bx + tw * Math.max(0f, Math.min(1f, (float) (value - min) / (max - min)));
				if (value > min) Shapes.round(g, bx, cy - 1.5f, kx, cy + 1.5f, 1.5f, ACCENT);
				Shapes.shadow(g, kx - 7, cy - 4.5f, kx + 7, cy + 4.5f, 4.5f, 1.5f, 0x30000000);
				Shapes.round(g, kx - 7, cy - 4.5f, kx + 7, cy + 4.5f, 4.5f, 0xFFFFFFFF);
				int vx = x + w - 10 - box;
				Shapes.round(g, vx, cy - 7, vx + box, cy + 7, R_CTL, th.field);
				ClientGui.centered(g, value + suffix, vx + box / 2, cy - 3, th.text, false);
				hit(bx - 7, cy - 8, tw + 15, 16, null, new SliderDrag(bx, tw, value, min, max, set));
			}
		});
	}

	/** Minus and plus either side of the value, in one pill. */
	private Runnable stepper(final Gfx g, final String label, String description, final String value, final int x, final int w,
			final int mx, final int my, final float dt, final Runnable down, final Runnable up) {
		final String key = label + rowY;
		return row(g, label, description, x, w, new Control() {
			public void draw(int y, int h) {
				int pw = 68, ph = 15, bx = x + w - pw - 10, by = y + (h - ph) / 2;
				pill(g, bx, by, pw, ph, 0);
				for (int i = 0; i < 2; i++) {
					int sx = i == 0 ? bx : bx + pw - 17;
					float f = fade("st" + key + i, hot(mx, my, sx, by, 17, ph), dt);
					if (f > 0.02f) Shapes.round(g, sx + 1, by + 1, sx + 16, by + ph - 1, (ph - 2) / 2f, alpha(th.selected, f));
					ClientGui.centered(g, i == 0 ? "-" : "+", sx + 9, by + 4, th.text, false);
					hit(sx, by, 17, ph, saving(i == 0 ? down : up));
				}
				ClientGui.centered(g, value, bx + pw / 2, by + 4, th.text, false);
			}
		});
	}

	/** A row with text on the right instead of a control. */
	private Runnable info(final Gfx g, String label, String description, final String value, final int x, final int w) {
		return row(g, label, description, x, w, new Control() {
			public void draw(int y, int h) {
				String v = Lang.tr(value);
				g.text(v, x + w - 10 - g.textWidth(v), y + (h - 8) / 2, th.muted, false);
			}
		});
	}

	/** Now playing: what's playing, which app, how far, and previous / play-pause / next. */
	private Runnable nowPlaying(final Gfx g, final int x, final int w, final int mx, final int my, final float dt) {
		NowPlaying.keep(true);
		final int y = rowY, h = 62;
		final boolean divider = rowY > cardStart;
		rowY += h;
		return new Runnable() {
			public void run() {
				if (divider) g.fill(x + 10, y, x + w - 10, y + 1, th.divider);
				boolean real = NowPlaying.present();
				String title = NowPlaying.problem() != null ? Lang.tr(NowPlaying.problem()) : real ? NowPlaying.title : Lang.tr("Nothing playing");
				String sub = !real ? Lang.tr("Start music or a video in any app.") : NowPlaying.artist.isEmpty() ? "" : NowPlaying.artist;
				g.symbol(Icons.MUSIC, x + 10, y + 9, false, real && NowPlaying.playing ? ACCENT : th.muted);
				g.text(ClientGui.fit(g, title, w - 150), x + 28, y + 8, th.text, false);
				g.text(ClientGui.fit(g, sub, w - 150), x + 28, y + 19, th.muted, false);
				if (real) {
					String where = Lang.tr("Playing in {app}", "app", NowPlaying.app);
					g.text(where, x + w - 10 - g.textWidth(where), y + 8, th.muted, false);
				}
				double d = NowPlaying.duration(), at = NowPlaying.position();
				int p1 = x + 40, p2 = x + w - 40, pyy = y + 36;
				Shapes.round(g, p1, pyy, p2, pyy + 3, 1.5f, th.off);
				if (d > 0) Shapes.round(g, p1, pyy, p1 + Math.max(3, Math.round((p2 - p1) * (float) (at / d))), pyy + 3, 1.5f, ACCENT);
				g.text(NowPlaying.time(at), x + 10, pyy - 3, th.muted, false);
				String total = d > 0 ? NowPlaying.time(d) : "--:--";
				g.text(total, x + w - 10 - g.textWidth(total), pyy - 3, th.muted, false);
				int cx = x + w / 2, by = y + 43;
				mediaButton(g, "prev", Icons.SKIP_BACK, cx - 40, by, 16, false, real, mx, my, dt, new Runnable() {
					public void run() {
						NowPlaying.previous();
					}
				});
				mediaButton(g, "play", NowPlaying.playing ? Icons.PAUSE : Icons.PLAY, cx - 9, by - 1, 18, true, real, mx, my, dt, new Runnable() {
					public void run() {
						NowPlaying.toggle();
					}
				});
				mediaButton(g, "next", Icons.SKIP_FORWARD, cx + 24, by, 16, false, real, mx, my, dt, new Runnable() {
					public void run() {
						NowPlaying.next();
					}
				});
			}
		};
	}

	private void mediaButton(Gfx g, String key, int icon, int x, int y, int size, boolean main, boolean live, int mx, int my, float dt, Runnable action) {
		float f = fade("media" + key, live && hot(mx, my, x, y, size, size), dt);
		if (main) Shapes.round(g, x, y, x + size, y + size, size / 2f, live ? mix(ACCENT, ACCENT_HOT, f) : th.off);
		else if (f > 0.02f) Shapes.round(g, x, y, x + size, y + size, size / 2f, alpha(th.selected, f));
		int c = live ? (main ? 0xFFFFFFFF : mix(th.soft, th.text, f)) : th.muted;
		g.symbol(icon, x + (size - Icons.SMALL) / 2, y + (size - Icons.SMALL) / 2, false, c);
		if (live) hit(x, y, size, size, action);
	}

	/** Size changes keep the element where it is. */
	private void resize(Hud.Element e, float by) {
		Layout l = NovexCore.config.hud.get(e.id);
		if (l == null) {
			owner.pendingResize(e, by);
			return;
		}
		l.scale = Math.max(0.5f, Math.min(3f, Math.round((l.scale + by) * 20) / 20f));
	}

	private static Runnable saving(final Runnable action) {
		return new Runnable() {
			public void run() {
				action.run();
				NovexCore.config.save();
				NovexCore.changed();
			}
		};
	}

	// ---- Settings page ------------------------------------------------------------------------

	private void soundSettings(Gfx g, int w, int mx, int my, float dt) {
		Config c = NovexCore.config;
		int y = rowY;
		cardStart = y;
		List<Runnable> rows = new ArrayList<Runnable>();
		rows.add(choiceRaw(g, "Menu sound", "Plays when hovering, clicking, dragging, or scrolling.", Lang.tr(MenuSound.selected().label),
				X, w, mx, my, dt, () -> {
					MenuSound[] sounds = MenuSound.values();
					c.menuSound = sounds[(MenuSound.selected().ordinal() + 1) % sounds.length].label;
				}));
		rows.add(slider(g, "Sound volume", null, c.menuVolume, X, w, mx, my, v -> c.menuVolume = v));
		rows.add(choice(g, "Preview sounds", null, "Play", X, w, mx, my, dt, () -> {}));
		card(g, X, y, w, rowY - y, rows);
	}

	private void clientSettings(Gfx g, int w, int mx, int my, float dt) {
		final Config c = NovexCore.config;
		final int x = X;

		heading(g, Lang.tr("Appearance"), rowY);
		rowY += 18;
		int top = rowY;
		cardStart = rowY;
		List<Runnable> rows = new ArrayList<Runnable>();
		rows.add(choiceRaw(g, "Language", "Novex's menus and HUD. Same as game follows Minecraft's language.", Lang.name(c.language), x, w, mx, my, dt, new Runnable() {
			public void run() {
				c.language = Lang.next(c.language);
			}
		}));
		rows.add(choiceRaw(g, "Theme", null, Lang.tr(MenuTheme.current().label), x, w, mx, my, dt, () -> {
			MenuTheme[] themes = MenuTheme.values();
			c.menuTheme = themes[(MenuTheme.current().ordinal() + 1) % themes.length].name();
		}));
		rows.add(toggle(g, "Custom home page", "Novex's own title screen instead of Minecraft's.", c.customHome, x, w, mx, my, dt, new Runnable() {
			public void run() {
				c.customHome = !c.customHome;
			}
		}));
		rows.add(toggle(g, "Title screen button", null, c.titleButton, x, w, mx, my, dt, new Runnable() {
			public void run() {
				c.titleButton = !c.titleButton;
			}
		}));
		card(g, x, top, w, rowY - top, rows);
		rowY += 14;

		heading(g, Lang.tr("HUD"), rowY);
		rowY += 18;
		top = rowY;
		cardStart = rowY;
		rows = new ArrayList<Runnable>();
		rows.add(toggle(g, "Plates behind text", null, c.hudPlates, x, w, mx, my, dt, new Runnable() {
			public void run() {
				c.hudPlates = !c.hudPlates;
			}
		}));
		rows.add(slider(g, "Plate opacity", null, c.hudPlateOpacity, x, w, mx, my, new java.util.function.IntConsumer() {
			public void accept(int v) {
				c.hudPlateOpacity = v;
			}
		}));
		rows.add(toggle(g, "Text shadow", null, c.hudShadow, x, w, mx, my, dt, new Runnable() {
			public void run() {
				c.hudShadow = !c.hudShadow;
			}
		}));
		rows.add(choice(g, "HUD layout", "Puts every element back in its default spot.", "Reset", x, w, mx, my, dt, new Runnable() {
			public void run() {
				c.hud.clear();
			}
		}));
		card(g, x, top, w, rowY - top, rows);
		rowY += 14;

		heading(g, Lang.tr("Controls"), rowY);
		rowY += 18;
		top = rowY;
		cardStart = rowY;
		rows = new ArrayList<Runnable>();
		rows.add(info(g, "Menu key", null, "Right Shift (change in Controls)", x, w));
		card(g, x, top, w, rowY - top, rows);
		rowY += 10;
		g.text(Lang.tr("Hitbox outlines are visual only."), x + 2, rowY, th.muted, false);
		rowY += 14;
	}

	// ---- Input --------------------------------------------------------------------------------

	/** Returns false when the click landed outside the panel. */
	boolean mouseDown(double mouseX, double mouseY) {
		float x = (float) ((mouseX - px) / ps), y = (float) ((mouseY - py) / ps);
		if (x < 0 || y < 0 || x > W || y > H) return false;
		for (Hit h : new ArrayList<Hit>(hits)) {
			if (x >= h.x && x < h.x + h.w && y >= h.y && y < h.y + h.h) {
				if (h.slider == null) h.action.run();
				else {
					sliderDrag = h.slider;
					sliderDrag.move(x);
				}
				MenuSound.play(MenuSound.Cue.CLICK);
				break;
			}
		}
		return true;
	}

	void mouseDrag(double mouseX) {
		if (sliderDrag != null && sliderDrag.move((float) ((mouseX - px) / ps))) {
			MenuSound.play(MenuSound.Cue.DRAG);
		}
	}

	void mouseUp() {
		if (sliderDrag == null) return;
		if (sliderDrag.initial != sliderDrag.value) {
			NovexCore.config.save();
			NovexCore.changed();
		}
		sliderDrag = null;
	}

	void scroll(double amount) {
		float previous = scrollTarget;
		scrollTarget = Math.max(0, Math.min(Math.max(0, contentH - (H - PAD - top)), scrollTarget - (float) amount * 36f));
		if (scrollTarget != previous) MenuSound.play(MenuSound.Cue.SCROLL);
	}

	void typed(char c) {
		if (c < 32 || search.length() > 24) return;
		search += c;
		open = null;
		scrollTarget = 0;
	}

	void backspace() {
		if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
	}

	/** Esc clears the search first. Returns true when there was something to go back from. */
	boolean back() {
		if (open != null) {
			open = null;
			pageAt = System.nanoTime();
			pageDir = -1;
			return true;
		}
		if (!search.isEmpty()) {
			search = "";
			return true;
		}
		return false;
	}

	// ---- Helpers ------------------------------------------------------------------------------

	private float fade(String key, boolean hot, float dt) {
		Float v = fades.get(key);
		float f = v == null ? 0f : v;
		f += ((hot ? 1f : 0f) - f) * Math.min(1f, dt * 8f);
		fades.put(key, f);
		return f;
	}

	private static boolean hot(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private static float ease(float t) {
		return Motion.ease(t);
	}

	static int mix(int a, int b, float t) {
		int r = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int ca = (a >>> shift) & 0xFF, cb = (b >>> shift) & 0xFF;
			r |= Math.round(ca + (cb - ca) * t) << shift;
		}
		return r;
	}

	static int alpha(int color, float t) {
		int a = Math.round(((color >>> 24) & 0xFF) * t);
		return (a << 24) | (color & 0xFFFFFF);
	}

	/** Letter-spaced text. Returns its width. */
	static int spaced(Gfx g, String s, int x, int y, int color, int spacing, boolean shadow) {
		int cx = x;
		for (int i = 0; i < s.length(); i++) {
			String ch = s.substring(i, i + 1);
			g.text(ch, cx, y, color, shadow);
			cx += g.textWidth(ch) + spacing;
		}
		return cx - x - spacing;
	}

	static int spacedWidth(Gfx g, String s, int spacing) {
		int w = 0;
		for (int i = 0; i < s.length(); i++) w += g.textWidth(s.substring(i, i + 1)) + spacing;
		return w - spacing;
	}

	static void centeredSpaced(Gfx g, String s, int cx, int y, int color, int spacing) {
		spaced(g, s, cx - spacedWidth(g, s, spacing) / 2, y, color, spacing, false);
	}

	private static final class SliderDrag {
		final int x, width, initial, min, max;
		final java.util.function.IntConsumer set;
		int value;

		SliderDrag(int x, int width, int value, int min, int max, java.util.function.IntConsumer set) {
			this.x = x;
			this.width = width;
			this.initial = this.value = value;
			this.min = min;
			this.max = max;
			this.set = set;
		}

		boolean move(float pointer) {
			int next = Math.max(min, Math.min(max, min + Math.round((max - min) * (pointer - x) / width)));
			if (next == value) return false;
			value = next;
			set.accept(value);
			return true;
		}
	}

	private static final class Hit {
		final int x, y, w, h;
		final Runnable action;
		final SliderDrag slider;

		Hit(int x, int y, int w, int h, Runnable action) {
			this(x, y, w, h, action, null);
		}

		Hit(int x, int y, int w, int h, Runnable action, SliderDrag slider) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.action = action;
			this.slider = slider;
		}
	}
}
