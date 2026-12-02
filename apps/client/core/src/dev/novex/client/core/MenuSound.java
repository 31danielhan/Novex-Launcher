package dev.novex.client.core;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;

enum MenuSound {
	OFF("Off", 0, 0, 0),
	THOCKY("Thocky", 165, 0.32, 0.056),
	CREAMY("Creamy", 280, 0.12, 0.071),
	CLACKY("Clacky", 580, 0.65, 0.042);

	private static final AudioFormat FORMAT = new AudioFormat(22050, 16, 1, true, false);
	private static final ExecutorService AUDIO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Novex menu audio");
		t.setDaemon(true);
		return t;
	});
	private static Clip current;
	private static final java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean();
	enum Cue {
		HOVER(95), CLICK(35), DRAG(140), SCROLL(75);

		final long interval;
		long last;

		Cue(int milliseconds) {
			interval = milliseconds * 1_000_000L;
		}
	}

	final String label;
	private final double pitch, noise, duration;

	MenuSound(String label, double pitch, double noise, double duration) {
		this.label = label;
		this.pitch = pitch;
		this.noise = noise;
		this.duration = duration;
	}

	static MenuSound selected() {
		for (MenuSound sound : values()) if (sound.label.equals(NovexCore.config.menuSound)) return sound;
		return CREAMY;
	}

	static void play(Cue cue) {
		MenuSound sound = selected();
		int volume = Math.max(0, Math.min(100, NovexCore.config.menuVolume));
		long now = System.nanoTime();
		if (sound == OFF || volume == 0 || now - cue.last < cue.interval) return;
		if (!busy.compareAndSet(false, true)) return;
		cue.last = now;
		AUDIO.execute(() -> {
			try {
				sound.output(cue, volume);
			} finally {
				busy.set(false);
			}
		});
	}

	private void output(Cue cue, int volume) {
		try {
			if (current != null) current.close();
			current = null;
			byte[] pcm = render(cue, volume);
			Clip clip = AudioSystem.getClip();
			clip.open(FORMAT, pcm, 0, pcm.length);
			current = clip;
			clip.start();
		} catch (Exception ignored) {
			// Audio output isn't available on every device.
		}
	}

	byte[] render(Cue cue, int volume) {
		double length = cue == Cue.DRAG ? 0.09 : duration;
		byte[] pcm = new byte[(int) (FORMAT.getSampleRate() * length) * 2];
		java.util.Random random = new java.util.Random(97);
		double grain = 0;
		for (int i = 0; i < pcm.length / 2; i++) {
			double t = i / FORMAT.getSampleRate();
			grain = 0.62 * grain + 0.38 * (random.nextDouble() * 2 - 1);
			double decay = Math.pow(1 - t / length, 3);
			double wave;
			switch (cue) {
				case CLICK:
					// A short, bright attack over a falling, rounded pop.
					wave = tone(pitch * 1.9, t, 7) * 0.74 + grain * Math.exp(-t * 260) * 0.55;
					break;
				case DRAG:
					// A brushed texture with a slower attack and two soft pulses.
					wave = grain * (0.66 + 0.34 * tone(43, t, 0)) * 1.25 + tone(pitch * 0.53, t, 1) * 0.14;
					decay *= Math.min(1, t / 0.012);
					break;
				case SCROLL:
					wave = tone(pitch * 0.76, t, 2) * 0.32 + grain * Math.exp(-t * 140) * 0.40;
					break;
				default:
					// The key's downstroke and a quieter housing resonance.
					wave = tone(pitch, t, 2) * 0.46 + tone(pitch * 2.34, t, 1) * 0.18 * Math.exp(-t * 90)
							+ grain * (0.2 + noise) * Math.exp(-t * 105);
					break;
			}
			double attack = Math.min(1, t / 0.0014);
			int sample = (int) (wave * attack * decay * volume * 170);
			pcm[i * 2] = (byte) sample;
			pcm[i * 2 + 1] = (byte) (sample >> 8);
		}
		return pcm;
	}

	private static double tone(double hz, double time, double fall) {
		return Math.sin(2 * Math.PI * hz * time * (1 - time * fall));
	}
}
