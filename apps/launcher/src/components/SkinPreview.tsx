import { useEffect, useRef } from "react";
import { IdleAnimation, SkinViewer, WalkingAnimation } from "skinview3d";
import { dataUrl } from "../lib/skin";
import { cx } from "./ui";

/** A 3D player wearing the skin: drag to turn it, scroll to zoom. */
export function SkinPreview({
  png,
  slim,
  walking = false,
  className,
}: {
  png: string | null;
  slim: boolean;
  walking?: boolean;
  className?: string;
}) {
  const box = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  const viewer = useRef<SkinViewer | null>(null);

  useEffect(() => {
    if (!canvas.current || !box.current) return;
    const v = new SkinViewer({ canvas: canvas.current, width: 300, height: 400, pixelRatio: 1, renderPaused: document.hidden });
    v.fov = 40;
    v.zoom = 0.85;
    v.controls.enablePan = false;
    v.playerObject.rotation.y = -0.45;
    viewer.current = v;
    const fit = () => {
      const r = box.current?.getBoundingClientRect();
      if (r && r.width > 0 && r.height > 0) v.setSize(r.width, r.height);
    };
    fit();
    const syncVisibility = () => { v.renderPaused = document.hidden; };
    document.addEventListener("visibilitychange", syncVisibility);
    const watch = new ResizeObserver(fit);
    watch.observe(box.current);
    return () => {
      watch.disconnect();
      document.removeEventListener("visibilitychange", syncVisibility);
      v.dispose();
      viewer.current = null;
    };
  }, []);

  useEffect(() => {
    const v = viewer.current;
    if (!v) return;
    v.animation = walking ? new WalkingAnimation() : new IdleAnimation();
    if (v.animation instanceof WalkingAnimation) v.animation.speed = 0.6;
  }, [walking]);

  useEffect(() => {
    const v = viewer.current;
    if (!v) return;
    if (!png) {
      v.resetSkin();
      return;
    }
    v.loadSkin(dataUrl(png), { model: slim ? "slim" : "default" }).catch(() => {});
  }, [png, slim]);

  return (
    <div ref={box} className={cx("relative min-h-0 cursor-grab active:cursor-grabbing", className)}>
      <canvas ref={canvas} className="absolute inset-0 h-full w-full" />
    </div>
  );
}
