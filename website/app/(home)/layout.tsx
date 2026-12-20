import { HomeLayout } from '@/layouts/home';
import { baseOptions } from '@/lib/layout.shared';
import styles from './home.module.css';

export default function Layout({ children }: LayoutProps<'/'>) {
  return (
    <HomeLayout {...baseOptions()} className={styles.frame}>
      {children}
    </HomeLayout>
  );
}
