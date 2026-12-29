import {Component,signal} from '@angular/core';
import {DatePipe} from '@angular/common';
import {HttpErrorResponse} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {errorMessage} from './auth';
import {PagedScreen,pagination,notices,datesValid} from './w2-shared';
interface Transaction{id:string;cardHandle:string;cardCode:string;kind:string;status:string;amount:number|null;fee:number|null;balanceBefore:number|null;balanceAfter:number|null;counter:number|null;terminalId:string;createdBy:string;createdAt:string;confirmedAt:string|null;evidenceLevel:string;deliveryStatus:string;}
@Component({imports:[FormsModule,DatePipe],template:`
 <div class="page-heading"><div><h1>Giao dịch</h1><p class="muted">Nạp tiền, vé lượt và gia hạn vé tháng · ngày lọc bao gồm hai đầu theo Asia/Ho_Chi_Minh.</p></div><button class="button-secondary" (click)="exportCsv()" [disabled]="loading()||exporting()">{{exporting()?'Đang xuất…':'Xuất CSV'}}</button></div>
 <form class="card-filters panel" (ngSubmit)="search()"><label>Mã thẻ hoặc mã giao dịch<input name="q" [(ngModel)]="q" maxlength="120"></label><label>Loại giao dịch<select name="kind" [(ngModel)]="kind"><option value="">Tất cả</option><option value="TOP_UP">Nạp tiền</option><option value="TRIP">Vé lượt</option><option value="RENEW">Gia hạn vé tháng</option></select></label><label>Trạng thái<select name="status" [(ngModel)]="status"><option value="">Tất cả</option><option value="PENDING">Đang chờ</option><option value="UNKNOWN">Chưa rõ kết quả</option><option value="SUCCESS">Thành công</option><option value="REJECTED">Bị từ chối</option></select></label><label>Thiết bị<input name="terminal" [(ngModel)]="terminal"></label><label>Từ ngày<input name="from" type="date" [(ngModel)]="from"></label><label>Đến ngày<input name="to" type="date" [(ngModel)]="to"></label><button class="button-primary" [disabled]="loading()">Lọc</button></form>
 ${notices}<section class="panel table-panel"><div class="table-scroll"><table><thead><tr><th scope="col" class="record-number">STT</th><th>Mã giao dịch</th><th>Thẻ</th><th>Loại</th><th>Trạng thái</th><th>Tiền nạp / cước ví</th><th>Phí vé tháng tại quầy</th><th>Ví trước</th><th>Ví sau</th><th>Bộ đếm</th><th>Thiết bị / nhân viên</th><th>Tạo lúc (UTC+7)</th><th>Xác nhận (UTC+7)</th><th>Đồng bộ</th></tr></thead><tbody>@for(t of items();track t.id;let i=$index){<tr><td class="record-number">{{recordNumber(i)}}</td><td class="technical-value">{{t.id}}</td><td>{{t.cardCode}}</td><td>{{label(t.kind)}}</td><td>{{label(t.status)}}</td><td>{{money(t.amount)}}</td><td>{{money(t.fee)}}</td><td>{{money(t.balanceBefore)}}</td><td>{{money(t.balanceAfter)}}</td><td>{{t.counter??'Chưa xác nhận'}}</td><td>{{t.terminalId || '—'}} / {{t.createdBy || '—'}}</td><td>{{t.createdAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'}}</td><td>{{t.confirmedAt?(t.confirmedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'):'Chưa xác nhận'}}</td><td>{{label(t.deliveryStatus)}}</td></tr>}@empty{<tr><td colspan="14" class="empty-state">{{error()?'Không tải được dữ liệu.':'Chưa có giao dịch phù hợp.'}}</td></tr>}</tbody></table></div>${pagination}</section><p class="notice">Quầy báo cáo · chưa có chữ ký thẻ. Số dư và kết quả chỉ do máy chủ cung cấp; đối chiếu không tự xác nhận thành công.</p>`})
export class TransactionsComponent extends PagedScreen<Transaction>{
 endpoint='/api/v1/transactions';readonly exporting=signal(false);
 async exportCsv():Promise<void>{
  if(this.exporting())return;if(!datesValid(this.from,this.to)){this.error.set('Đến ngày phải bằng hoặc sau Từ ngày.');return;}
  this.exporting.set(true);this.error.set('');
  try{const blob=await firstValueFrom(this.http.get(this.auth.readApi('/api/v1/transactions/export'),{params:this.params(),responseType:'blob'}));const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download='giao-dich.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}
  catch(e){
   let failure=e;const payload=(e as {error?:unknown}).error;
   if(payload instanceof Blob&&e instanceof HttpErrorResponse){try{failure=new HttpErrorResponse({error:JSON.parse(await payload.text()),status:e.status,statusText:e.statusText,url:e.url??undefined});}catch{}}
   this.error.set(errorMessage(failure));
  }finally{this.exporting.set(false);}
 }
}
