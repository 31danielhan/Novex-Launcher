package dev.novex.client.core;

final class Motion {
	private Motion() {}

	/** Quintic easing with zero velocity at both endpoints. */
	static float ease(float t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * t * (t * (t * 6 - 15) + 10);
	}
}
