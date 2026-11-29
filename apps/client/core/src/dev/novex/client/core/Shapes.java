package dev.novex.client.core;

/**
 * Smooth rounded shapes from plain rectangle fills, so every version draws them the same way. Corners
 * are drawn row by row at half a GUI pixel, with a partly transparent pixel where the curve
 * crosses each row (anti-aliasing). Only corners are drawn row by row, so a shape costs a few dozen fills:
 * this runs every frame, on versions where each fill is an object for the renderer.
 */
final class Shapes {
	/** Sub-pixel steps per GUI pixel: one per real screen pixel, so curves look smooth at any GUI scale. */
	private static int Q = 2;

	/** Sets how many screen pixels one unit covers where shapes are about to be drawn. */
	static void density(float screenPixels) {
		Q = Math.max(2, Math.min(8, Math.round(screenPixels)));
	}

	/** Rounded rectangle with one radius for every corner. */
	static void round(Gfx g, float x1, float y1, float x2, float y2, float r, int color) {
		round(g, x1, y1, x2, y2, r, r, r, r, color);
	}

	/** Rounded rectangle with radii top-left, top-right, bottom-right, bottom-left. */
	static void round(Gfx g, float x1, float y1, float x2, float y2, float tl, float tr, float br, float bl, int color) {
		float max = Math.min(x2 - x1, y2 - y1) / 2f;
		tl = Math.min(tl, max);
		tr = Math.min(tr, max);
		br = Math.min(br, max);
		bl = Math.min(bl, max);
		if ((color >>> 24) == 0) return;
		g.push(snap(x1), snap(y1), 1f / Q);
		int w = Math.round((x2 - snap(x1)) * Q), h = Math.round((y2 - snap(y1)) * Q);
		if (masked(g, w, h, Math.round(tl * Q), Math.round(tr * Q), Math.round(br * Q), Math.round(bl * Q), color)) {
			g.pop();
			return;
		}
		int top = Math.round(Math.max(tl, tr) * Q), bottom = Math.round(Math.max(bl, br) * Q);
		// Straight middle.
		if (h - top - bottom > 0) g.fill(0, top, w, h - bottom, color);
		for (int y = 0; y < top; y++) row(g, y, w, inset(tl * Q, tl * Q - y - 0.5f), inset(tr * Q, tr * Q - y - 0.5f), color);
		for (int y = h - bottom; y < h; y++) {
			float d = y + 0.5f - (h - bottom);
			row(g, y, w, inset(bl * Q, d - (bottom - bl * Q)), inset(br * Q, d - (bottom - br * Q)), color);
		}
		g.pop();
	}

	/** A small squircle plate for HUD elements. */
	static void plate(Gfx g, int x1, int y1, int x2, int y2, int color) {
		round(g, x1, y1, x2, y2, 4, color);
	}

