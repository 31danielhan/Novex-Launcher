package dev.novex.client.core;

enum MenuTheme {
	LIGHT("Light", 0xFF465477, 0xFF1E283D, 0xFFACBFF5),
	DARK("Dark", 0xFF292A38, 0xFF111217, 0xFF9199D0),
	LAVENDER("Lavender", 0xFF513767, 0xFF1D152B, 0xFFC39BF5),
	FOREST("Forest", 0xFF294B3D, 0xFF10251F, 0xFF8AD7A6),
	OCEAN("Ocean", 0xFF274961, 0xFF101E34, 0xFF80CBF6);

	final String label;
	final int top, bottom, accent;

	MenuTheme(String label, int top, int bottom, int accent) {
		this.label = label;
		this.top = top;
		this.bottom = bottom;
		this.accent = accent;
	}

	static MenuTheme current() {
		Config c = NovexCore.config;
		for (MenuTheme theme : values()) if (theme.name().equals(c.menuTheme)) return theme;
		return c.menuLight ? LIGHT : DARK;
	}

	void backdrop(Gfx g, float opacity) {
		for (int i = 0; i < 48; i++) {
			float t = (i + 0.5f) / 48f;
			int color = SettingsPanel.mix(top, bottom, Motion.ease(t));
			g.fill(0, i * g.height() / 48, g.width(), (i + 1) * g.height() / 48,
					SettingsPanel.alpha(color, opacity));
		}
	}
}
