import styles from './docs.module.css';
import { source } from '@/lib/source';
import { DocsLayout } from '@/layouts/docs';
import { baseOptions } from '@/lib/layout.shared';

export default function Layout({ children }: LayoutProps<'/docs'>) {
  return (
    <DocsLayout
      tree={source.getPageTree()}
      containerProps={{ className: styles.frame }}
      {...baseOptions()}
      sidebar={{
        footer: (
          <div className="flex items-center justify-between text-xs font-mono text-fd-muted-foreground">
            <span>GPL-3.0</span>
            <a href="/llms.txt" className="hover:text-fd-foreground transition-colors">
              llms.txt
            </a>
          </div>
        ),
      }}
    >
      {children}
    </DocsLayout>
  );
}