	/** Rounded outline, `t` GUI pixels thick. */
	static void outline(Gfx g, float x1, float y1, float x2, float y2, float r, float t, int color) {
		g.push(snap(x1), snap(y1), 1f / Q);
		int w = Math.round((x2 - snap(x1)) * Q), h = Math.round((y2 - snap(y1)) * Q);
		float ro = Math.min(r, Math.min(x2 - x1, y2 - y1) / 2f) * Q;
		float ri = Math.max(0, ro - t * Q);
		int th = Math.round(t * Q);
		if ((color >>> 24) == 0) {
			g.pop();
			return;
		}
		int rp = Math.min(Math.round(ro), Math.min(w, h) / 2);
		boolean pill = rp * 2 >= Math.min(w, h) - 1;
		if (rp >= th && rp > 0 && th > 0 && ringCorners(g, w, h, rp, th, pill, color)) {
			g.pop();
			return;
		}
		// Rows that touch a corner or the top and bottom edges; the straight sides between them are one fill.
		int end = Math.max((int) Math.ceil(ro), th);
		if (h - 2 * end > 0) {
			g.fill(0, end, th, h - end, color);
			g.fill(w - th, end, w, h - end, color);
		}
		for (int y = 0; y < h; y++) {
			if (y == end && h - end > y) y = Math.max(y, h - end);
			// Distance into the corner zone from the top or bottom edge.
			float dy = y < ro ? ro - y - 0.5f : y >= h - ro ? y + 0.5f - (h - ro) : -1;
			float outer = dy >= 0 ? inset(ro, dy, pill) : 0;
			if (y < th || y >= h - th) {
				row(g, y, w, outer, outer, color);
				continue;
			}
			// Inner edge: the inner curve is offset by the thickness.
			// The inner curve shares the outer one's center, with the radius reduced by the thickness.
			float inner = dy >= 0 && ri > 0 ? th + inset(ri, dy, pill) : th;
			int a = (int) Math.ceil(outer), b = Math.max(a, (int) Math.floor(inner));
			if (b > a) {
				g.fill(a, y, b, y + 1, color);
				g.fill(w - b, y, w - a, y + 1, color);
			}
			edge(g, outer, y, color, false, w);
		}
		g.pop();
	}

	/** A soft shadow: rounded rings that fade outwards. */
	static void shadow(Gfx g, float x1, float y1, float x2, float y2, float r, float size, int color) {
		int steps = Math.max(1, Math.min(3, Math.round(size)));
		float step = size / steps;
		for (int i = steps; i >= 1; i--) {
			float a = (1f - (float) i / (steps + 1)) / steps * 1.6f;
			float d = i * step;
			round(g, x1 - d, y1 - d + size / 3, x2 + d, y2 + d + size / 3, r + d, alpha(color, a));
		}
	}

	/**
	 * A soft glow: many thin rounded rings, each a little larger and fainter, so the light fades out
	 * smoothly with no visible bands. `size` is how far it spreads.
	 */
	static void glow(Gfx g, float x1, float y1, float x2, float y2, float r, float size, int color) {
		int steps = Math.max(4, Math.min(14, Math.round(size * 1.5f)));
		float a = ((color >>> 24) & 0xFF) / 255f;
		for (int i = steps; i >= 1; i--) {
			float t = (float) i / steps, d = t * size;
			// Each ring adds a little; together they fall off like (1 - t)^2.
			float ring = a * 2.2f * (1 - t) * (1 - t) / steps;
			round(g, x1 - d, y1 - d, x2 + d, y2 + d, r + d, alpha(color | 0xFF000000, ring));
		}
	}

	/** A position moved onto the nearest screen pixel, so shapes' pieces meet with no seams. */
	private static float snap(float v) {
		return Math.round(v * Q) / (float) Q;
	}

	// ---- Masks: corners as textures --------------------------------------------------------

