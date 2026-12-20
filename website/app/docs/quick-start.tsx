import Link from 'next/link';
import { ArrowUpRight } from 'lucide-react';
import styles from './docs.module.css';

function Install() {
  return (
    <>
      <rect x="57" y="13" width="52" height="89" rx="7" />
      <path d="M76 18h14M78 96h10M68 71v7h30v-7" />
      <path d="M83 32v31m-12-12 12 12 12-12" strokeWidth="2.5" />
      <path d="M45 30v54m76-54v54" opacity=".5" strokeDasharray="2 4" />
    </>
  );
}

function Pair() {
  return (
    <>
      <rect x="39" y="43" width="88" height="29" rx="4" fill="currentColor" fillOpacity=".09" />
      {[53, 65, 77, 89, 101, 113].map((x) => <circle key={x} cx={x} cy="58" r="2.4" fill="currentColor" />)}
      <path d="M72 31q11-10 22 0M65 24q18-17 36 0" strokeWidth="2" />
      <path d="M54 80v9h58v-9M83 89v12" opacity=".6" />
    </>
  );
}

function Desktop() {
  return (
    <>
      <rect x="21" y="26" width="124" height="64" rx="7" />
      <path d="M22 80h122M69 85h6m4 0h8m4 0h6" />
      <path d="M41 36h49v31H41zM41 42h49" />
      <path d="M76 46h48v28H76z" fill="var(--color-fd-background)" />
      <path d="M76 52h48M103 58l2 10 2-4 4-1Z" />
      <circle cx="28" cy="58" r="1.5" />
    </>
  );
}

const steps = [
  { label: 'Install', href: '/docs/installation', Drawing: Install },
  { label: 'Pair', href: '/docs/setup-pairing', Drawing: Pair },
  { label: 'Start DeX', href: '/docs/viewer-and-controls', Drawing: Desktop },
];

export function QuickStart() {
  return (
    <nav className={styles.quick} aria-label="Your first session">
      {steps.map(({ label, href, Drawing }, index) => (
        <Link key={href} href={href}>
          <svg viewBox="0 0 166 116" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinejoin="round" aria-hidden>
            <Drawing />
          </svg>
          <span><small>0{index + 1}</small>{label}<ArrowUpRight size={15} aria-hidden /></span>
        </Link>
      ))}
    </nav>
  );
}
