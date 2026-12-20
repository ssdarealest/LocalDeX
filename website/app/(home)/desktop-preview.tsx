'use client';

import { useRef, useState } from 'react';
import { Columns2, RotateCcw } from 'lucide-react';
import { Files, Notes, Taskbar } from './screen';
import styles from './preview.module.css';

const apps = { files: Files, notes: Notes };
type App = keyof typeof apps;
type Point = { x: number; y: number };

// Percentage coordinates keep the window positions stable across device rotations.
const initial = { files: { x: 9, y: 10 }, notes: { x: 53, y: 23 } };
const tiled = { files: { x: 3, y: 16 }, notes: { x: 56, y: 16 } };
const widths = { files: 51, notes: 41 };
const clamp = (value: number, end: number) => Math.max(0, Math.min(value, end));
const steps: Record<string, Point> = {
  ArrowLeft: { x: -3, y: 0 }, ArrowRight: { x: 3, y: 0 },
  ArrowUp: { x: 0, y: -3 }, ArrowDown: { x: 0, y: 3 },
};

export function DesktopPreview() {
  const [positions, setPositions] = useState(initial);
  const [front, setFront] = useState<App>('notes');
  const drag = useRef<{ id: number; offset: Point; bounds: DOMRect } | null>(null);

  function move(app: App, x: number, y: number) {
    setPositions((current) => ({
      ...current,
      [app]: { x: clamp(x, 100 - widths[app]), y: clamp(y, 32) },
    }));
  }

  return (
    <figure className={styles.figure} aria-label="Interactive illustration of Samsung DeX on a phone">
      <div className={styles.stage}>
        <div className={styles.device}>
          <div className={styles.screen}>
            <div className={styles.desktop}>
              {(Object.keys(apps) as App[]).map((app) => {
                const Content = apps[app];
                const { x, y } = positions[app];
                const label = app === 'files' ? 'My Files' : 'Samsung Notes';
                return (
                  <button
                    key={app}
                    type="button"
                    className={styles.window}
                    aria-label={`${label} window. Press to bring forward or use arrow keys to move.`}
                    style={{ width: widths[app] + '%', left: x + '%', top: y + '%', zIndex: front === app ? 2 : 1 }}
                    onClick={() => setFront(app)}
                    onKeyDown={(event) => {
                      const step = steps[event.key];
                      if (!step) return;
                      event.preventDefault();
                      setFront(app);
                      move(app, x + step.x, y + step.y);
                    }}
                    onPointerDown={(event) => {
                      if (event.button !== 0 || drag.current) return;
                      const el = event.currentTarget;
                      const bounds = el.parentElement!.getBoundingClientRect();
                      el.setPointerCapture(event.pointerId);
                      drag.current = {
                        id: event.pointerId, bounds,
                        offset: { x: event.clientX - x * bounds.width / 100, y: event.clientY - y * bounds.height / 100 },
                      };
                      setFront(app);
                    }}
                    onPointerMove={(event) => {
                      if (drag.current?.id !== event.pointerId) return;
                      const { offset, bounds } = drag.current;
                      move(app, (event.clientX - offset.x) * 100 / bounds.width, (event.clientY - offset.y) * 100 / bounds.height);
                    }}
                    onLostPointerCapture={() => { drag.current = null; }}
                  >
                    <Content />
                  </button>
                );
              })}
            </div>
            <Taskbar />
          </div>
        </div>
      </div>
      <figcaption className={styles.controls}>
        <span>Interactive preview · Drag the windows</span>
        <button type="button" onClick={() => setPositions(tiled)}><Columns2 /> Side by side</button>
        <button type="button" onClick={() => { setFront('notes'); setPositions(initial); }}><RotateCcw /> Reset</button>
      </figcaption>
    </figure>
  );
}
