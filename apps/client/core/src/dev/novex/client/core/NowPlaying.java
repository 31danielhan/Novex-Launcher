package dev.novex.client.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * What's playing on the computer, from any app (Spotify, Music, a YouTube tab...), for the Now
 * playing module, with play/pause and skip. Each system has its own helper, which prints a line
 * whenever something changes and takes commands (toggle, next, previous) on stdin:
 * - macOS: a small library shipped in the jar (tools/now-playing) runs inside /usr/bin/perl, which
 *   macOS still lets read the system's Now Playing info. It prints JSON.
 * - Windows: a PowerShell script reads the system media controls (the ones the volume flyout
 *   shows). It prints JSON too.
 * - Linux: a Bash loop around playerctl, which reads any MPRIS player. It prints the fields
 *   separated by \u001f, or NO_PLAYERCTL when playerctl isn't installed.
 * Started only while the module is on; it ends with the game or when the module is turned off.
 */
public final class NowPlaying {
	public static volatile String title = "", artist = "", app = "";
	public static volatile boolean playing;
	private static volatile double elapsed, duration;
	private static volatile long receivedAt;

	private static Process process;
	private static OutputStream commands;
	private static long nextTry;

	private NowPlaying() {}

	/** Set when Linux has no playerctl to read players with. */
	public static volatile boolean missingPlayerctl;

	private static final String OS = System.getProperty("os.name", "").toLowerCase();
	private static final boolean MAC = OS.contains("mac");
	private static final boolean WINDOWS = OS.contains("win");
	private static final boolean LINUX = OS.contains("linux") || OS.contains("bsd");

	public static boolean supported() {
		return MAC || WINDOWS || LINUX;
	}

	/** Why nothing can show, or null when it can. */
	public static String problem() {
		if (!supported()) return "Not available on this system";
		if (missingPlayerctl) return "Install playerctl to show music";
		return null;
	}

	/** Whether a track or video is loaded (playing or paused). An app with no title is just holding an idle session. */
	public static boolean present() {
		return !title.isEmpty();
	}

	/** Seconds into the track, moving on between updates while playing. */
	public static double position() {
		double at = elapsed;
		if (playing) at += (System.nanoTime() - receivedAt) / 1e9;
		return duration > 0 ? Math.min(at, duration) : at;
	}

	public static double duration() {
		return duration;
	}

	/** Starts or stops the helper to match the module; called every frame, cheap when nothing changes. */
	static synchronized void keep(boolean wanted) {
		if (!supported()) return;
		boolean alive = process != null && isAlive(process);
		if (wanted && !alive && System.currentTimeMillis() >= nextTry) start();
		else if (!wanted && process != null) stop();
	}

	public static void toggle() {
		send("toggle");
		// Shows at once; the helper confirms within half a second.
		elapsed = position();
		receivedAt = System.nanoTime();
		playing = !playing;
	}

	public static void next() {
		send("next");
	}

	public static void previous() {
		send("previous");
	}

	private static synchronized void send(String command) {
		if (commands == null) return;
		try {
			commands.write((command + "\n").getBytes(StandardCharsets.UTF_8));
			commands.flush();
		} catch (Exception e) {
			stop();
		}
	}

