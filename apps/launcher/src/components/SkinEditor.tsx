import { useCallback, useEffect, useRef, useState, type PointerEvent } from "react";
import { Eraser, Grid3x3, PaintBucket, Pencil, Pipette, Redo2, Undo2 } from "lucide-react";
import { t } from "../i18n";
import { toPixels, toPng } from "../lib/skin";
import { Button, cx } from "./ui";

type Tool = "pencil" | "eraser" | "fill" | "picker";

const SCALE = 8;
const SIZE = 64 * SCALE;
const HISTORY = 60;

/** Every face of every part of the skin, for the template outlines: [x, y, w, h]. */
function templateFaces(slim: boolean): { rect: [number, number, number, number]; outer: boolean }[] {
  const arm = slim ? 3 : 4;
  // [u, v, w, h, d, outer]
  const boxes: [number, number, number, number, number, boolean][] = [
    [0, 0, 8, 8, 8, false], // head
    [32, 0, 8, 8, 8, true], // hat
    [16, 16, 8, 12, 4, false], // body
    [16, 32, 8, 12, 4, true], // jacket
    [40, 16, arm, 12, 4, false], // right arm
    [40, 32, arm, 12, 4, true],
    [32, 48, arm, 12, 4, false], // left arm
    [48, 48, arm, 12, 4, true],
    [0, 16, 4, 12, 4, false], // right leg
    [0, 32, 4, 12, 4, true],
    [16, 48, 4, 12, 4, false], // left leg
    [0, 48, 4, 12, 4, true],
  ];
  return boxes.flatMap(([u, v, w, h, d, outer]) =>
    (
      [
        [u + d, v, w, d],
        [u + d + w, v, w, d],
        [u, v + d, d, h],
        [u + d, v + d, w, h],
        [u + d + w, v + d, d, h],
        [u + d + w + d, v + d, w, h],
      ] as [number, number, number, number][]
    ).map((rect) => ({ rect, outer })),
  );
}

const hex = (r: number, g: number, b: number) =>
  "#" + [r, g, b].map((v) => v.toString(16).padStart(2, "0")).join("");

