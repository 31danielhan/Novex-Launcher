package dev.novex.client.core;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * The player in 3D on the home page, head to waist, fading out toward the bottom. The head turns
 * to follow the cursor, the body follows a little, and the arms sway as it breathes.
 *
 * It's drawn in software: the skin's boxes are turned and rasterised into a small image with a
 * depth buffer, then that image is drawn as runs of same-coloured pixels with {@link Gfx#fill}. That
 * needs nothing from the game, so it looks the same on every version. The image is only rebuilt
 * when the pose changes.
 *
 * The skin comes from the launcher (config/novex-menu-skin.png, with the account name and arm
 * model in novex-menu-skin.txt). Without one, nothing is drawn.
 */
final class PlayerModel {
	/** One cuboid of the model: size and position in skin pixels (y down, the neck at 0), its
	 * texture origin, how much an outer layer is puffed out, and which pivot it turns around. */
	private static final class Box {
		final float x, y, z, w, h, d, grow;
		final int u, v;
		final int part;

		Box(int part, float x, float y, float z, float w, float h, float d, int u, int v, float grow) {
			this.part = part;
			this.x = x;
			this.y = y;
			this.z = z;
			this.w = w;
			this.h = h;
			this.d = d;
			this.u = u;
			this.v = v;
			this.grow = grow;
		}
	}

	private static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3;
	/** Skin pixels drawn, from the top of the head (-8) to the waist (12). */
	private static final float TOP = -8.6f, BOTTOM = 12f;

	private int[] skin;
	/** When the skin was last looked for, so a missing one is checked again now and then. */
	private long looked;
	private Box[] boxes;

	/** Smoothed pose, in degrees, and the time it's been on screen. */
	private float headYaw, headPitch, bodyYaw;
	private float clock;

	/** The rendered image and the pose it was rendered at. */
	private int[] image;
	private float[] depth;
	private int imgW, imgH;
	private float lastHeadYaw = 999, lastHeadPitch, lastBodyYaw, lastSway, lastScale;
	/** Runs of one colour per row: x start, length, colour, packed one run after another. */
	private int[][] runs;
	/** The picture as uploaded (with the fade), its version, and what it was made for. */
	private int[] baked;
	private int version;
	private float shownIn = -1;
	private long renderedAt;
	/** The whole body's turn, applied after each part's own. */
	private float[] body;

	private void load() {
		looked = System.nanoTime();
		Path dir = OfflineSkin.configDir();
		if (dir == null) return;
		try {
			byte[] png = Files.readAllBytes(dir.resolve("novex-menu-skin.png"));
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
			if (img == null || img.getWidth() != 64 || img.getHeight() != 64) return;
			skin = img.getRGB(0, 0, 64, 64, null, 0, 64);
			boolean slim = false;
			try {
				List<String> info = Files.readAllLines(dir.resolve("novex-menu-skin.txt"), StandardCharsets.UTF_8);
				slim = info.size() > 1 && info.get(1).equals("slim");
			} catch (Exception ignored) {
				// Wide arms by default.
			}
			int arm = slim ? 3 : 4;
			boxes = new Box[] {
				new Box(BODY, -4, 0, -2, 8, 12, 4, 16, 16, 0),
				new Box(RIGHT_ARM, -4 - arm, 0, -2, arm, 12, 4, 40, 16, 0),
				new Box(LEFT_ARM, 4, 0, -2, arm, 12, 4, 32, 48, 0),
				new Box(HEAD, -4, -8, -4, 8, 8, 8, 0, 0, 0),
				// Outer layers.
				new Box(BODY, -4, 0, -2, 8, 12, 4, 16, 32, 0.25f),
				new Box(RIGHT_ARM, -4 - arm, 0, -2, arm, 12, 4, 40, 32, 0.25f),
				new Box(LEFT_ARM, 4, 0, -2, arm, 12, 4, 48, 48, 0.25f),
				new Box(HEAD, -4, -8, -4, 8, 8, 8, 32, 0, 0.5f),
			};
		} catch (Exception e) {
			skin = null;
		}
	}

	/**
	 * Draws the model with its head's top-left area near (right, top), `size` GUI pixels per skin
	 * pixel, faded in by `in`, turning toward the cursor at (mx, my).
	 */
	void draw(Gfx g, float centerX, float neckY, float size, int mx, int my, float dt, float in) {
		if (skin == null && (looked == 0 || System.nanoTime() - looked > 2_000_000_000L)) load();
		if (skin == null || in < 0.02f || size < 1f) return;
		clock += dt;

		// The head looks toward the cursor, within a comfortable range; the body turns a little
		// with it, starting turned toward the middle of the screen.
		float headY = neckY - 4 * size;
		float wantYaw = clamp((mx - centerX) / (g.width() * 0.5f) * 55f, -50f, 40f);
		float wantPitch = clamp((my - headY) / (g.height() * 0.5f) * 35f, -25f, 30f);
		float k = Math.min(1f, dt * 6f);
		headYaw += (wantYaw - headYaw) * k;
		headPitch += (wantPitch - headPitch) * k;
		bodyYaw += ((-22f + headYaw * 0.3f) - bodyYaw) * k;
		float sway = (float) Math.sin(clock * 1.4) * 2.5f;

		// Drawn at the screen's own resolution, so the edges are as fine as the display allows.
		// The pose is re-rendered at most 30 times a second; the picture in between is reused.
		int px = Math.max(1, Math.min(4, Math.round(g.pixels())));
		float fine = size * px;
		long now = System.nanoTime();
		boolean due = now - renderedAt > 33_000_000L || fine != lastScale;
		if (due && changed(fine, sway)) {
			render(fine, sway);
			renderedAt = now;
			shownIn = -1;
		}

		float left = Math.round((centerX - imgW / 2f / px) * px) / (float) px;
		float top = Math.round((neckY + (TOP - 1) * size) * px) / (float) px;

		// As one texture where the version can: a single draw instead of thousands of rectangles.
		float quantized = Math.round(in * 32) / 32f;
		if (quantized != shownIn) {
			bake(quantized);
			shownIn = quantized;
			version++;
		}
		if (g.image(baked, imgW, imgH, version, left, top, 1f / px)) return;

		g.push(left, top, 1f / px);
		// Fully shown down to the chest, then fading out by the waist. Above the fade, rows that
		// match the next one are drawn together as one taller rectangle.
		int fadeFrom = (int) (imgH * 0.45f);
		for (int row = 0; row < imgH; row++) {
			int[] r = runs[row];
			if (r == null) continue;
			float alpha = fade(row) * in;
			if (alpha < 0.01f) continue;
			int tall = 1;
			if (row < fadeFrom) {
				while (row + tall < fadeFrom && Arrays.equals(r, runs[row + tall])) tall++;
			}
			for (int i = 0; i < r.length; i += 3) {
				g.fill(r[i], row, r[i] + r[i + 1], row + tall, SettingsPanel.alpha(r[i + 2], alpha));
			}
			row += tall - 1;
		}
		g.pop();
	}

	/** How much of a row shows: all of it down to the chest, then less and less to the waist. */
	private float fade(int row) {
		return 1f - smooth((row / (float) imgH - 0.45f) / 0.5f);
	}

	/** The picture with the fade and the fade-in applied, ready to upload. */
	private void bake(float in) {
		int n = imgW * imgH;
		if (baked == null || baked.length != n) baked = new int[n];
		for (int y = 0; y < imgH; y++) {
			float a = fade(y) * in;
			int row = y * imgW;
			for (int x = 0; x < imgW; x++) {
				int c = image[row + x];
				baked[row + x] = c == 0 ? 0 : SettingsPanel.alpha(c, a);
			}
		}
	}

	private boolean changed(float size, float sway) {
		if (Math.abs(headYaw - lastHeadYaw) < 0.25f && Math.abs(headPitch - lastHeadPitch) < 0.25f
				&& Math.abs(bodyYaw - lastBodyYaw) < 0.25f && Math.abs(sway - lastSway) < 0.2f && size == lastScale) {
			return false;
		}
		lastHeadYaw = headYaw;
		lastHeadPitch = headPitch;
		lastBodyYaw = bodyYaw;
		lastSway = sway;
		lastScale = size;
		return true;
	}

	private void render(float size, float sway) {
		imgW = Math.round(22 * size);
		imgH = Math.round((BOTTOM - TOP + 2) * size);
		int n = imgW * imgH;
		if (image == null || image.length != n) {
			image = new int[n];
			depth = new float[n];
		}
		Arrays.fill(image, 0);
		Arrays.fill(depth, Float.NEGATIVE_INFINITY);

		// Each part turns about its own pivot first, then the whole body turns.
		body = rotation((float) Math.toRadians(bodyYaw), 0, 0);
		float[][] parts = new float[4][];
		parts[BODY] = rotation(0, 0, 0);
		float look = clamp(headYaw - bodyYaw, -50f, 50f);
		// Positive pitch is the cursor below the head, so the head tips down toward it.
		parts[HEAD] = rotation((float) Math.toRadians(look), (float) Math.toRadians(-headPitch), 0);
		parts[RIGHT_ARM] = rotation(0, 0, (float) Math.toRadians(4 + sway));
		parts[LEFT_ARM] = rotation(0, 0, (float) Math.toRadians(-4 - sway));

		for (Box b : boxes) faces(b, parts[b.part], pivot(b.part), size);

		runs = new int[imgH][];
		int[] buf = new int[imgW * 3];
		for (int y = 0; y < imgH; y++) {
			int count = 0;
			int x = 0;
			while (x < imgW) {
				int c = image[y * imgW + x];
				if (c == 0) {
					x++;
					continue;
				}
				int start = x;
				while (x < imgW && image[y * imgW + x] == c) x++;
				buf[count++] = start;
				buf[count++] = x - start;
				buf[count++] = c;
			}
			if (count > 0) runs[y] = Arrays.copyOf(buf, count);
		}
	}

	/** Rotation as a 3x3 matrix: yaw about the vertical axis after pitch, and a roll for arms. */
	private static float[] rotation(float yaw, float pitch, float roll) {
		float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
		float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
		// Roll (z), then pitch (x), then yaw (y).
		float[] r = {cr, -sr, 0, sr, cr, 0, 0, 0, 1};
		float[] p = {1, 0, 0, 0, cp, -sp, 0, sp, cp};
		float[] yw = {cy, 0, sy, 0, 1, 0, -sy, 0, cy};
		return mul(yw, mul(p, r));
	}

	private static float[] mul(float[] a, float[] b) {
		float[] m = new float[9];
		for (int i = 0; i < 3; i++)
			for (int j = 0; j < 3; j++)
				m[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j];
		return m;
	}

	/** Where each part turns around: the neck for the head and body, the shoulders for the arms. */
	private float[] pivot(int part) {
		switch (part) {
			case RIGHT_ARM:
				return new float[] {-5, 2, 0};
			case LEFT_ARM:
				return new float[] {5, 2, 0};
			default:
				return new float[] {0, 0, 0};
		}
	}

	/** A point of a part, turned with it and then with the body, in image pixels and depth. */
	private float[] place(float[] m, float[] pivot, float x, float y, float z, float size, float[] out) {
		float px = x - pivot[0], py = y - pivot[1], pz = z - pivot[2];
		float lx = m[0] * px + m[1] * py + m[2] * pz + pivot[0];
		float ly = m[3] * px + m[4] * py + m[5] * pz + pivot[1];
		float lz = m[6] * px + m[7] * py + m[8] * pz + pivot[2];
		float[] b = body;
		float rx = b[0] * lx + b[1] * ly + b[2] * lz;
		float ry = b[3] * lx + b[4] * ly + b[5] * lz;
		float rz = b[6] * lx + b[7] * ly + b[8] * lz;
		out[0] = imgW / 2f + rx * size;
		out[1] = (ry - TOP + 1) * size;
		out[2] = rz;
		return out;
	}

	private void faces(Box b, float[] m, float[] pv, float size) {
		float g = b.grow;
		float x0 = b.x - g, y0 = b.y - g, z0 = b.z - g;
		float x1 = b.x + b.w + g, y1 = b.y + b.h + g, z1 = b.z + b.d + g;
		int w = (int) b.w, h = (int) b.h, d = (int) b.d;
		int u = b.u, v = b.v;
		// Each face: its texture rectangle and how texel (i, j) maps onto the box.
		// Front (z1), looking at the player: texture left is the player's right (x0).
		face(m, pv, size, u + d, v + d, w, h, x0, y0, z1, (x1 - x0) / w, 0, 0, 0, (y1 - y0) / h, 0);
		// Back (z0): texture left is the player's left (x1).
		face(m, pv, size, u + d + w + d, v + d, w, h, x1, y0, z0, -(x1 - x0) / w, 0, 0, 0, (y1 - y0) / h, 0);
		// The player's right side (x0): texture left is the back.
		face(m, pv, size, u, v + d, d, h, x0, y0, z0, 0, 0, (z1 - z0) / d, 0, (y1 - y0) / h, 0);
		// The player's left side (x1): texture left is the front.
		face(m, pv, size, u + d + w, v + d, d, h, x1, y0, z1, 0, 0, -(z1 - z0) / d, 0, (y1 - y0) / h, 0);
		// Top (y0): texture top is the back.
		face(m, pv, size, u + d, v, w, d, x0, y0, z0, (x1 - x0) / w, 0, 0, 0, 0, (z1 - z0) / d);
		// Bottom (y1), seen when the head tips up: texture top is the front.
		face(m, pv, size, u + d + w, v, w, d, x0, y1, z1, (x1 - x0) / w, 0, 0, 0, 0, -(z1 - z0) / d);
	}

	/**
	 * Rasterises one face texel by texel. (ox, oy, oz) is texel (0, 0)'s corner; (ax, ay, az) steps
	 * one texel right in the texture and (bx, by, bz) one texel down.
	 */
	private void face(float[] m, float[] pv, float size, int tu, int tv, int tw, int th,
			float ox, float oy, float oz, float ax, float ay, float az, float bx, float by, float bz) {
		float[] p00 = new float[3], p10 = new float[3], p01 = new float[3], p11 = new float[3];
		// Skip faces turned away: the cross product of the texture axes points out of the box when
		// the face is toward us.
		place(m, pv, ox, oy, oz, size, p00);
		place(m, pv, ox + ax * tw, oy + ay * tw, oz + az * tw, size, p10);
		place(m, pv, ox + bx * th, oy + by * th, oz + bz * th, size, p01);
		float ux = p10[0] - p00[0], uy = p10[1] - p00[1];
		float vx = p01[0] - p00[0], vy = p01[1] - p00[1];
		float cross = ux * vy - uy * vx;
		if (cross <= 0.0001f) return;
		// Light from the front and above: faces toward us are bright, sides and tops a little darker.
		float nz = cross / (float) Math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy) + 1e-6f);
		// Nearly edge-on: it would only leave a stray line of pixels.
		if (nz < 0.08f) return;
		float light = 0.62f + 0.38f * Math.min(1f, nz);
		if (az == 0 && bz != 0) light = Math.min(1f, light + 0.08f); // tops catch the light

		for (int j = 0; j < th; j++) {
			for (int i = 0; i < tw; i++) {
				int argb = skin[(tv + j) * 64 + tu + i];
				if ((argb >>> 24) < 128) continue;
				float cx = ox + ax * i + bx * j, cy = oy + ay * i + by * j, cz = oz + az * i + bz * j;
				place(m, pv, cx, cy, cz, size, p00);
				place(m, pv, cx + ax, cy + ay, cz + az, size, p10);
				place(m, pv, cx + bx, cy + by, cz + bz, size, p01);
				place(m, pv, cx + ax + bx, cy + ay + by, cz + az + bz, size, p11);
				quad(p00, p10, p11, p01, shade(argb, light));
			}
		}
	}

	/** Fills a texel's four corners, keeping whatever is nearer. */
	private void quad(float[] a, float[] b, float[] c, float[] d, int color) {
		float minX = Math.min(Math.min(a[0], b[0]), Math.min(c[0], d[0]));
		float maxX = Math.max(Math.max(a[0], b[0]), Math.max(c[0], d[0]));
		float minY = Math.min(Math.min(a[1], b[1]), Math.min(c[1], d[1]));
		float maxY = Math.max(Math.max(a[1], b[1]), Math.max(c[1], d[1]));
		int x0 = Math.max(0, (int) Math.floor(minX)), x1 = Math.min(imgW - 1, (int) Math.ceil(maxX));
		int y0 = Math.max(0, (int) Math.floor(minY)), y1 = Math.min(imgH - 1, (int) Math.ceil(maxY));
		float z = (a[2] + b[2] + c[2] + d[2]) / 4f;
		for (int y = y0; y <= y1; y++) {
			float py = y + 0.5f;
			for (int x = x0; x <= x1; x++) {
				float px = x + 0.5f;
				if (!inside(a, b, px, py) || !inside(b, c, px, py) || !inside(c, d, px, py) || !inside(d, a, px, py)) continue;
				int at = y * imgW + x;
				if (z >= depth[at]) {
					depth[at] = z;
					image[at] = color;
				}
			}
		}
	}

	/** Whether (px, py) is on the inner side of edge a→b (corners go clockwise on screen). */
	private static boolean inside(float[] a, float[] b, float px, float py) {
		return (b[0] - a[0]) * (py - a[1]) - (b[1] - a[1]) * (px - a[0]) >= -0.001f;
	}

	private static int shade(int argb, float light) {
		int r = Math.min(255, Math.round((argb >> 16 & 0xFF) * light));
		int gr = Math.min(255, Math.round((argb >> 8 & 0xFF) * light));
		int b = Math.min(255, Math.round((argb & 0xFF) * light));
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	private static float clamp(float v, float lo, float hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static float smooth(float t) {
		t = clamp(t, 0f, 1f);
		return t * t * (3 - 2 * t);
	}
}
