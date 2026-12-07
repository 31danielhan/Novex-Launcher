import { useLayoutEffect, useRef, type ReactNode } from "react";

/** Clip a single rounded surface to the active button, including when tabs have different widths. */
export function LiquidTabs({ value, className, children }: {
  value: string;
  className: string;
  children: ReactNode;
}) {
  const row = useRef<HTMLDivElement>(null);
  const pill = useRef<HTMLSpanElement>(null);
  const pointer = useRef(false);

  useLayoutEffect(() => {
    const container = row.current!;
    const indicator = pill.current!;
    const selected = container.querySelector<HTMLElement>('button[data-selected="true"]');

    const position = (animate: boolean) => {
      if (!selected) {
        delete container.dataset.liquidReady;
        return;
      }
      const { offsetLeft: left, offsetTop: top, offsetWidth: width, offsetHeight: height } = selected;
      const shape = `inset(${top}px ${container.clientWidth - left - width}px ${container.clientHeight - top - height}px ${left}px round 999px)`;
      if (indicator.style.clipPath !== shape) {
        indicator.dataset.moving = String(animate && container.dataset.liquidReady === "true");
        indicator.style.clipPath = shape;
      }
      container.dataset.liquidReady = "true";
    };

    position(pointer.current);
    pointer.current = false;
    const observer = new ResizeObserver(() => position(false));
    observer.observe(container);
    for (const button of container.querySelectorAll("button")) observer.observe(button);
    return () => observer.disconnect();
  }, [value]);

  return (
    <div
      ref={row}
      className={`liquid-tabs ${className}`}
      onClickCapture={(event) => {
        const button = (event.target as HTMLElement).closest("button");
        pointer.current = event.detail > 0 && button?.dataset.selected === "false";
      }}
    >
      <span ref={pill} className="liquid-tab-pill" aria-hidden />
      {children}
    </div>
  );
}
