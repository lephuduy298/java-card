import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService, errorMessage } from './auth';
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  template: `
    <div class="app-layout">
      <aside class="sidebar">
        <a class="brand" routerLink="/overview"><span class="brand-symbol">T</span><span>TRANSIT<br><small>ADMINISTRATION</small></span></a>
        <span class="nav-caption">KHÔNG GIAN LÀM VIỆC</span>
        <nav aria-label="Điều hướng chính">
          <a routerLink="/overview" routerLinkActive="active"><span class="nav-icon">◫</span>Tổng quan</a>
          <a routerLink="/cards" routerLinkActive="active"><span class="nav-icon">▤</span>Danh sách thẻ</a>
          <a routerLink="/catalog" routerLinkActive="active">Danh mục vé và tuyến</a>
          <a routerLink="/transactions" routerLinkActive="active">Giao dịch</a>
          <a routerLink="/reports" routerLinkActive="active">Báo cáo</a>
          <a routerLink="/reconciliation" routerLinkActive="active">Đối chiếu</a>
          <a routerLink="/audit-logs" routerLinkActive="active">Nhật ký kiểm toán</a>
          @if(auth.hasRole('ADMIN')) {<a routerLink="/devices" routerLinkActive="active">Thiết bị</a>}
          @if(auth.hasRole('ADMIN')) { <a routerLink="/users" routerLinkActive="active"><span class="nav-icon">◎</span>Tài khoản</a> }
          <a routerLink="/roadmap" routerLinkActive="active"><span class="nav-icon">≡</span>Lộ trình triển khai</a>
        </nav>

        <div class="sidebar-bottom"><span class="environment-tag">Môi trường cục bộ</span><p>Thẻ quyết định số dư và vé.<br>Website theo dõi dữ liệu đã đồng bộ.</p></div>
      </aside>
      <div class="workspace">
        <header class="topbar"><span>Quản trị hệ thống <span class="topbar-separator">/</span> <strong>Thẻ giao thông</strong></span>
          <div class="account"><span class="avatar">{{auth.user()?.displayName?.charAt(0)}}</span><span>{{auth.user()?.displayName}}<small>{{auth.user()?.roles?.join(' · ')}}</small></span>
            <button class="button-quiet" (click)="logout()" [disabled]="busy()">Đăng xuất</button></div>
        </header>
        <main class="page-content">@if(error()) { <p role="alert" class="error-message">{{error()}}</p> }<router-outlet /></main>
        <footer class="workspace-footer">Transit Admin <span>W2 · Ví, vé và quản trị</span></footer>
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