/** A pixel editor for a skin's 64x64 texture. Changes go to `onChange` as base64 PNG. */
export function SkinEditor({
  png,
  slim,
  onChange,
}: {
  png: string;
  slim: boolean;
  onChange: (png: string) => void;
}) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const pixels = useRef<ImageData | null>(null);
  const undo = useRef<ImageData[]>([]);
  const redo = useRef<ImageData[]>([]);
  const last = useRef<[number, number] | null>(null);
  const painting = useRef(false);
  const emitting = useRef(0);
  const ownPng = useRef<string | null>(null);
  const [tool, setTool] = useState<Tool>("pencil");
  const [color, setColor] = useState("#6d3fd9");
  const [recent, setRecent] = useState<string[]>([]);
  const [grid, setGrid] = useState(true);
  const [hover, setHover] = useState<[number, number] | null>(null);
  const [, bump] = useState(0);

  const draw = useCallback(() => {
    const c = canvas.current;
    const px = pixels.current;
    if (!c || !px) return;
    const g = c.getContext("2d")!;
    g.imageSmoothingEnabled = false;
    // Checkerboard under see-through pixels.
    for (let y = 0; y < 64; y++)
      for (let x = 0; x < 64; x++) {
        g.fillStyle = (x + y) % 2 ? "#2a2d33" : "#33363d";
        g.fillRect(x * SCALE, y * SCALE, SCALE, SCALE);
      }
    const tmp = document.createElement("canvas");
    tmp.width = tmp.height = 64;
    tmp.getContext("2d")!.putImageData(px, 0, 0);
    g.drawImage(tmp, 0, 0, SIZE, SIZE);
    if (grid) {
      g.strokeStyle = "rgba(255,255,255,0.06)";
      g.lineWidth = 1;
      g.beginPath();
      for (let i = 1; i < 64; i++) {
        g.moveTo(i * SCALE + 0.5, 0);
        g.lineTo(i * SCALE + 0.5, SIZE);
        g.moveTo(0, i * SCALE + 0.5);
        g.lineTo(SIZE, i * SCALE + 0.5);
      }
      g.stroke();
      // Each face of the template: inner parts in white, outer layers in purple.
      for (const { rect, outer } of templateFaces(slim)) {
        g.strokeStyle = outer ? "rgba(167,139,250,0.55)" : "rgba(255,255,255,0.35)";
        g.strokeRect(rect[0] * SCALE + 0.5, rect[1] * SCALE + 0.5, rect[2] * SCALE - 1, rect[3] * SCALE - 1);
      }
    }
  }, [grid, slim]);

  // Load the skin, unless it's the one this editor just produced.
  useEffect(() => {
    if (png === ownPng.current) return;
    let alive = true;
    toPixels(png).then((p) => {
      if (!alive) return;
      pixels.current = p;
      undo.current = [];
      redo.current = [];
      bump((n) => n + 1);
      draw();
    });
    return () => {
      alive = false;
    };
  }, [png, draw]);

  useEffect(draw, [draw]);

  const emit = useCallback(() => {
    if (emitting.current) return;
    emitting.current = requestAnimationFrame(() => {
      emitting.current = 0;
      if (!pixels.current) return;
      const out = toPng(pixels.current);
      ownPng.current = out;
      onChange(out);
    });
  }, [onChange]);

  const snapshot = () => {
    const px = pixels.current;
    if (!px) return;
    undo.current.push(new ImageData(new Uint8ClampedArray(px.data), 64, 64));
    if (undo.current.length > HISTORY) undo.current.shift();
    redo.current = [];
    bump((n) => n + 1);
  };

  const step = (from: ImageData[], to: ImageData[]) => {
    const px = pixels.current;
    const prev = from.pop();
    if (!px || !prev) return;
    to.push(new ImageData(new Uint8ClampedArray(px.data), 64, 64));
    pixels.current = prev;
    bump((n) => n + 1);
    draw();
    emit();
  };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!(e.metaKey || e.ctrlKey) || e.key.toLowerCase() !== "z") return;
      const target = e.target as HTMLElement | null;
      if (target && ["INPUT", "TEXTAREA"].includes(target.tagName)) return;
      e.preventDefault();
      if (e.shiftKey) step(redo.current, undo.current);
      else step(undo.current, redo.current);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });

  const at = (e: PointerEvent<HTMLCanvasElement>): [number, number] => {
    const r = e.currentTarget.getBoundingClientRect();
    return [
      Math.max(0, Math.min(63, Math.floor(((e.clientX - r.left) / r.width) * 64))),
      Math.max(0, Math.min(63, Math.floor(((e.clientY - r.top) / r.height) * 64))),
    ];
  };

  const rgba = (): [number, number, number, number] => {
    const n = parseInt(color.slice(1), 16);
    return [(n >> 16) & 255, (n >> 8) & 255, n & 255, 255];
  };

  const set = (x: number, y: number, c: [number, number, number, number]) => {
    const d = pixels.current!.data;
    const i = (y * 64 + x) * 4;
    d[i] = c[0];
    d[i + 1] = c[1];
    d[i + 2] = c[2];
    d[i + 3] = c[3];
  };

  /** Paints every pixel on the line from the last point, so quick strokes have no gaps. */
  const paintTo = (x: number, y: number) => {
    const c: [number, number, number, number] = tool === "eraser" ? [0, 0, 0, 0] : rgba();
    const [x0, y0] = last.current ?? [x, y];
    const n = Math.max(Math.abs(x - x0), Math.abs(y - y0), 1);
    for (let i = 0; i <= n; i++) set(Math.round(x0 + ((x - x0) * i) / n), Math.round(y0 + ((y - y0) * i) / n), c);
    last.current = [x, y];
  };

  const fill = (x: number, y: number) => {
    const d = pixels.current!.data;
    const start = (y * 64 + x) * 4;
    const from = [d[start], d[start + 1], d[start + 2], d[start + 3]];
    const to = rgba();
    if (from.every((v, i) => v === to[i])) return;
    const same = (i: number) => d[i] === from[0] && d[i + 1] === from[1] && d[i + 2] === from[2] && d[i + 3] === from[3];
    const stack: [number, number][] = [[x, y]];
    while (stack.length) {
      const [cx, cy] = stack.pop()!;
      if (cx < 0 || cy < 0 || cx > 63 || cy > 63 || !same((cy * 64 + cx) * 4)) continue;
      set(cx, cy, to);
      stack.push([cx + 1, cy], [cx - 1, cy], [cx, cy + 1], [cx, cy - 1]);
    }
  };

  const remember = (c: string) => setRecent((r) => [c, ...r.filter((x) => x !== c)].slice(0, 12));

  const onDown = (e: PointerEvent<HTMLCanvasElement>) => {
    if (!pixels.current) return;
    const [x, y] = at(e);
    if (tool === "picker") {
      const d = pixels.current.data;
      const i = (y * 64 + x) * 4;
      if (d[i + 3] > 0) {
        const c = hex(d[i], d[i + 1], d[i + 2]);
        setColor(c);
        remember(c);
      }
      setTool("pencil");
      return;
    }
    snapshot();
    if (tool === "fill") {
      fill(x, y);
      remember(color);
      draw();
      emit();
      return;
    }
    e.currentTarget.setPointerCapture(e.pointerId);
    painting.current = true;
    last.current = null;
    paintTo(x, y);
    if (tool === "pencil") remember(color);
    draw();
    emit();
  };

  const onMove = (e: PointerEvent<HTMLCanvasElement>) => {
    const p = at(e);
    setHover(p);
    if (!painting.current) return;
    paintTo(p[0], p[1]);
    draw();
    emit();
  };

  const onUp = () => {
    painting.current = false;
    last.current = null;
  };

  const tools: { id: Tool; icon: typeof Pencil; label: string }[] = [
    { id: "pencil", icon: Pencil, label: t("Pencil") },
    { id: "eraser", icon: Eraser, label: t("Eraser") },
    { id: "fill", icon: PaintBucket, label: t("Fill") },
    { id: "picker", icon: Pipette, label: t("Pick a color") },
  ];

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-2">
        <div className="hairline flex rounded-lg border p-0.5">
          {tools.map(({ id, icon: Icon, label }) => (
            <button
              key={id}
              type="button"
              title={label}
              aria-label={label}
              aria-pressed={tool === id}
              onClick={() => setTool(id)}
              className={cx(
                "grid h-8 w-8 place-items-center rounded-md transition",
                tool === id ? "bg-accent text-accent-fg" : "text-muted hover:bg-fg/5 hover:text-fg",
              )}
            >
              <Icon size={15} />
            </button>
          ))}
        </div>
        <label className="hairline flex h-9 cursor-pointer items-center gap-2 rounded-lg border px-2 text-[12px] text-muted">
          <input
            type="color"
            value={color}
            onChange={(e) => setColor(e.target.value)}
            className="h-6 w-6 cursor-pointer rounded border-0 bg-transparent p-0"
            aria-label={t("Color")}
          />
          {color.toUpperCase()}
        </label>
        <div className="flex gap-1">
          {recent.map((c) => (
            <button
              key={c}
              type="button"
              aria-label={c}
              onClick={() => setColor(c)}
              className={cx("h-6 w-6 rounded-md border border-fg/15", c === color && "ring-2 ring-accent")}
              style={{ background: c }}
            />
          ))}
        </div>
        <div className="flex-1" />
        <Button variant="ghost" icon={Grid3x3} className="h-8 px-2.5 text-[12px]" onClick={() => setGrid((g) => !g)}>
          {grid ? t("Hide guides") : t("Show guides")}
        </Button>
        <Button variant="ghost" icon={Undo2} className="h-8 px-2.5" aria-label={t("Undo")} disabled={!undo.current.length} onClick={() => step(undo.current, redo.current)} />
        <Button variant="ghost" icon={Redo2} className="h-8 px-2.5" aria-label={t("Redo")} disabled={!redo.current.length} onClick={() => step(redo.current, undo.current)} />
      </div>
      <canvas
        ref={canvas}
        width={SIZE}
        height={SIZE}
        onPointerDown={onDown}
        onPointerMove={onMove}
        onPointerUp={onUp}
        onPointerCancel={onUp}
        onPointerLeave={() => setHover(null)}
        className="hairline aspect-square w-full max-w-[512px] cursor-crosshair touch-none rounded-lg border [image-rendering:pixelated]"
      />
      <p className="text-[12px] text-muted">
        {hover ? `${hover[0]}, ${hover[1]} · ` : ""}
        {t("White outlines are the body, purple ones the outer layer. Cmd+Z undoes.")}
      </p>
    </div>
  );
}
