import {Component,inject,input,signal,OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {firstValueFrom} from 'rxjs';
import {errorMessage} from './auth';
import {WebTopUpComponent} from './web-top-up';

interface WalletSnapshot {counter:number;balance:number;observedAt:string;}
interface WalletTransaction {
 id:string;amount:number;balanceBefore:number;balanceAfter:number|null;counter:number|null;
 status:'PENDING'|'UNKNOWN'|'SUCCESS'|'REJECTED';evidenceLevel:'TERMINAL_REPORTED';
 createdAt:string;confirmedAt:string|null;
}
interface WalletHistory {snapshot:WalletSnapshot|null;transactions:WalletTransaction[];masked?:boolean;}

@Component({selector:'app-card-wallet',imports:[DatePipe,WebTopUpComponent],template:`
<section class="panel maintenance-panel" aria-label="Ví và lịch sử nạp tiền">
 <div class="panel-heading"><h2>Ví và lịch sử nạp tiền</h2><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới ví</button></div>
 <app-web-top-up [handle]="handle()" (confirmed)="load()" />
 @if(error()){<p class="error-message" role="alert">{{error()}}</p>}
 @else if(loading()){<p class="muted">Đang tải ví…</p>}
 @else if(masked()){<p class="muted">Ví và lịch sử giao dịch được ẩn theo quyền tài khoản.</p>}
 @else{
  @if(snapshot();as s){<dl class="card-detail"><div><dt>Số dư snapshot đã xác nhận</dt><dd>{{money(s.balance)}}</dd></div><div><dt>Thời điểm snapshot</dt><dd>{{s.observedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'}}</dd></div><div><dt>Bộ đếm giao dịch</dt><dd>{{s.counter}}</dd></div></dl>}
  @else{<p class="muted">Chưa có snapshot ví đã xác nhận.</p>}
  <p class="muted">Snapshot do quầy báo cáo, không phải số dư trực tiếp trên thẻ.</p>
  <h3>Giao dịch nạp tiền gần đây</h3>
  <div class="table-scroll"><table><thead><tr><th>Thời điểm tạo</th><th>Số tiền nạp</th><th>Trạng thái</th><th>Số dư trước</th><th>Số dư sau</th><th>Bộ đếm</th><th>Thời điểm xác nhận</th><th>Mã giao dịch</th></tr></thead><tbody>
   @for(t of transactions();track t.id){<tr><td>{{t.createdAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'}}</td><td>{{money(t.amount)}}</td><td>{{statusLabel(t.status)}}</td><td>{{money(t.balanceBefore)}}</td><td>{{t.balanceAfter===null?'Chưa xác nhận':money(t.balanceAfter)}}</td><td>{{t.counter===null?'Chưa xác nhận':t.counter}}</td><td>{{t.confirmedAt?(t.confirmedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'):'Chưa xác nhận'}}</td><td class="technical-value">{{t.id}}</td></tr>}
   @empty{<tr><td colspan="8">Chưa có giao dịch nạp tiền.</td></tr>}
  </tbody></table></div>
  <p class="muted">Chứng cứ TERMINAL_REPORTED: quầy báo cáo, chưa có chữ ký thẻ. Giao dịch chưa rõ kết quả cần đối chiếu tại JavaFX.</p>
 }
</section>`})
export class CardWalletComponent implements OnInit {
 readonly handle=input.required<string>();private readonly http=inject(HttpClient);
 readonly snapshot=signal<WalletSnapshot|null>(null);readonly transactions=signal<WalletTransaction[]>([]);
 readonly loading=signal(false);readonly error=signal('');readonly masked=signal(false);
 private readonly currency=new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0});
 money(amount:number):string{return this.currency.format(amount);}
 statusLabel(status:WalletTransaction['status']):string{return {PENDING:'Đang chờ',UNKNOWN:'Chưa rõ kết quả',SUCCESS:'Thành công',REJECTED:'Bị từ chối'}[status];}
 ngOnInit():void{void this.load();}
 async load():Promise<void>{
  if(this.loading())return;this.loading.set(true);this.error.set('');this.snapshot.set(null);this.transactions.set([]);this.masked.set(false);
  try{
   const result=await firstValueFrom(this.http.get<WalletHistory>('/api/v1/cards/by-handle/'+encodeURIComponent(this.handle())+'/wallet'));
   this.masked.set(!!result.masked);
   if(!result.masked){this.snapshot.set(result.snapshot??null);this.transactions.set(result.transactions??[]);}
  }catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}
 }
}