	/**
	 * A rounded rectangle from four corner masks and up to seven plain fills, in screen pixels (w×h,
	 * corner radii in pixels). Returns false where the version can't draw masks.
	 */
	private static boolean masked(Gfx g, int w, int h, int tl, int tr, int br, int bl, int color) {
		if (w <= 0 || h <= 0) return true;
		// Whole pixels, at most half the shorter side, so corners never overlap.
		int cap = Math.min(w, h) / 2;
		tl = Math.min(tl, cap);
		tr = Math.min(tr, cap);
		br = Math.min(br, cap);
		bl = Math.min(bl, cap);
		if (tl == 0 && tr == 0 && br == 0 && bl == 0) {
			g.fill(0, 0, w, h, color);
			return true;
		}
		// A pill (fully round ends): two exact end caps and the straight part between them, so an
		// odd height never leaves a lone middle row poking out past the curve.
		if (tl == tr && tr == br && br == bl && tl * 2 >= h - 1 && w >= h) {
			final int size = h;
			Gfx.MaskSource end = new Gfx.MaskSource() {
				public int[] pixels() {
					return pillCap(size);
				}
			};
			int half = (h + 1) / 2;
			if (w < half * 2) {
				// A circle: one round texture, since two ends would overlap down the middle.
				Gfx.MaskSource disc = new Gfx.MaskSource() {
					public int[] pixels() {
						return circle(size);
					}
				};
				return g.mask(0x30000 + h, h, disc, 0, 0, w, h, false, false, color);
			}
			if (!g.mask(0x20000 + h, h, end, 0, 0, h, h, false, false, color)) return false;
			g.mask(0x20000 + h, h, end, w - h, 0, w, h, true, false, color);
			fill(g, half, 0, w - half, h, color);
			return true;
		}
		// The first corner drawn tells whether this version can draw masks at all.
		boolean ok = true;
		boolean first = true;
		int[][] corners = {{tl, 0, 0, 0, 0}, {tr, w - tr, 0, 1, 0}, {br, w - br, h - br, 1, 1}, {bl, 0, h - bl, 0, 1}};
		for (int[] c : corners) {
			if (c[0] <= 0) continue;
			boolean drawn = corner(g, c[0], c[1], c[2], c[3] == 1, c[4] == 1, color);
			if (first && !drawn) return false;
			first = false;
		}
		int top = Math.max(tl, tr), bottom = Math.max(bl, br);
		fill(g, tl, 0, w - tr, top, color);
		if (top > tl) fill(g, 0, tl, tl, top, color);
		if (top > tr) fill(g, w - tr, tr, w, top, color);
		fill(g, 0, top, w, h - bottom, color);
		fill(g, bl, h - bottom, w - br, h, color);
		if (bottom > bl) fill(g, 0, h - bottom, bl, h - bl, color);
		if (bottom > br) fill(g, w - br, h - bottom, w, h - br, color);
		return true;
	}

	private static void fill(Gfx g, int x1, int y1, int x2, int y2, int color) {
		if (x2 > x1 && y2 > y1) g.fill(x1, y1, x2, y2, color);
	}

	/** A filled squircle corner of radius r pixels, its square's top-left at (x, y). */
	private static boolean corner(Gfx g, final int r, int x, int y, boolean flipX, boolean flipY, int color) {
		return g.mask(r, r, new Gfx.MaskSource() {
			public int[] pixels() {
				return quarter(r, 0);
			}
		}, x, y, x + r, y + r, flipX, flipY, color);
	}

	/** An outline's rounded corners from ring masks, and its straight sides as fills. */
	private static boolean ringCorners(Gfx g, int w, int h, final int r, final int t, final boolean pill, int color) {
		int key = (pill ? 0x400000 : 0x10000) + r * 256 + t;
		Gfx.MaskSource ring = new Gfx.MaskSource() {
			public int[] pixels() {
				return quarter(r, t, pill);
			}
		};
		if (!g.mask(key, r, ring, 0, 0, r, r, false, false, color)) return false;
		g.mask(key, r, ring, w - r, 0, w, r, true, false, color);
		g.mask(key, r, ring, w - r, h - r, w, h, true, true, color);
		g.mask(key, r, ring, 0, h - r, r, h, false, true, color);
		fill(g, r, 0, w - r, t, color);
		fill(g, r, h - t, w - r, h, color);
		fill(g, 0, r, t, h - r, color);
		fill(g, w - t, r, w, h - r, color);
		return true;
	}

	/** A filled circle filling a square texture `d` pixels across, with smooth edges. */
	static int[] circle(int d) {
		int[] px = new int[d * d];
		int n = 4;
		float r = d / 2f;
		for (int y = 0; y < d; y++) {
			for (int x = 0; x < d; x++) {
				int hit = 0;
				for (int sy = 0; sy < n; sy++)
					for (int sx = 0; sx < n; sx++) {
						float dx = x + (sx + 0.5f) / n - r, dy = y + (sy + 0.5f) / n - r;
						if (dx * dx + dy * dy <= r * r) hit++;
					}
				px[y * d + x] = (Math.round(255f * hit / (n * n)) << 24) | 0xFFFFFF;
			}
		}
		return px;
	}

