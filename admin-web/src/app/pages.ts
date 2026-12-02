import { Component, inject, signal, OnInit } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService, errorMessage } from './auth';
interface SystemStatus {stage: string; database: string; serverTime: string; schemaVersion: string; modules: {key: string; name: string; status: string}[];}
@Component({
  imports: [DatePipe, RouterLink],
  template: `
    <div class="page-heading"><div><span class="eyebrow">KHÔNG GIAN VẬN HÀNH</span><h1>Tổng quan hệ thống</h1><p class="muted">Theo dõi nền tảng quản trị và tiến độ kết nối nghiệp vụ.</p></div>
      <button class="button-secondary" (click)="load()" [disabled]="loading()">{{loading() ? 'Đang cập nhật…' : 'Làm mới'}}</button></div>
    @if(error()) { <div class="error-message" role="alert">{{error()}}</div> }
    <section class="welcome-banner"><div><span class="eyebrow">NỀN TẢNG ĐÃ SẴN SÀNG</span><h2>Chào {{auth.user()?.displayName}}.</h2><p>Bắt đầu từ một nền tảng rõ ràng: tài khoản, quyền truy cập và dữ liệu được quản lý tập trung.</p></div><span class="banner-badge">{{status()?.stage?.startsWith('W2') ? 'W2' : status()?.stage === 'W1_ISSUANCE' ? 'W1' : 'W0'}}<span>QUẢN TRỊ HỆ THỐNG</span></span></section>
    <section class="status-grid" aria-label="Trạng thái hệ thống">
      <article class="status-card"><span class="card-kicker">MÁY CHỦ</span><strong>{{status() ? 'Đã kết nối' : loading() ? 'Đang kiểm tra' : 'Chưa kết nối'}}</strong><p>Backend Java / Spring Boot</p></article>
      <article class="status-card"><span class="card-kicker">CƠ SỞ DỮ LIỆU</span><strong>{{status()?.database === 'CONNECTED' ? 'Sẵn sàng' : 'Chưa xác nhận'}}</strong><p>MySQL · Schema {{status()?.schemaVersion ?? '—'}}</p></article>
      <article class="status-card"><span class="card-kicker">QUYỀN TRUY CẬP</span><strong>{{auth.user()?.roles?.join(', ')}}</strong><p>Phiên đăng nhập của bạn</p></article>
    </section>
    <div class="overview-columns"><section class="panel"><div class="panel-heading"><h2>Các phân hệ</h2><span class="pill">Trạng thái triển khai</span></div>
      @if(status(); as system) { @for(module of system.modules; track module.key) { <div class="module-row"><div class="module-symbol">{{module.key === 'identity' ? '◎' : '▤'}}</div><div><h3>{{module.name}}</h3><p>{{module.status === 'READY' ? 'Có thể sử dụng trong bản hiện tại' : 'Được bổ sung ở các bước nghiệp vụ tiếp theo'}}</p></div><span class="badge" [class.badge-ready]="module.status === 'READY'">{{module.status === 'READY' ? 'Sẵn sàng' : 'Chưa triển khai'}}</span></div> } }
      @else { <p class="empty-state">{{loading() ? 'Đang tải trạng thái từ máy chủ…' : 'Chưa có trạng thái. Kiểm tra kết nối và thử lại.'}}</p> }
    </section><section class="panel next-step"><span class="eyebrow">BƯỚC TIẾP THEO</span><h2>Theo dõi<br>thẻ đã phát hành</h2><p>Phát hành tại JavaFX rồi kiểm tra phiếu, hồ sơ và trạng thái xác nhận trong danh sách thẻ.</p><a class="text-link" routerLink="/cards">Mở danh sách thẻ</a><div class="notice"><strong>Dữ liệu phát hành từ quầy</strong><p>Registry, snapshot ví/vé, giao dịch và đối chiếu đã kết nối máy chủ. Chứng cứ hiện do quầy báo cáo.</p></div></section></div>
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
    <section class="panel roadmap"><article><span class="step-label">W0 · NỀN ĐÃ CÓ</span><h2>Nền backend và website</h2><p>Java, Angular, MySQL; đăng nhập, CSRF, phân quyền và migration database.</p></article><article><span class="step-label">W1 · ĐÃ CÓ</span><h2>Phát hành và quan sát</h2><p>Phát hành một lần, journal, xác nhận HTTP và danh sách/chi tiết thẻ. Theo dõi ví, vé và lịch sử giao dịch đã đồng bộ.</p></article><article><span class="step-label">W2 · ĐÃ CÓ</span><h2>Quản trị và phục hồi</h2><p>Phiếu xử lý, thiết bị, báo cáo, audit và đối chiếu giao dịch chưa rõ kết quả.</p></article><article><span class="step-label">W3</span><h2>Bảo vệ dữ liệu và chứng cứ</h2><p>Kết hợp giai đoạn AES và chữ ký; backend xác minh biên nhận từ thẻ.</p></article></section>`
})
export class RoadmapComponent { }
