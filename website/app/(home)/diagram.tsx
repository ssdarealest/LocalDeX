import type { CSSProperties } from 'react';

function CursorPath() {
  return (
    <>
      <path d="M40 155C160 155 157 53 267 58" strokeDasharray="3 5" />
      {[0, 1, 2, 3, 4].map((i) => (
        <g key={i} transform={`translate(${71 + i * 38} ${[153, 142, 117, 87, 67][i]})`} opacity={.16 + i * .12}>
          <path d="M0 0l4 28 6-6 5 10 5-3-5-10 9-1Z" fill="var(--paper)" />
        </g>
      ))}
      <path d="M269 18V200M0 58H420" strokeDasharray="2 5" opacity=".5" />
      <circle cx="269" cy="58" r="30" opacity=".45" />
      <circle cx="269" cy="58" r="48" opacity=".2" />
      <path d="M269 58l9 68 15-16 13 26 12-6-13-26 23-2Z" fill="currentColor" stroke="var(--ink)" strokeWidth="1.5" />
    </>
  );
}

function Fold() {
  return (
    <g strokeLinejoin="round">
      <path d="M68 124 245 87 355 139 176 188Z" fill="currentColor" fillOpacity=".07" />
      <path d="M68 124v6l108 64 179-49v-6M176 188v6" opacity=".6" />
      <path d="M68 124 245 87 270 16 101 42Z" fill="currentColor" fillOpacity=".11" />
      <path d="M75 118 241 83 263 21 105 46Z" opacity=".65" />
      <path d="M108 101 127 53 199 41 183 86Z" fill="currentColor" fillOpacity=".13" />
      <path d="M159 95 174 56 239 45 225 82Z" fill="var(--paper)" />
      <path d="M124 59 197 47M172 62 237 51M105 107 220 83" opacity=".7" />
      <path d="M109 127 240 98 313 134 180 169Z" strokeDasharray="4 3" />
      <ellipse cx="210" cy="131" rx="24" ry="11" fill="currentColor" fillOpacity=".3" />
      <ellipse cx="210" cy="131" rx="37" ry="17" opacity=".6" />
      <path d="M210 131V69" strokeDasharray="3 4" />
      <path d="M210 69l2 15 4-4 3 5 3-2-3-5h5Z" fill="currentColor" />
      <path d="M28 132 392 56" strokeDasharray="2 5" opacity=".6" />
    </g>
  );
}

function Profiles() {
  return (
    <>
      {[0, 1, 2, 3, 4].map(i => (
        <g key={i} transform={`translate(${68 + i * 9} ${30 + i * 16})`} opacity={.32 + i * .17}>
          <rect width={284 - i * 45} height={150 - i * 20} rx="3" fill="currentColor" fillOpacity=".06" />
          <path d={`M0 10H${284 - i * 45}`} />
          <path d="M6 5h2m3 0h2m3 0h2" strokeWidth="2" />
        </g>
      ))}
      <path d="M45 105H380M210 10V200" opacity=".5" strokeDasharray="2 5" />
      <path d="M227 106 330 50m-17-2 17 2-8 15" strokeWidth="2" />
      <path d="M68 18v6m0-3h284m0-3v6M364 30h6m-3 0v150m-3 0h6" opacity=".7" />
    </>
  );
}

const diagrams = {
  trackpad: { Drawing: CursorPath, color: '#449bf9' },
  fold: { Drawing: Fold, color: '#23b497' },
  profiles: { Drawing: Profiles, color: '#a17bf8' },
};

export function Diagram({ kind }: { kind: keyof typeof diagrams }) {
  const { Drawing, color } = diagrams[kind];
  return (
    <svg viewBox="0 0 420 210" fill="none" style={{ '--diagram': color } as CSSProperties} stroke="currentColor" aria-hidden>
      <defs>
        <pattern id={kind} patternUnits="userSpaceOnUse" width="7" height="7">
          <circle cx="3" cy="3" r=".7" fill="currentColor" stroke="none" />
        </pattern>
      </defs>
      <rect width="420" height="210" fill={`url(#${kind})`} stroke="none" opacity=".34" />
      <path d="M10 17v-7h7M403 10h7v7M10 193v7h7M403 200h7v-7" stroke="var(--ink)" opacity=".4" />
      <Drawing />
    </svg>
  );
}
