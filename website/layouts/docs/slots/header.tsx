'use client';

import type { ComponentProps } from 'react';
import { SidebarIcon } from 'lucide-react';
import { LinkItem } from 'fumadocs-ui/layouts/shared';
import { useDocsLayout } from '../client';
import { SidebarCollapseTrigger, useSidebar } from '../../../components/docs-sidebar/base';
import { buttonVariants } from '../../../components/ui/button';
import { cn } from '../../../lib/cn';

const iconButton = buttonVariants({ variant: 'ghost', size: 'icon-sm' });

export function Header({ className, ...props }: ComponentProps<'header'>) {
  const { navItems, slots, sidebarEnabled, sidebarCollapsible, props: { nav } } = useDocsLayout();
  const { collapsed } = useSidebar();

  if (nav?.component) return nav.component;
  return (
    <header
      id="nd-subnav"
      className={cn(
        '[grid-area:header] sticky top-(--fd-docs-row-1) z-30 flex items-center border-b bg-fd-background/95 backdrop-blur-lg h-(--fd-header-height) px-4 md:px-6',
        className,
      )}
      {...props}
    >
      {slots.navTitle && <slots.navTitle className="inline-flex items-center" />}
      {nav?.children}
      <nav aria-label="Main" className="hidden md:flex items-center gap-2 px-6 text-sm">
        {navItems.map((item, i) => (
          (item.type === 'main' || item.type === undefined) && (
            <LinkItem
              key={i}
              item={item}
              className="p-2 text-fd-muted-foreground transition-colors hover:text-fd-foreground data-[active=true]:text-fd-primary data-[active=true]:has-[~_a[data-active=true]]:text-fd-muted-foreground"
            >
              {item.text}
            </LinkItem>
          )
        ))}
      </nav>
      <div className="ms-auto flex items-center gap-1.5">
        {slots.searchTrigger && (
          <>
            <slots.searchTrigger.full hideIfDisabled className="w-60 rounded-[2px] max-lg:hidden" />
            <slots.searchTrigger.sm hideIfDisabled className="lg:hidden" />
          </>
        )}
        {slots.themeSwitch && <slots.themeSwitch className="max-md:hidden" />}
        {navItems.map((item, i) => item.type === 'icon' && (
          <LinkItem key={i} item={item} aria-label={item.label} className={cn(iconButton, 'max-md:hidden')}>
            {item.icon}
          </LinkItem>
        ))}
        {sidebarEnabled && (
          <>
            {sidebarCollapsible && (
              <SidebarCollapseTrigger
                className={cn(iconButton, 'max-md:hidden')}
                aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
              >
                <SidebarIcon />
              </SidebarCollapseTrigger>
            )}
            <slots.sidebar.trigger className={cn(iconButton, 'md:hidden')}>
              <SidebarIcon />
            </slots.sidebar.trigger>
          </>
        )}
      </div>
    </header>
  );
}
