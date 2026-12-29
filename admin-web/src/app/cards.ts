import {Component,inject,signal,OnInit} from '@angular/core';
import {HttpClient,HttpParams} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {label,PAGE_SIZE,pageRange} from './w2-shared';

export interface Card {
  phoneNumber?:string|null;accountLinked?:boolean;id:string; cardCode:string; cardHandle:string; clientRequestId?:string; terminalId?:string|null; createdBy?:string;
  fullName:string; birthDate:string|null; priorityCode:number; status:string; evidenceLevel?:string;
  createdAt:string; confirmedAt:string|null;requestSource?:string;managementStatus?:string|null;
}
export function stateLabel(state:string):string { return ({ISSUING:'Đang phát hành',UNKNOWN:'Chờ đối chiếu',CONFIRMED:'Đã phát hành',FAILED:'Không thành công'} as Record<string,string>)[state] ?? state; }
export function priorityLabel(code:number):string { return ['Bình thường','Học sinh','Sinh viên','Người cao tuổi'][code] ?? 'Đã ẩn'; }
@Component({
  imports:[DatePipe,FormsModule,RouterLink],styleUrl:'./cards.css',
  template:`<div class="page-heading"><div><span class="eyebrow">PHÁT HÀNH VÀ QUẢN LÝ</span><h1>Danh sách thẻ</h1><p class="muted">Tra cứu và theo dõi tình trạng sử dụng thẻ.</p></div><div class="request-actions">@if(auth.hasRole('ADMIN')){<a class="button-primary request-link" routerLink="/issuance-requests/new">Phát hành thẻ</a>}<button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div></div>
    <form class="card-filters panel" (ngSubmit)="search()"><label>Tìm SĐT, mã thẻ hoặc họ tên<input name="q" [(ngModel)]="q" maxlength="120" placeholder="Nhập SĐT, mã thẻ hoặc họ tên"></label><label>Trạng thái<select name="status" aria-label="Trạng thái" [(ngModel)]="status"><option value="">Tất cả</option>@for(s of statuses;track s){<option [value]="s">{{managementLabel(s)}}</option>}</select></label><button class="button-primary" type="submit" [disabled]="loading()">Tìm kiếm</button></form>
    @if(error()) {<p class="error-message" role="alert">{{error()}}</p>}
    <section class="panel table-panel"><div class="table-scroll"><table><thead><tr><th scope="col" class="record-number">STT</th><th>Mã thẻ</th><th>Họ tên đăng ký</th><th>Số điện thoại</th><th>Ngày sinh</th><th>Tài khoản liên kết</th><th>Đối tượng</th><th>Trạng thái</th><th>Ngày tạo</th><th></th></tr></thead><tbody>
    @for(card of cards();track card.id;let i=$index){<tr><td class="record-number">{{recordNumber(i)}}</td><td><strong>{{card.cardCode}}</strong></td><td>{{card.fullName}}</td><td>{{card.phoneNumber||'Chưa có'}}</td><td>{{card.birthDate?(card.birthDate|date:'dd/MM/yyyy'):'—'}}</td><td>{{card.accountLinked?'Đang liên kết':'—'}}</td><td>{{priorityLabel(card.priorityCode)}}</td><td><span class="badge" [class.badge-ready]="card.managementStatus==='ACTIVE'" [class.status-locked]="card.managementStatus==='LOCKED'" [class.status-lost]="card.managementStatus==='LOST'" [class.status-suspended]="card.managementStatus==='SUSPENDED'" [class.status-retired]="card.managementStatus==='RETIRED'">{{card.managementStatus?managementLabel(card.managementStatus):'Chưa xác định'}}</span></td><td>{{card.createdAt|date:'dd/MM/yyyy HH:mm':'+0700'}}</td><td><a class="text-link table-link" [routerLink]="['/cards',card.id]">Xem chi tiết</a></td></tr>}
    @empty{<tr><td colspan="10" class="empty-state">{{loading()?'Đang tải dữ liệu…':error()?'Không tải được danh sách.':auth.hasRole('ADMIN')?'Chưa có thẻ phù hợp. Phát hành thẻ để bắt đầu.':'Chưa có thẻ phù hợp. Nếu chưa liên kết thẻ, vui lòng liên hệ quầy dịch vụ.'}}</td></tr>}
    </tbody></table></div><div class="pagination"><span>{{loading()?'Đang tải…':pageRange(page(),cards().length,total())}} · Trang {{page()+1}}</span><div><button class="button-secondary" [disabled]="loading()||page()===0" (click)="move(-1)">Trước</button><button class="button-secondary" [disabled]="loading()||(page()+1)*pageSize>=total()" (click)="move(1)">Sau</button></div></div></section>
    <p class="muted registry-note">Trạng thái phản ánh tình trạng sử dụng hiện tại của thẻ. Chọn Xem chi tiết để xem thông tin và xử lý thẻ.</p>`
})
export class CardsComponent implements OnInit {
  readonly auth=inject(AuthService);private readonly http=inject(HttpClient); q=''; status='';
  readonly cards=signal<Card[]>([]); readonly total=signal(0); readonly page=signal(0); readonly loading=signal(false); readonly error=signal('');
  readonly pageSize=PAGE_SIZE;readonly pageRange=pageRange;
  recordNumber(index:number):number{return this.page()*this.pageSize+index+1;}
  readonly managementLabel=label; readonly priorityLabel=priorityLabel;readonly statuses=['ACTIVE','LOCKED','LOST','SUSPENDED','RETIRED'];
  ngOnInit():void {void this.load();}
  search():void {this.page.set(0);void this.load();}
  move(delta:number):void {this.page.update(v=>v+delta);void this.load();}
  async load():Promise<void>{
    if(this.loading())return; this.loading.set(true);this.error.set('');this.cards.set([]);
    try{const result=await firstValueFrom(this.http.get<{items:Card[];total:number}>(this.auth.readApi('/api/v1/cards'),{params:new HttpParams().set('page',this.page()).set('size',this.pageSize).set('q',this.q).set('status','CONFIRMED').set('managementStatus',this.status)}));this.cards.set(result.items);this.total.set(result.total);}
    catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}
  }
}
