import { Injectable } from '@angular/core';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

@Injectable()
export class AppPageTitleStrategy extends TitleStrategy {
  override updateTitle(routerState: RouterStateSnapshot): void {
    const pageTitle = this.buildTitle(routerState);
    const siteTitle = 'Tech Events in Calgary';
    document.title = pageTitle ? `${pageTitle} | ${siteTitle}` : siteTitle;
  }
}
