import { useState, type ReactNode } from "react";

export function RemoteIcon({ url, size, lazy, fallback }: {
  url: string;
  size: number;
  lazy?: boolean;
  fallback: ReactNode;
}) {
  const [loaded, setLoaded] = useState(false);
  return (
    <span className="relative block shrink-0 overflow-hidden rounded-lg" style={{ width: size, height: size }}>
      {!loaded && fallback}
      <img
        src={url}
        alt=""
        width={size}
        height={size}
        loading={lazy ? "lazy" : "eager"}
        decoding="async"
        onLoad={() => setLoaded(true)}
        onError={() => setLoaded(false)}
        className={`absolute inset-0 bg-raised object-cover ${loaded ? "" : "opacity-0"}`}
      />
    </span>
  );
}
