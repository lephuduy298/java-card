import {CardTravelComponent} from './travel';
import {CardManagementComponent} from './management';
import {CardWalletComponent} from './wallet';
import {CardMaintenanceComponent} from './maintenance';
import {Component,inject,signal,OnInit} from '@angular/core';
import {HttpClient,HttpParams} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {RouterLink,ActivatedRoute} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';

export interface Card {
  id:string; cardCode:string; cardHandle:string; clientRequestId:string; terminalId:string|null; createdBy:string;
  fullName:string; birthDate:string|null; priorityCode:number; status:string; evidenceLevel:string;
  createdAt:string; confirmedAt:string|null;requestSource?:string;
}
export function stateLabel(state:string):string { return ({ISSUING:'Đang phát hành',UNKNOWN:'Chờ đối chiếu',CONFIRMED:'Đã phát hành'} as Record<string,string>)[state] ?? state; }
export function priorityLabel(code:number):string { return ['Bình thường','Học sinh','Sinh viên','Người cao tuổi'][code] ?? 'Đã ẩn'; }
@Component({
  imports:[DatePipe,FormsModule,RouterLink],
  template:`<div class="page-heading"><div><span class="eyebrow">PHÁT HÀNH VÀ QUẢN LÝ</span><h1>Danh sách thẻ</h1><p class="muted">Phiếu phát hành và thẻ đã được quầy xác nhận từ JavaFX.</p></div><div class="request-actions">@if(auth.hasRole('ADMIN')||auth.hasRole('OPERATOR')){<a class="button-primary request-link" routerLink="/issuance-requests/new">Chuẩn bị phát hành</a>}<button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div></div>
    <form class="card-filters panel" (ngSubmit)="search()"><label>Tìm mã thẻ hoặc họ tên<input name="q" [(ngModel)]="q" maxlength="120" placeholder="Nhập mã hoặc họ tên"></label><label>Trạng thái<select name="status" [(ngModel)]="status"><option value="">Tất cả</option><option value="ISSUING">Đang phát hành</option><option value="UNKNOWN">Chờ đối chiếu</option><option value="CONFIRMED">Đã phát hành</option></select></label><button class="button-primary" type="submit" [disabled]="loading()">Tìm kiếm</button></form>
    @if(error()) {<p class="error-message" role="alert">{{error()}}</p>}
    <section class="panel table-panel"><div class="table-scroll"><table><thead><tr><th>Mã thẻ</th><th>Họ tên đăng ký</th><th>Đối tượng</th><th>Trạng thái</th><th>Ngày tạo</th><th></th></tr></thead><tbody>
    @for(card of cards();track card.id){<tr><td><strong>{{card.cardCode}}</strong></td><td>{{card.fullName}}</td><td>{{priorityLabel(card.priorityCode)}}</td><td><span class="badge" [class.badge-ready]="card.status === 'CONFIRMED'">{{stateLabel(card.status)}}</span></td><td>{{card.createdAt|date:'dd/MM/yyyy HH:mm':'+0700'}}</td><td><a class="text-link table-link" [routerLink]="['/cards',card.id]">Xem chi tiết</a></td></tr>}
    @empty{<tr><td colspan="6" class="empty-state">{{loading()?'Đang tải dữ liệu…':error()?'Không tải được danh sách.':'Chưa có thẻ phù hợp. Phát hành thẻ tại ứng dụng JavaFX để bắt đầu.'}}</td></tr>}
    </tbody></table></div><div class="pagination"><span>{{total()}} bản ghi · Trang {{page()+1}}</span><div><button class="button-secondary" [disabled]="loading()||page()===0" (click)="move(-1)">Trước</button><button class="button-secondary" [disabled]="loading()||(page()+1)*20>=total()" (click)="move(1)">Sau</button></div></div></section>
    <div class="notice registry-note"><strong>Phiếu chưa phải thẻ đã hoạt động</strong><p>Chỉ trạng thái “Đã phát hành” mới có kết quả đối chiếu từ quầy. Ví và vé được xem trong chi tiết thẻ; chứng cứ hiện do quầy báo cáo, chưa có chữ ký thẻ.</p></div>`
})
export class CardsComponent implements OnInit {
  readonly auth=inject(AuthService);private readonly http=inject(HttpClient); q=''; status='';
  readonly cards=signal<Card[]>([]); readonly total=signal(0); readonly page=signal(0); readonly loading=signal(false); readonly error=signal('');
  readonly stateLabel=stateLabel; readonly priorityLabel=priorityLabel;
  ngOnInit():void {void this.load();}
  search():void {this.page.set(0);void this.load();}
  move(delta:number):void {this.page.update(v=>v+delta);void this.load();}
  async load():Promise<void>{
    if(this.loading())return; this.loading.set(true);this.error.set('');this.cards.set([]);
    try{const result=await firstValueFrom(this.http.get<{items:Card[];total:number}>('/api/v1/cards',{params:new HttpParams().set('page',this.page()).set('size',20).set('q',this.q).set('status',this.status)}));this.cards.set(result.items);this.total.set(result.total);}
    catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}
  }
}
@Component({
  imports:[DatePipe,RouterLink,CardMaintenanceComponent,CardWalletComponent,CardTravelComponent,CardManagementComponent],
  template:`<a class="text-link" routerLink="/cards">Danh sách thẻ</a><div class="page-heading"><div><span class="eyebrow">HỒ SƠ PHÁT HÀNH</span><h1>Chi tiết thẻ</h1></div><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div>
  @if(error()){<p class="error-message" role="alert">{{error()}}</p>}
  @if(card();as c){@if(c.requestSource==='WEB'&&c.createdBy===auth.user()?.username){<p><a class="text-link" routerLink="/issuance-requests/new" [queryParams]="{request:c.id}">Phát hành / đối chiếu bằng đầu đọc cục bộ</a></p>}<section class="panel"><div class="panel-heading"><h2>{{c.cardCode}}</h2><span class="badge" [class.badge-ready]="c.status === 'CONFIRMED'">{{stateLabel(c.status)}}</span></div>@if(!auth.hasRole('AUDITOR')||auth.hasRole('ADMIN')){<div class="card-photo"><h3>Ảnh chân dung</h3>@if(photoAvailable()){<img class="request-photo-preview" [src]="'/api/v1/cards/'+c.id+'/photo?v='+photoVersion()" alt="Ảnh chân dung chủ thẻ" (error)="photoAvailable.set(false)">}@else{<p class="muted">Chưa có ảnh để hiển thị.</p>}</div>}<dl class="card-detail"><div><dt>Họ tên đăng ký</dt><dd>{{c.fullName}}</dd></div><div><dt>Ngày sinh</dt><dd>{{c.birthDate ? (c.birthDate|date:'dd/MM/yyyy') : 'Đã ẩn'}}</dd></div><div><dt>Đối tượng</dt><dd>{{priorityLabel(c.priorityCode)}}</dd></div><div><dt>Quầy phát hành</dt><dd>{{c.terminalId || 'Chưa nhận tại quầy'}}</dd></div><div><dt>Nhân viên</dt><dd>{{c.createdBy}}</dd></div><div><dt>Thời điểm cấp phiếu</dt><dd>{{c.createdAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'}}</dd></div><div><dt>Máy chủ xác nhận</dt><dd>{{c.confirmedAt ? (c.confirmedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700') : 'Chưa xác nhận'}}</dd></div><div><dt>Chứng cứ</dt><dd>Quầy báo cáo · chưa có chữ ký thẻ</dd></div><div><dt>Card handle</dt><dd class="technical-value">{{c.cardHandle}}</dd></div><div><dt>Mã phiếu</dt><dd class="technical-value">{{c.id}}</dd></div></dl></section><div class="notice registry-note"><strong>Phạm vi dữ liệu</strong><p>Thông tin đăng ký được lưu khi cấp phiếu. Thẻ chỉ được đánh dấu đã phát hành sau khi quầy đọc lại định danh và hồ sơ bằng PIN. Ví và vé bên dưới là snapshot đã xác nhận từ quầy.</p></div>@if(c.status==='CONFIRMED'){<app-card-management [cardId]="c.id" [owner]="c.createdBy"/><app-card-travel [handle]="c.cardHandle"/><app-card-wallet [handle]="c.cardHandle"/><app-card-maintenance [handle]="c.cardHandle"/>}}
  @else if(loading()){<p class="empty-state">Đang tải chi tiết…</p>}`
})
export class CardDetailComponent implements OnInit {
  readonly photoAvailable=signal(true);readonly photoVersion=signal(0);
  readonly auth=inject(AuthService);private readonly http=inject(HttpClient);private readonly route=inject(ActivatedRoute);
  readonly card=signal<Card|null>(null);readonly loading=signal(false);readonly error=signal('');
  readonly stateLabel=stateLabel; readonly priorityLabel=priorityLabel;
  ngOnInit():void{void this.load();}
  async load():Promise<void>{
    this.loading.set(true);this.error.set('');this.photoAvailable.set(true);this.photoVersion.update(v=>v+1);
    try{this.card.set(await firstValueFrom(this.http.get<Card>('/api/v1/cards/'+this.route.snapshot.paramMap.get('id'))));}
    catch(e){this.error.set(errorMessage(e));this.card.set(null);}finally{this.loading.set(false);}
  }
}
