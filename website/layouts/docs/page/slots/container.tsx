'use client';

import type { ComponentProps } from 'react';
import { useDocsPage } from './..';
import { cn } from '../../../../lib/cn';

export function Container(props: ComponentProps<'article'>) {
  const { full } = useDocsPage();

  return (
    <main className="grid min-w-0 grid-cols-1 [grid-area:main] justify-items-center" data-layout-main="">
      <article
        data-layout-content=""
        data-full={full}
        {...props}
        id="nd-page"
        className={cn(
          'flex flex-col min-w-0 w-full max-w-[840px] px-5 pt-5 pb-12 gap-6 md:px-8 xl:px-11 md:pt-7',
          full && 'max-w-[1168px]',
          props.className,
        )}
      >
        {props.children}
      </article>
    </main>
  );
}
