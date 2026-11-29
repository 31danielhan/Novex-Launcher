/** Skin image helpers shared by the Skins page and the editor. */

export const dataUrl = (png: string) => `data:image/png;base64,${png}`;

export function loadImage(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error("Couldn't read that skin."));
    img.src = src;
  });
}

/**
 * A skin as 64x64 pixels. Old 64x32 skins get the modern layout: their one arm and leg are
 * copied, mirrored, to the left side, as the game does.
 */
export async function toPixels(png: string): Promise<ImageData> {
  const img = await loadImage(dataUrl(png));
  const c = document.createElement("canvas");
  c.width = c.height = 64;
  const g = c.getContext("2d", { willReadFrequently: true })!;
  g.imageSmoothingEnabled = false;
  g.drawImage(img, 0, 0);
  if (img.height === 32) {
    // Mirror each face of a 4x12x4 limb from (sx, 16) to (dx, 48).
    const limb = (sx: number, dx: number) => {
      const faces: [number, number, number, number][] = [
        // top, bottom, right, front, left, back: [x, y, w, h] relative to the limb's origin.
        [4, 0, 4, 4],
        [8, 0, 4, 4],
        [0, 4, 4, 12],
        [4, 4, 4, 12],
        [8, 4, 4, 12],
        [12, 4, 4, 12],
      ];
      // Sides swap places when mirrored: right <-> left.
      const target = (i: number) => (i === 2 ? 4 : i === 4 ? 2 : i);
      faces.forEach((f, i) => {
        const t = faces[target(i)];
        g.save();
        g.translate(dx + t[0] + t[2], 48 + t[1]);
        g.scale(-1, 1);
        g.drawImage(img, sx + f[0], 16 + f[1], f[2], f[3], 0, 0, f[2], f[3]);
        g.restore();
      });
    };
    limb(0, 16); // leg
    limb(40, 32); // arm
  }
  return g.getImageData(0, 0, 64, 64);
}

export function toPng(pixels: ImageData): string {
  const c = document.createElement("canvas");
  c.width = c.height = 64;
  c.getContext("2d")!.putImageData(pixels, 0, 0);
  return c.toDataURL("image/png").split(",")[1];
}

/** A flat front view of the whole skin, for thumbnails: 16 pixels wide, 32 tall. */
export async function frontView(png: string, slim: boolean): Promise<string> {
  const img = await loadImage(dataUrl(png));
  const c = document.createElement("canvas");
  c.width = 16;
  c.height = 32;
  const g = c.getContext("2d")!;
  g.imageSmoothingEnabled = false;
  const modern = img.height === 64;
  const arm = slim ? 3 : 4;
  const part = (sx: number, sy: number, w: number, h: number, dx: number, dy: number) =>
    g.drawImage(img, sx, sy, w, h, dx, dy, w, h);
  part(8, 8, 8, 8, 4, 0); // head
  part(20, 20, 8, 12, 4, 8); // body
  part(44, 20, arm, 12, 4 - arm, 8); // right arm
  part(4, 20, 4, 12, 4, 20); // right leg
  if (modern) {
    part(36, 52, arm, 12, 12, 8); // left arm
    part(20, 52, 4, 12, 8, 20); // left leg
    part(20, 36, 8, 12, 4, 8); // jacket
    part(44, 36, arm, 12, 4 - arm, 8);
    part(52, 52, arm, 12, 12, 8);
    part(4, 36, 4, 12, 4, 20); // trousers
    part(4, 52, 4, 12, 8, 20);
  } else {
    part(44, 20, arm, 12, 12, 8);
    part(4, 20, 4, 12, 8, 20);
  }
  part(40, 8, 8, 8, 4, 0); // hat
  return c.toDataURL();
}

/** A plain starting skin for the editor: each body part filled with one colour, no outer layer. */
export function blankSkin(): string {
  const c = document.createElement("canvas");
  c.width = c.height = 64;
  const g = c.getContext("2d")!;
  // [u, v, w, h, d, colour]
  const parts: [number, number, number, number, number, string][] = [
    [0, 0, 8, 8, 8, "#c9a27e"], // head
    [16, 16, 8, 12, 4, "#4f7cac"], // body
    [40, 16, 4, 12, 4, "#c9a27e"], // right arm
    [32, 48, 4, 12, 4, "#c9a27e"], // left arm
    [0, 16, 4, 12, 4, "#3b3f58"], // right leg
    [16, 48, 4, 12, 4, "#3b3f58"], // left leg
  ];
  for (const [u, v, w, h, d, colour] of parts) {
    g.fillStyle = colour;
    g.fillRect(u + d, v, w * 2, d); // top and bottom
    g.fillRect(u, v + d, d * 2 + w * 2, h); // the four sides
  }
  return c.toDataURL("image/png").split(",")[1];
}
