import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService, errorMessage } from './auth';
@Component({
  imports: [FormsModule,RouterLink],
  template: `
    <main class="login-layout">
      <section class="login-story">
        <a class="brand brand-light" href="/"> <span class="brand-symbol">T</span> TRANSIT ADMIN</a>
        <div class="story-body"><span class="eyebrow">HỆ THỐNG QUẢN TRỊ THẺ GIAO THÔNG</span>
          <h1>Mỗi hành trình.<br>Một kết nối.</h1>
          <p>Không gian làm việc dành cho đội ngũ vận hành thẻ xe buýt và tàu điện.</p>
          <div class="transit-map" aria-hidden="true"><i></i><i></i><i></i><i></i><span>B01</span><span>M01</span></div>
        </div>
        <p class="story-footer">Java Card · JavaFX · Quản trị tập trung</p>
      </section>
      <section class="login-panel"><div class="login-card">
        <span class="pill">Cổng tài khoản Transit</span><h2>Chào mừng trở lại</h2>
        <p class="muted">Đăng nhập bằng tài khoản được cấp.</p>
        <form (ngSubmit)="submit()" #form="ngForm">
          <label for="username">Tên đăng nhập</label>
          <input id="username" name="username" [(ngModel)]="username" required maxlength="64" autocomplete="username" placeholder="Tên đăng nhập của bạn" [disabled]="busy()">
          <label for="password">Mật khẩu</label>
          <input id="password" name="password" type="password" [(ngModel)]="password" required maxlength="72" autocomplete="current-password" placeholder="Nhập mật khẩu" [disabled]="busy()">
          @if (error()) { <p class="error-message" role="alert">{{error()}}</p> }
          <button class="button-primary login-submit" type="submit" [disabled]="busy() || form.invalid">{{busy() ? 'Đang đăng nhập…' : 'Đăng nhập'}}</button>
        </form>
        <p><a class="text-link" routerLink="/activate">Kích hoạt tài khoản</a> · <a class="text-link" routerLink="/activate" [queryParams]="{purpose:'RESET'}">Có mã khôi phục mật khẩu</a></p><p class="login-help">Cần quyền truy cập? Liên hệ quản trị viên của bạn.</p>
        <div class="security-note"><strong>Thông tin tài khoản</strong><p>Mật khẩu quản trị khác với PIN của thẻ. Không nhập PIN thẻ tại website này.</p></div>
      </div><p class="login-footnote">Transit Admin · Quản trị thẻ giao thông</p></section>
    </main>`
})
export class LoginComponent {
  private readonly auth = inject(AuthService); private readonly router = inject(Router);
  username = ''; password = ''; readonly busy = signal(false); readonly error = signal('');
  async submit(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true); this.error.set('');
    try { await this.auth.login(this.username, this.password); await this.router.navigateByUrl(this.auth.home()); }
    catch (error) { this.error.set(errorMessage(error)); }
    finally { this.password = ''; this.busy.set(false); }
  }
}
