import {Component,inject,signal} from '@angular/core';
import {HttpClient,HttpParams} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {datesValid,money} from './w2-shared';
interface Summary{confirmedCards:number;topUpTotal:number;tripFareTotal:number;passFeeTotal:number;tripCount:number;pendingCount:number;evidenceLevel:string;}
@Component({imports:[FormsModule],template:`<div class="page-heading"><div><h1>Báo cáo</h1><p class="muted">Dữ liệu tổng hợp theo phạm vi quyền của tài khoản. Ngày lọc bao gồm hai đầu theo Asia/Ho_Chi_Minh.</p></div></div><form class="card-filters panel" (ngSubmit)="load()"><label>Từ ngày<input name="from" type="date" [(ngModel)]="from"></label><label>Đến ngày<input name="to" type="date" [(ngModel)]="to"></label><button class="button-primary" [disabled]="loading()">{{loading()?'Đang tải…':'Lọc'}}</button></form>@if(error()){<p role="alert" class="error-message">{{error()}}</p>}@if(summary();as s){<section class="status-grid">@for(m of metrics;track m.key){<article class="status-card"><h2>{{m.name}}</h2><strong [attr.data-testid]="'report-'+m.key">{{m.currency?money(s[m.key]):s[m.key]}}</strong></article>}</section>}<p class="notice">Quầy báo cáo · chưa có chữ ký thẻ</p><p class="muted">Phí vé tháng là thu mô phỏng tại quầy, được báo cáo riêng và không trừ vào ví. Chỉ máy chủ tính các tổng theo kết quả đã xác nhận.</p>`})
export class ReportsComponent{
 private readonly http=inject(HttpClient);readonly auth=inject(AuthService);readonly summary=signal<Summary|null>(null);readonly error=signal('');readonly loading=signal(false);from='';to='';readonly money=money;
 readonly metrics:{key:Exclude<keyof Summary,'evidenceLevel'>;name:string;currency:boolean}[]=[{key:'confirmedCards',name:'Thẻ đã phát hành',currency:false},{key:'topUpTotal',name:'Tổng tiền nạp',currency:true},{key:'tripFareTotal',name:'Tổng cước từ ví',currency:true},{key:'passFeeTotal',name:'Phí vé tháng tại quầy',currency:true},{key:'tripCount',name:'Lượt đi đã xác nhận',currency:false},{key:'pendingCount',name:'Giao dịch cần đối chiếu',currency:false}];
 ngOnInit():void{void this.load();}
 async load():Promise<void>{if(this.loading())return;this.summary.set(null);this.error.set('');if(!datesValid(this.from,this.to)){this.error.set('Đến ngày phải bằng hoặc sau Từ ngày.');return;}this.loading.set(true);try{let params=new HttpParams();if(this.from)params=params.set('from',this.from);if(this.to)params=params.set('to',this.to);this.summary.set(await firstValueFrom(this.http.get<Summary>(this.auth.readApi('/api/v1/reports/summary'),{params})));}catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}}
}
