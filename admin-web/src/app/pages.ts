import { Component, inject, signal, OnInit } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService, User, errorMessage } from './auth';
interface SystemStatus {stage: string; database: string; serverTime: string; schemaVersion: string; modules: {key: string; name: string; status: string}[];}
@Component({
  imports: [DatePipe, RouterLink],
  template: `
    <div class="page-heading"><div><span class="eyebrow">KHÔNG GIAN VẬN HÀNH</span><h1>Tổng quan hệ thống</h1><p class="muted">Theo dõi nền tảng quản trị và tiến độ kết nối nghiệp vụ.</p></div>
      <button class="button-secondary" (click)="load()" [disabled]="loading()">{{loading() ? 'Đang cập nhật…' : 'Làm mới'}}</button></div>
    @if(error()) { <div class="error-message" role="alert">{{error()}}</div> }
    <section class="welcome-banner"><div><span class="eyebrow">NỀN TẢNG ĐÃ SẴN SÀNG</span><h2>Chào {{auth.user()?.displayName}}.</h2><p>Bắt đầu từ một nền tảng rõ ràng: tài khoản, quyền truy cập và dữ liệu được quản lý tập trung.</p></div><span class="banner-badge">{{status()?.stage === 'W1_ISSUANCE' ? 'W1' : 'W0'}}<span>QUẢN TRỊ HỆ THỐNG</span></span></section>
    <section class="status-grid" aria-label="Trạng thái hệ thống">
      <article class="status-card"><span class="card-kicker">MÁY CHỦ</span><strong>{{status() ? 'Đã kết nối' : loading() ? 'Đang kiểm tra' : 'Chưa kết nối'}}</strong><p>Backend Java / Spring Boot</p></article>
      <article class="status-card"><span class="card-kicker">CƠ SỞ DỮ LIỆU</span><strong>{{status()?.database === 'CONNECTED' ? 'Sẵn sàng' : 'Chưa xác nhận'}}</strong><p>MySQL · Schema {{status()?.schemaVersion ?? '—'}}</p></article>
      <article class="status-card"><span class="card-kicker">QUYỀN TRUY CẬP</span><strong>{{auth.user()?.roles?.join(', ')}}</strong><p>Phiên đăng nhập của bạn</p></article>
    </section>
    <div class="overview-columns"><section class="panel"><div class="panel-heading"><h2>Các phân hệ</h2><span class="pill">Trạng thái triển khai</span></div>
      @if(status(); as system) { @for(module of system.modules; track module.key) { <div class="module-row"><div class="module-symbol">{{module.key === 'identity' ? '◎' : '▤'}}</div><div><h3>{{module.name}}</h3><p>{{module.status === 'READY' ? 'Có thể sử dụng trong bản hiện tại' : 'Được bổ sung ở các bước nghiệp vụ tiếp theo'}}</p></div><span class="badge" [class.badge-ready]="module.status === 'READY'">{{module.status === 'READY' ? 'Sẵn sàng' : 'Chưa triển khai'}}</span></div> } }
      @else { <p class="empty-state">{{loading() ? 'Đang tải trạng thái từ máy chủ…' : 'Chưa có trạng thái. Kiểm tra kết nối và thử lại.'}}</p> }
    </section><section class="panel next-step"><span class="eyebrow">BƯỚC TIẾP THEO</span><h2>Theo dõi<br>thẻ đã phát hành</h2><p>Phát hành tại JavaFX rồi kiểm tra phiếu, hồ sơ và trạng thái xác nhận trong danh sách thẻ.</p><a class="text-link" routerLink="/cards">Mở danh sách thẻ</a><div class="notice"><strong>Dữ liệu phát hành từ quầy</strong><p>Registry đã kết nối luồng phát hành. Ví, vé và giao dịch tài chính chưa tích hợp.</p></div></section></div>
    @if(status(); as system) { <p class="update-time">Cập nhật từ máy chủ: {{system.serverTime | date:'dd/MM/yyyy HH:mm:ss':'+0700'}} (UTC+7)</p> }
  `
})
export class OverviewComponent implements OnInit {
  readonly auth = inject(AuthService); private readonly http = inject(HttpClient);
  readonly status = signal<SystemStatus | null>(null); readonly loading = signal(false); readonly error = signal('');
  ngOnInit(): void { void this.load(); }
  async load(): Promise<void> {
    if(this.loading()) return;
    this.loading.set(true); this.error.set(''); this.status.set(null);
    try { this.status.set(await firstValueFrom(this.http.get<SystemStatus>('/api/v1/system/status'))); }
    catch(e) { this.error.set(errorMessage(e)); }
    finally { this.loading.set(false); }
  }
}
@Component({
  template: `<div class="page-heading"><div><span class="eyebrow">KẾ HOẠCH THỰC HIỆN</span><h1>Lộ trình triển khai</h1><p class="muted">Nền tảng quản trị đi cùng nghiệp vụ Java Card.</p></div></div>
    <section class="panel roadmap"><article><span class="step-label">W0 · NỀN ĐÃ CÓ</span><h2>Nền backend và website</h2><p>Java, Angular, MySQL; đăng nhập, CSRF, phân quyền và migration database.</p></article><article><span class="step-label">W1 · ĐANG TRIỂN KHAI</span><h2>Phát hành và quan sát</h2><p>Đã có phát hành một lần, journal, xác nhận HTTP và danh sách/chi tiết thẻ. Ví, vé và lịch sử tài chính sẽ bổ sung tiếp.</p></article><article><span class="step-label">W2</span><h2>Quản trị và phục hồi</h2><p>Phiếu xử lý, thiết bị, báo cáo, audit và đối chiếu giao dịch chưa rõ kết quả.</p></article><article><span class="step-label">W3</span><h2>Bảo vệ dữ liệu và chứng cứ</h2><p>Kết hợp giai đoạn AES và chữ ký; backend xác minh biên nhận từ thẻ.</p></article></section>`
})
export class RoadmapComponent { }
@Component({
  template: `<div class="page-heading"><div><span class="eyebrow">QUẢN TRỊ TRUY CẬP</span><h1>Tài khoản hệ thống</h1><p class="muted">Danh sách chỉ đọc. Chức năng cấp và thay đổi quyền sẽ bổ sung ở W2.</p></div><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div>
    @if(error()) { <p class="error-message" role="alert">{{error()}}</p> }
    <section class="panel table-panel"><div class="table-scroll"><table><thead><tr><th>Tên đăng nhập</th><th>Họ tên</th><th>Vai trò</th><th>Trạng thái</th></tr></thead><tbody>
      @for(user of users(); track user.id) { <tr><td><strong>{{user.username}}</strong></td><td>{{user.displayName}}</td><td>{{user.roles.join(', ')}}</td><td><span class="badge" [class.badge-ready]="user.enabled">{{user.enabled ? 'Hoạt động' : 'Đã ngưng'}}</span></td></tr> }
      @empty { <tr><td colspan="4" class="empty-state">{{loading() ? 'Đang tải tài khoản…' : error() ? 'Không tải được tài khoản.' : 'Chưa có tài khoản.'}}</td></tr> }
    </tbody></table></div><div class="pagination"><span>Tổng {{total()}} tài khoản · Trang {{page()+1}}</span><div><button class="button-secondary" [disabled]="loading() || page() === 0" (click)="move(-1)">Trước</button><button class="button-secondary" [disabled]="loading() || (page()+1)*20 >= total()" (click)="move(1)">Sau</button></div></div></section>`
})
export class UsersComponent implements OnInit {
  private readonly http = inject(HttpClient);
  readonly users = signal<User[]>([]); readonly page = signal(0); readonly total = signal(0);
  readonly loading = signal(false); readonly error = signal('');
  ngOnInit(): void { void this.load(); }
  move(delta: number): void { this.page.update(v=>v+delta); void this.load(); }
  async load(): Promise<void> {
    if(this.loading()) return;
    this.loading.set(true); this.error.set(''); this.users.set([]);
    try { const result=await firstValueFrom(this.http.get<{items: User[]; total: number}>(`/api/v1/admin/users?page=${this.page()}&size=20`)); this.users.set(result.items); this.total.set(result.total); }
    catch(e) { this.error.set(errorMessage(e)); }
    finally { this.loading.set(false); }
  }
}
