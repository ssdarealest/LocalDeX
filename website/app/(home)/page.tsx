import Link from 'next/link';
import { ArrowRight, ArrowUpRight, Download } from 'lucide-react';
import { LocalDeXMark } from '@/components/brand-mark';
import { apkUrl, releasesUrl, repoUrl } from '@/lib/shared';
import { DesktopPreview } from './desktop-preview';
import { Diagram } from './diagram';
import styles from './home.module.css';

const features = [
  {
    diagram: 'trackpad',
    title: 'Use the screen as a trackpad',
    copy: 'Glide one finger to move the pointer. Scroll with two, or tap with both to right-click. Switch to direct touch from the floating toolbar.',
    href: '/docs/viewer-and-controls',
    link: 'All input controls',
  },
  {
    diagram: 'fold',
    title: 'A desktop above the hinge',
    copy: 'On a Galaxy Z Fold in tabletop mode, your apps sit above the hinge. The lower half becomes a trackpad, leaving the desktop in view.',
    href: '/docs/foldables-and-quick-settings',
    link: 'Foldable layouts',
  },
  {
    diagram: 'profiles',
    title: 'Fit more on the desktop',
    copy: 'Start at 1080p or match the shape of your display. Lower the DPI to see more content, or raise it for larger text.',
    href: '/docs/display-profiles',
    link: 'Display profiles',
  },
] as const;

export default function HomePage() {
  return (
    <>
      <section className={styles.hero} aria-labelledby="home-title">
        <div className={styles.intro}>
          <h1 id="home-title">Samsung DeX on<br />your own screen.</h1>
          <p>
            LocalDeX runs the DeX desktop on your Galaxy phone or tablet.
            Open apps side by side without a separate monitor, a computer or root access.
          </p>
          <div className={styles.actions}>
            <a className={styles.download} href={apkUrl}>
              <Download size={16} aria-hidden /> Download APK
            </a>
            <Link href="/docs/setup-pairing">Setup guide <ArrowRight size={16} aria-hidden /></Link>
          </div>
          <div className={styles.requirements}>
            <span>DeX-capable Galaxy · Android 11+ · Wi-Fi</span>
            <Link href="/docs/installation">Check compatibility <ArrowRight size={14} aria-hidden /></Link>
          </div>
        </div>
        <DesktopPreview />
      </section>

      <section aria-label="Using LocalDeX" className={styles.features}>
        {features.map(({ diagram, title, copy, href, link }) => (
          <article key={diagram}>
            <Diagram kind={diagram} />
            <h2>{title}</h2>
            <p>{copy}</p>
            <Link href={href}>{link} <ArrowRight size={15} aria-hidden /></Link>
          </article>
        ))}
      </section>

      <section className={styles.start} aria-labelledby="start-title">
        <div>
          <h2 id="start-title">Your first session</h2>
          <p>LocalDeX uses Android’s Wireless debugging to create a virtual display on your Galaxy. The desktop stream stays on the device.</p>
          <Link href="/docs/technical">How it works <ArrowRight size={15} aria-hidden /></Link>
        </div>
        <ol>
          <li>
            <Link href="/docs/installation">Install LocalDeX <ArrowUpRight size={16} aria-hidden /></Link>
            <p>Open the APK on your Galaxy and connect to Wi-Fi. Allow notifications so you can enter the pairing code without leaving Settings.</p>
          </li>
          <li>
            <Link href="/docs/setup-pairing">Pair with Wireless debugging <ArrowUpRight size={16} aria-hidden /></Link>
            <p>In Developer options, open Wireless debugging and select <strong>Pair device with pairing code</strong>. Enter the six digits in the LocalDeX notification while the code is still visible.</p>
          </li>
          <li>
            <Link href="/docs/viewer-and-controls">Start DeX <ArrowUpRight size={16} aria-hidden /></Link>
            <p>Choose a display profile and tap <strong>Start DeX</strong>. If pairing stalls, follow the <Link href="/docs/troubleshooting">troubleshooting guide</Link>.</p>
          </li>
        </ol>
      </section>

      <footer className={styles.footer}>
        <span><LocalDeXMark /> LocalDeX · GPL-3.0</span>
        <nav aria-label="Project links">
          <Link href="/docs">Docs</Link>
          <a href={releasesUrl}>Releases</a>
          <a href={repoUrl}>GitHub <ArrowUpRight size={14} aria-hidden /></a>
          <a href="/llms.txt">llms.txt</a>
          <a href="/llms-full.txt">llms-full.txt</a>
        </nav>
      </footer>
    </>
  );
}
