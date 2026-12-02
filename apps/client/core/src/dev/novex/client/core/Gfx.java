package dev.novex.client.core;

/** What the HUD needs from a version's drawing API. Colors are ARGB. */
public interface Gfx {
	int width();

	int height();

	/** Screen pixels per GUI pixel, so shapes can be drawn at the screen's own resolution. */
	default float pixels() { return 2f; }

	void fill(int x1, int y1, int x2, int y2, int color);

	void text(String s, int x, int y, int color, boolean shadow);

	int textWidth(String s);

	int lineHeight();

	/** Draws an item stack handed out by {@link Game#armor()}. */
	void item(Object stack, int x, int y);

	/** Moves the origin to (x, y) and scales everything drawn until {@link #pop()}. */
	void push(float x, float y, float scale);

	void pop();

	/**
	 * Draws the item with this id ("minecraft:clock") at 16x16. Returns false when it can't: the
	 * version lacks the item, or items aren't ready yet (on newer versions, before a world loads).
	 */
	boolean icon(String itemId, int x, int y);

	/**
	 * Draws a line icon ({@link Icons}) filling a box {@link Icons#SMALL} or {@link Icons#BIG} pixels
	 * square at (x, y). Returns false where the version can't, and callers draw something else.
	 */
	default boolean symbol(int codepoint, int x, int y, boolean big, int color) {
		return false;
	}

	/**
	 * Draws a picture: `argb` holds w×h pixels, row by row, drawn at (x, y) with each pixel `scale`
	 * units wide. `version` changes whenever the pixels do, so the texture is only uploaded then.
	 * There's one picture slot. Returns false where the version can't, and callers draw it another way.
	 */
	default boolean image(int[] argb, int w, int h, int version, float x, float y, float scale) {
		return false;
	}

	/** White pixels with alpha for a mask texture, made only the first time a mask is drawn. */
	interface MaskSource {
		int[] pixels();
	}

	/**
	 * Draws a mask texture, tinted `color`, over (x1, y1)-(x2, y2), mirrored left-right and/or up-down.
	 * The texture (size×size, from `source`) is made once per `key` and kept. Rounded shapes are built
	 * from these corners: a handful of draws instead of a fill for every row of every curve. Returns
	 * false where the version can't, and callers draw it another way.
	 */
	default boolean mask(int key, int size, MaskSource source, float x1, float y1, float x2, float y2, boolean flipX,
			boolean flipY, int color) {
		return false;
	}

	/**
	 * A glass shape drawn by a shader: a rounded rectangle with corners `radius` units round, tinted
	 * `color`, with a rim light and sheen. Style 0 is a panel, 1 a card. Returns false where the
	 * version can't, and callers draw a plain rounded shape instead.
	 */
	default boolean glass(float x1, float y1, float x2, float y2, float radius, int style, int color) {
		return false;
	}

	/** Clips drawing to a rectangle in screen GUI pixels (not affected by push) until {@link #noClip()}. */
	void clip(int x1, int y1, int x2, int y2);

	void noClip();
}
