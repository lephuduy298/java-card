import {Component,inject,input,signal,OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';

interface WalletSnapshot {counter:number;balance:number;observedAt:string;}
interface WalletTransaction {
 id:string;amount:number;balanceBefore:number;balanceAfter:number|null;counter:number|null;
 status:'PENDING'|'UNKNOWN'|'SUCCESS'|'REJECTED';evidenceLevel:'TERMINAL_REPORTED';
 createdAt:string;confirmedAt:string|null;
}
interface WalletHistory {snapshot:WalletSnapshot|null;transactions:WalletTransaction[];masked?:boolean;}

@Component({selector:'app-card-wallet',imports:[DatePipe],template:`
<section class="panel maintenance-panel" aria-label="Ví và lịch sử nạp tiền">
 <div class="panel-heading"><h2>Lịch sử nạp tiền</h2><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới ví</button></div>
 @if(error()){<p class="error-message" role="alert">{{error()}}</p>}
 @else if(loading()){<p class="muted">Đang tải ví…</p>}
 @else if(masked()){<p class="muted">Ví và lịch sử giao dịch được ẩn theo quyền tài khoản.</p>}
 @else{
  @if(snapshot();as s){<dl class="card-detail"><div><dt>Số dư snapshot đã xác nhận</dt><dd>{{money(s.balance)}}</dd></div><div><dt>Thời điểm snapshot</dt><dd>{{s.observedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'}}</dd></div><div><dt>Bộ đếm giao dịch</dt><dd>{{s.counter}}</dd></div></dl>}
  @else{<p class="muted">Chưa có snapshot ví đã xác nhận.</p>}
  <p class="muted">Snapshot do quầy báo cáo, không phải số dư trực tiếp trên thẻ.</p>
  <div class="table-scroll"><table><thead><tr><th scope="col" class="record-number">STT</th><th>Thời gian</th><th>Số tiền nạp</th><th>Trạng thái</th><th>Số dư sau</th><th>Chi tiết</th></tr></thead><tbody>
   @for(t of transactions();track t.id;let i=$index){<tr><td class="record-number">{{i+1}}</td><td>{{t.createdAt|date:'dd/MM/yyyy HH:mm':'+0700'}}</td><td><strong>{{money(t.amount)}}</strong></td><td><span class="badge" [class.badge-ready]="t.status==='SUCCESS'">{{statusLabel(t.status)}}</span></td><td>{{t.balanceAfter===null?'Chưa xác nhận':money(t.balanceAfter)}}</td><td><details class="transaction-details"><summary>Xem thêm</summary><dl><dt>Mã giao dịch</dt><dd class="technical-value">{{t.id}}</dd><dt>Số dư trước</dt><dd>{{money(t.balanceBefore)}}</dd><dt>Bộ đếm</dt><dd>{{t.counter===null?'Chưa xác nhận':t.counter}}</dd><dt>Thời điểm xác nhận</dt><dd>{{t.confirmedAt?(t.confirmedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'):'Chưa xác nhận'}}</dd></dl></details></td></tr>}
   @empty{<tr><td colspan="6" class="empty-state">Chưa có giao dịch nạp tiền.</td></tr>}
  </tbody></table></div>
  <p class="muted">Chứng cứ TERMINAL_REPORTED: quầy báo cáo, chưa có chữ ký thẻ. Giao dịch chưa rõ kết quả cần đối chiếu tại JavaFX.</p>
 }
</section>`})
export class CardWalletComponent implements OnInit {
 readonly handle=input.required<string>();private readonly http=inject(HttpClient);readonly auth=inject(AuthService);
 readonly snapshot=signal<WalletSnapshot|null>(null);readonly transactions=signal<WalletTransaction[]>([]);
 readonly loading=signal(false);readonly error=signal('');readonly masked=signal(false);
 private readonly currency=new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0});
 money(amount:number):string{return this.currency.format(amount);}
 statusLabel(status:WalletTransaction['status']):string{return {PENDING:'Đang chờ',UNKNOWN:'Chưa rõ kết quả',SUCCESS:'Thành công',REJECTED:'Bị từ chối'}[status];}
 ngOnInit():void{void this.load();}
 async load():Promise<void>{
  if(this.loading())return;this.loading.set(true);this.error.set('');this.snapshot.set(null);this.transactions.set([]);this.masked.set(false);
  try{
   const result=await firstValueFrom(this.http.get<WalletHistory>(this.auth.readApi('/api/v1/cards/by-handle/'+encodeURIComponent(this.handle())+'/wallet')));
   this.masked.set(!!result.masked);
   if(!result.masked){this.snapshot.set(result.snapshot??null);this.transactions.set(result.transactions??[]);}
  }catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}
 }
}