	/**
	 * The left end of a pill `h` pixels tall, in a square texture: the half disc of radius h/2 in its
	 * left (h + 1) / 2 columns, the rest clear. The straight part starts right after those columns.
	 */
	static int[] pillCap(int h) {
		int[] px = new int[h * h];
		int n = 4, cols = (h + 1) / 2;
		float r = h / 2f;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < cols; x++) {
				int hit = 0;
				for (int sy = 0; sy < n; sy++) {
					for (int sx = 0; sx < n; sx++) {
						float dx = x + (sx + 0.5f) / n - r, dy = y + (sy + 0.5f) / n - r;
						// Left of the centre it's the circle; the centre column and past it are solid.
						if (dx >= 0 || dx * dx + dy * dy <= r * r) hit++;
					}
				}
				int a = Math.round(255f * hit / (n * n));
				px[y * h + x] = (a << 24) | 0xFFFFFF;
			}
		}
		return px;
	}

	/**
	 * The top-left quarter of a superellipse of radius r, as white pixels with alpha: filled (thickness 0)
	 * or a ring `t` pixels thick. Each pixel's alpha is how much of it the shape covers, from a grid
	 * of samples, so the edge is smooth.
	 */
	static int[] quarter(int r, int t) {
		return quarter(r, t, false);
	}

	private static int[] quarter(int r, int t, boolean pill) {
		int[] px = new int[r * r];
		int n = 4;
		float outerEdge = cornerPower(r, pill), innerEdge = cornerPower(Math.max(0, r - t), pill);
		for (int y = 0; y < r; y++) {
			for (int x = 0; x < r; x++) {
				int hit = 0;
				for (int sy = 0; sy < n; sy++) {
					for (int sx = 0; sx < n; sx++) {
						float dx = r - (x + (sx + 0.5f) / n), dy = r - (y + (sy + 0.5f) / n);
						float d = cornerPower(dx, pill) + cornerPower(dy, pill);
						if (d <= outerEdge && (t == 0 || d >= innerEdge)) hit++;
					}
				}
				int a = Math.round(255f * hit / (n * n));
				px[y * r + x] = (a << 24) | 0xFFFFFF;
			}
		}
		return px;
	}

	/** How far in from the side the curve sits, for a corner of radius r at height dy above its center. */
	private static float inset(float r, float dy) {
		return inset(r, dy, false);
	}

	private static float inset(float r, float dy, boolean pill) {
		if (r <= 0 || dy <= 0) return 0;
		if (dy >= r) return r;
		double span = Math.sqrt(cornerPower(r, pill) - cornerPower(dy, pill));
		return r - (float) (pill ? span : Math.sqrt(span));
	}

	private static float cornerPower(float value, boolean pill) {
		float square = value * value;
		return pill ? square : square * square;
	}

	private static void row(Gfx g, int y, int w, float left, float right, int color) {
		int a = (int) Math.ceil(left), b = w - (int) Math.ceil(right);
		if (b > a) g.fill(a, y, b, y + 1, color);
		edge(g, left, y, color, false, w);
		edge(g, right, y, color, true, w);
	}

	/** The partly covered pixel where the curve crosses a row. */
	private static void edge(Gfx g, float inset, int y, int color, boolean right, int w) {
		int px = (int) Math.ceil(inset) - 1;
		float cover = (float) Math.ceil(inset) - inset;
		if (px < 0 || cover <= 0.02f) return;
		int c = alpha(color, cover);
		if (right) g.fill(w - px - 1, y, w - px, y + 1, c);
		else g.fill(px, y, px + 1, y + 1, c);
	}

	static int alpha(int color, float t) {
		int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0, Math.min(1, t)));
		return (a << 24) | (color & 0xFFFFFF);
	}
}
