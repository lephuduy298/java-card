import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService, errorMessage } from './auth';
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  styleUrl: './shell.css',
  template: `
    <div class="app-layout">
      <aside class="sidebar">
        <a class="brand" [routerLink]="auth.home()"><span class="brand-symbol">T</span><span>TRANSIT<br><small>ADMINISTRATION</small></span></a>
        <nav aria-label="Điều hướng chính">
          <a routerLink="/overview" routerLinkActive="active"><svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></svg><span>Tổng quan</span></a>
          <a routerLink="/cards" routerLinkActive="active"><svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 10h18M7 15h4"/></svg><span>{{auth.hasRole('ADMIN')?'Danh sách thẻ':'Chi tiết thẻ'}}</span></a>
          @if(auth.hasRole('ADMIN')){
          <a routerLink="/catalog" routerLinkActive="active"><svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M4 5h16a1 1 0 0 1 1 1v3a3 3 0 0 0 0 6v3a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-3a3 3 0 0 0 0-6V6a1 1 0 0 1 1-1Z"/><path d="M15 5v2m0 4v2m0 4v2"/></svg><span>Danh mục vé và tuyến</span></a>
          }
          <a routerLink="/transactions" routerLinkActive="active"><svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M4 7h16m-4-4 4 4-4 4M20 17H4m4-4-4 4 4 4"/></svg><span>Giao dịch</span></a>
          @if(auth.hasRole('ADMIN')){
          <a routerLink="/reports" routerLinkActive="active"><svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M4 3v17h17M8 16v-5m5 5V7m5 9V4"/></svg><span>Báo cáo</span></a>
          <a routerLink="/users" routerLinkActive="active"><svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false"><circle cx="9" cy="8" r="3"/><path d="M3 20v-2a6 6 0 0 1 12 0v2M16 5a3 3 0 0 1 0 6m3 9v-2a6 6 0 0 0-2-4.5"/></svg><span>Tài khoản</span></a>
          }
        </nav>
      </aside>
      <div class="workspace">
        <header class="topbar"><span>Quản trị hệ thống <span class="topbar-separator">/</span> <strong>Thẻ giao thông</strong></span>
          <div class="account"><span class="avatar">{{auth.user()?.displayName?.charAt(0)}}</span><span>{{auth.user()?.displayName}}<small>{{auth.user()?.roles?.join(' · ')}}</small></span>
            <button class="button-quiet" (click)="logout()" [disabled]="busy()">Đăng xuất</button></div>
        </header>
        <main class="page-content">@if(error()) { <p role="alert" class="error-message">{{error()}}</p> }<router-outlet /></main>
        <footer class="workspace-footer">Transit <span>Quản trị thẻ giao thông</span></footer>
      </div>
    </div>`
})
export class ShellComponent {
  readonly auth = inject(AuthService); private readonly router = inject(Router);
  readonly busy = signal(false); readonly error = signal('');
  async logout(): Promise<void> {
    this.busy.set(true); this.error.set('');
    try { await this.auth.logout(); await this.router.navigateByUrl('/login'); }
    catch (e) { this.error.set(errorMessage(e)); }
    finally { this.busy.set(false); }
  }
}
