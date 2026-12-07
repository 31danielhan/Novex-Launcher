package dev.novex.client.core;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/** A north-up surface map sampled in batches on the client thread from already loaded chunks. */
final class Minimap extends Hud.Element {
	private static final int CELLS = 32;
	private static final int BLOCKS_PER_CELL = 2;
	private static final int MAP_PIXELS = CELLS * 2;
	private static final int INSET = 5, TOP = 18, W = MAP_PIXELS + INSET * 2, H = TOP + MAP_PIXELS + INSET;
	private static final int UNKNOWN = 0xFF202832;
	private static final long REFRESH_NANOS = 800_000_000L;

	private static WeakReference<Object> world = new WeakReference<>(null);
	private final int[] demo = previewTerrain();
	private int[] terrain = new int[CELLS * CELLS];
	private int[] staging = new int[CELLS * CELLS];
	private int row = CELLS;
	private int originX, originZ, nextX, nextZ;
	private boolean ready;
	private int version;
	private long nextRefresh, nextBatch;

	Minimap() { super("minimap", Module.MINIMAP); }

	static void release() { world.clear(); }

	int width(Gfx g, Game game, boolean preview) { return W; }
	int height(Gfx g, Game game, boolean preview) { return H; }

	float[] defaultSpot(Gfx g, Game game, boolean preview, float scale) {
		return new float[] {8, Hud.metricsBottom(g, game, preview, Integer.MAX_VALUE)};
	}

	@Override
	void draw(Gfx g, Game game, boolean preview) {
		boolean live = game.active();
		if (live) sample(game);

		Hud.card(g, 0, 0, W, H);
		Hud.label(g, Lang.tr("Minimap"), INSET, 5, Hud.textColor(), NovexCore.config.hudShadow);
		Hud.label(g, "N", W - INSET - g.textWidth("N"), 5, Hud.DIM, NovexCore.config.hudShadow);

		if (live && ready) drawTerrain(g, terrain, version);
		else if (preview) drawTerrain(g, demo, Integer.MAX_VALUE);
		else g.fill(INSET, TOP, INSET + MAP_PIXELS, TOP + MAP_PIXELS, UNKNOWN);

		float x = INSET + MAP_PIXELS / 2f, y = TOP + MAP_PIXELS / 2f;
		if (live && ready) {
			x = INSET + Math.max(4, Math.min(MAP_PIXELS - 4, (float) (game.x() - originX)));
			y = TOP + Math.max(4, Math.min(MAP_PIXELS - 4, (float) (game.z() - originZ)));
		}
		arrow(g, x, y, live ? game.mapYaw() : 160);
	}

	private void sample(Game game) {
		Object level = game.mapWorld();
		if (level == null) return;
		if (world.get() != level) {
			world = new WeakReference<>(level);
			ready = false;
			row = CELLS;
			nextRefresh = nextBatch = 0;
		}
		int x = (int) Math.floor(game.x()), z = (int) Math.floor(game.z());
		long now = System.nanoTime();
		if (now < nextBatch) return;
		if (row == CELLS) {
			int radius = CELLS * BLOCKS_PER_CELL / 2;
			if (ready && now < nextRefresh && Math.abs(x - originX - radius) < 12
					&& Math.abs(z - originZ - radius) < 12) return;
			nextX = x - radius;
			nextZ = z - radius;
			row = 0;
		}
		nextBatch = now + 16_000_000L;
		int end = Math.min(CELLS, row + 4);
		for (; row < end; row++) {
			for (int col = 0; col < CELLS; col++) {
				int color = game.surfaceColor(nextX + col * BLOCKS_PER_CELL + 1, nextZ + row * BLOCKS_PER_CELL + 1);
				staging[row * CELLS + col] = color == 0 ? UNKNOWN : color;
			}
		}
		if (row == CELLS) {
			if (!ready || !Arrays.equals(terrain, staging)) {
				int[] previous = terrain;
				terrain = staging;
				staging = previous;
				version++;
			}
			originX = nextX;
			originZ = nextZ;
			ready = true;
			nextRefresh = now + REFRESH_NANOS;
		}
	}

	private static void drawTerrain(Gfx g, int[] data, int version) {
		if (g.image(data, CELLS, CELLS, version, INSET, TOP, 2)) return;
		for (int y = 0; y < CELLS; y++) {
			int x = 0;
			while (x < CELLS) {
				int start = x;
				int color = data[y * CELLS + x++];
				while (x < CELLS && data[y * CELLS + x] == color) x++;
				g.fill(INSET + start * 2, TOP + y * 2, INSET + x * 2, TOP + y * 2 + 2, color);
			}
		}
	}

	private static void arrow(Gfx g, float x, float y, float yaw) {
		double angle = Math.toRadians(yaw);
		double dx = -Math.sin(angle), dy = Math.cos(angle);
		Shapes.round(g, x - 3, y - 3, x + 3, y + 3, 3, 0xDD111B25);
		for (int i = 0; i <= 4; i++) {
			int px = Math.round((float) (x + i * dx)), py = Math.round((float) (y + i * dy));
			g.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFFFFF);
		}
	}

	private static int[] previewTerrain() {
		int[] pixels = new int[CELLS * CELLS];
		for (int y = 0; y < CELLS; y++) {
			for (int x = 0; x < CELLS; x++) {
				int bank = 10 + (int) (4 * Math.sin(y / 6.0));
				int color = x < bank ? 0xFF355D8F : x == bank ? 0xFFBAAA78
						: (x * 13 + y * 7) % 9 < 3 ? 0xFF5A8248 : 0xFF6A9856;
				pixels[y * CELLS + x] = color;
			}
		}
		return pixels;
	}
}