	private static void start() {
		// Tries again in a few seconds if this one fails or the helper exits.
		nextTry = System.currentTimeMillis() + 5000;
		try {
			ProcessBuilder pb;
			if (WINDOWS) {
				byte[] script = WINDOWS_SCRIPT.getBytes(StandardCharsets.UTF_16LE);
				pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
						"-EncodedCommand", java.util.Base64.getEncoder().encodeToString(script));
			} else if (LINUX) {
				pb = new ProcessBuilder("bash", "-c", LINUX_SCRIPT);
			} else {
				File lib = extract();
				pb = new ProcessBuilder("/usr/bin/perl", "-e",
						"use DynaLoader; DynaLoader::dl_load_file($ARGV[0]) or die DynaLoader::dl_error();", lib.getAbsolutePath());
				pb.environment().put("NOVEX_NOW_PLAYING", "1");
			}
			pb.redirectErrorStream(true);
			final Process p = pb.start();
			process = p;
			commands = p.getOutputStream();
			Thread reader = new Thread(new Runnable() {
				public void run() {
					read(p);
				}
			}, "Novex Now Playing");
			reader.setDaemon(true);
			reader.start();
		} catch (Exception e) {
			System.err.println("[Novex] Now playing isn't available: " + e);
			process = null;
			commands = null;
		}
	}

	private static synchronized void stop() {
		if (process != null) process.destroy();
		process = null;
		commands = null;
		title = artist = app = "";
		playing = false;
	}

	private static void read(Process p) {
		try {
			BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
			String line;
			while ((line = in.readLine()) != null) {
				if (line.equals("NO_PLAYERCTL")) {
					missingPlayerctl = true;
					continue;
				}
				if (LINUX && !line.startsWith("{")) {
					readPlayerctl(line);
					continue;
				}
				if (!line.startsWith("{")) continue;
				try {
					JsonObject o = new JsonParser().parse(line).getAsJsonObject();
					if (o.has("error")) continue;
					title = o.get("title").getAsString();
					artist = o.get("artist").getAsString();
					app = o.get("app").getAsString();
					playing = o.get("playing").getAsBoolean();
					elapsed = o.get("elapsed").getAsDouble();
					duration = o.get("duration").getAsDouble();
					receivedAt = System.nanoTime();
				} catch (RuntimeException ignored) {
					// A line we don't understand; the next one replaces it.
				}
			}
		} catch (Exception ignored) {
			// The helper ended.
		}
	}

	/** One playerctl line: status, player, position and length (microseconds), artist, title. */
	private static void readPlayerctl(String line) {
		missingPlayerctl = false;
		String[] f = line.split("\u001f", -1);
		if (f.length < 6) {
			title = artist = app = "";
			playing = false;
			return;
		}
		title = f[5];
		artist = f[4];
		app = f[1].isEmpty() ? "" : Character.toUpperCase(f[1].charAt(0)) + f[1].substring(1);
		playing = f[0].equals("Playing");
		elapsed = micros(f[2]);
		duration = micros(f[3]);
		receivedAt = System.nanoTime();
	}

	private static double micros(String s) {
		try {
			return Long.parseLong(s.trim()) / 1e6;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** Polls playerctl every second, printing a line when it changes, and runs commands from stdin. */
	private static final String LINUX_SCRIPT =
			"command -v playerctl >/dev/null || { echo NO_PLAYERCTL; exit 0; }\n"
			+ "s=$'\\x1f'; last=x\n"
			+ "while :; do\n"
			+ "  now=$(playerctl metadata --format \"{{status}}$s{{playerName}}$s{{position}}$s{{mpris:length}}$s{{artist}}$s{{title}}\" 2>/dev/null)\n"
			+ "  [ \"$now\" != \"$last\" ] && { printf '%s\\n' \"$now\"; last=$now; }\n"
			+ "  if read -r -t 1 c; then case $c in toggle) playerctl play-pause;; next) playerctl next;; previous) playerctl previous;; esac\n"
			+ "  elif [ $? -le 128 ]; then exit 0; fi\n"
			+ "done\n";

	/**
	 * Reads Windows' media controls (any app that shows in the volume flyout) through WinRT,
	 * printing JSON when it changes and running commands from stdin.
	 */
	private static final String WINDOWS_SCRIPT =
			"$ErrorActionPreference = 'Stop'\n"
			+ "[Console]::OutputEncoding = [Text.Encoding]::UTF8\n"
			+ "Add-Type -AssemblyName System.Runtime.WindowsRuntime\n"
			+ "$asTask = [WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1\n"
			+ "function Await($op, [Type]$type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $null = $t.Wait(-1); $t.Result }\n"
			+ "$M = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime]\n"
			+ "$P = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType=WindowsRuntime]\n"
			+ "$manager = Await ($M::RequestAsync()) $M\n"
			+ "$in = [Console]::In; $read = $in.ReadLineAsync(); $last = ''\n"
			+ "while ($true) {\n"
			+ "  $s = $manager.GetCurrentSession()\n"
			+ "  if ($read.IsCompleted) {\n"
			+ "    $c = $read.Result; if ($null -eq $c) { break }\n"
			+ "    if ($s) { switch ($c) { 'toggle' { $null = $s.TryTogglePlayPauseAsync() } 'next' { $null = $s.TrySkipNextAsync() } 'previous' { $null = $s.TrySkipPreviousAsync() } } }\n"
			+ "    $read = $in.ReadLineAsync()\n"
			+ "  }\n"
			+ "  $o = [ordered]@{ title = ''; artist = ''; app = ''; playing = $false; elapsed = 0.0; duration = 0.0 }\n"
			+ "  if ($s) {\n"
			+ "    try { $p = Await ($s.TryGetMediaPropertiesAsync()) $P; $o.title = [string]$p.Title; $o.artist = [string]$p.Artist } catch {}\n"
			+ "    $o.app = ([string]$s.SourceAppUserModelId -replace '\\.exe$', '' -replace '^.*!', '')\n"
			+ "    $o.playing = [string]$s.GetPlaybackInfo().PlaybackStatus -eq 'Playing'\n"
			+ "    $t = $s.GetTimelineProperties(); $o.elapsed = $t.Position.TotalSeconds; $o.duration = $t.EndTime.TotalSeconds\n"
			+ "  }\n"
			+ "  $j = $o | ConvertTo-Json -Compress\n"
			+ "  if ($j -ne $last) { [Console]::Out.WriteLine($j); [Console]::Out.Flush(); $last = $j }\n"
			+ "  Start-Sleep -Milliseconds 500\n"
			+ "}\n";

	/** The helper library, copied out of the jar into the temp folder once per game. */
	private static File extract() throws Exception {
		File out = new File(System.getProperty("java.io.tmpdir"), "novex-now-playing-" + NovexCore.ID + ".dylib");
		InputStream in = NowPlaying.class.getResourceAsStream("/novex-now-playing.dylib");
		if (in == null) throw new IllegalStateException("helper missing from the jar");
		try {
			OutputStream o = new FileOutputStream(out);
			try {
				byte[] buf = new byte[16384];
				int n;
				while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
			} finally {
				o.close();
			}
		} finally {
			in.close();
		}
		return out;
	}

	private static boolean isAlive(Process p) {
		try {
			p.exitValue();
			return false;
		} catch (IllegalThreadStateException e) {
			return true;
		}
	}

	/** "1:05" from seconds. */
	public static String time(double seconds) {
		int s = (int) Math.max(0, seconds);
		return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
	}
}
