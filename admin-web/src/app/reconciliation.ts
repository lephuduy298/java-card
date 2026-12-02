import {Component} from '@angular/core';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {errorMessage} from './auth';
import {PagedScreen,pagination,notices} from './w2-shared';
interface Pending{id:string;kind:string;cardHandle:string;cardCode:string;terminalId:string;createdBy:string;status:string;createdAt:string;requestStatus:string|null;}
@Component({imports:[FormsModule,DatePipe],template:`<div class="page-heading"><div><h1>Đối chiếu</h1><p class="muted">Yêu cầu quầy kiểm tra journal và biên nhận gốc; yêu cầu này không xác nhận tiền hoặc vé.</p></div><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div>
 <form class="card-filters panel" (ngSubmit)="search()"><label>Tìm mã thẻ / giao dịch<input name="q" [(ngModel)]="q"></label><label>Loại giao dịch<select name="kind" [(ngModel)]="kind"><option value="">Tất cả</option>@for(k of kinds;track k){<option [value]="k">{{label(k)}}</option>}</select></label><label>Thiết bị<input name="terminal" [(ngModel)]="terminal"></label><label>Từ ngày<input type="date" name="from" [(ngModel)]="from"></label><label>Đến ngày<input type="date" name="to" [(ngModel)]="to"></label><button class="button-primary" [disabled]="loading()">Lọc</button></form>${notices}
 <section class="panel table-panel"><div class="table-scroll"><table><thead><tr><th>Giao dịch</th><th>Loại / thẻ</th><th>Thiết bị / nhân viên</th><th>Trạng thái</th><th>Ngày tạo (UTC+7)</th><th>Yêu cầu</th>@if(canWrite()){<th>Lý do kiểm tra</th>}</tr></thead><tbody>@for(t of items();track t.kind+':'+t.id){<tr><td class="technical-value">{{t.id}}</td><td>{{label(t.kind)}} / {{t.cardCode}}</td><td>{{t.terminalId}} / {{t.createdBy}}</td><td>{{label(t.status)}}</td><td>{{t.createdAt|date:'dd/MM/yyyy HH:mm':'+0700'}}</td><td>{{t.requestStatus?label(t.requestStatus):'Chưa yêu cầu'}}</td>@if(canWrite()){<td><input [attr.aria-label]="'Lý do đối chiếu '+t.id" [attr.data-testid]="'recon-reason-'+t.id" [(ngModel)]="reasons[t.id]" maxlength="500"><button class="button-secondary" [attr.data-testid]="'recon-request-'+t.id" (click)="request(t)" [disabled]="busy||!!t.requestStatus||!reasons[t.id]?.trim()">Gửi yêu cầu</button></td>}</tr>}@empty{<tr><td colspan="7" class="empty-state">{{error()?'Không tải được dữ liệu.':'Không có giao dịch cần đối chiếu.'}}</td></tr>}</tbody></table></div>${pagination}</section>`})
export class ReconciliationComponent extends PagedScreen<Pending>{
 endpoint='/api/v1/reconciliation';reasons:Record<string,string>={};busy=false;readonly kinds=['TOP_UP','TRIP','RENEW','ISSUANCE','PROFILE','PHOTO','PIN'];
 canWrite():boolean{return this.auth.hasRole('ADMIN')||this.auth.hasRole('OPERATOR');}
 async request(row:Pending):Promise<void>{const reason=this.reasons[row.id]?.trim();if(!reason||this.busy)return;this.busy=true;this.error.set('');this.message.set('');
  try{await this.auth.refreshCsrf();await firstValueFrom(this.http.post('/api/v1/reconciliation/requests',{kind:row.kind,id:row.id,reason}));await this.load();this.message.set('Đã gửi yêu cầu tới quầy; kết quả giao dịch chưa thay đổi.');}
  catch(e){this.error.set(errorMessage(e));}finally{this.busy=false;}
 }
}
