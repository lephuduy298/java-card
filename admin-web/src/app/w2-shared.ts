import {Directive,inject,signal} from '@angular/core';
import {HttpClient,HttpParams} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';

export function label(value:string|null|undefined):string{return ({TOP_UP:'Nạp tiền',TRIP:'Vé lượt',RENEW:'Mua / gia hạn vé tháng',PENDING:'Đang chờ',UNKNOWN:'Chưa rõ kết quả',SUCCESS:'Thành công',REJECTED:'Bị từ chối',ACTIVE:'Hoạt động',SUSPENDED:'Tạm ngưng',LOST:'Báo mất',RETIRED:'Ngừng sử dụng',QUEUED:'Đã xếp hàng',ACKED:'Đã tiếp nhận',ISSUANCE:'Phát hành',PROFILE:'Hồ sơ',PHOTO:'Ảnh',PIN:'PIN',UNLOCK_PIN:'Mở khóa thẻ',RESET_PIN:'Mở khóa thẻ và reset mã PIN',LOCKED:'Bị khóa',OK:'Hợp lệ',INSUFFICIENT:'Số dư không đủ',NO_PASS:'Chưa có vé tháng',EXPIRED:'Vé hết hạn',WRONG_ROUTE:'Vé không đúng tuyến',NOT_YET_VALID:'Vé chưa hiệu lực',SCOPE_CHANGE_ACTIVE:'Không thể đổi phạm vi vé đang hiệu lực',SCHEDULE_FULL:'Lịch vé đã đầy'} as Record<string,string>)[value??'']??value??'Chưa xác nhận';}
export function money(value:number|null|undefined):string{return value==null?'Chưa xác nhận':new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0}).format(value);}
export function datesValid(from:string,to:string):boolean{return !from||!to||from<=to;}
export interface Paged<T>{items:T[];total:number;page:number;size:number;masked?:boolean;}
export const PAGE_SIZE=20;
export function pageRange(page:number,count:number,total:number):string{return count?`${page*PAGE_SIZE+1}–${page*PAGE_SIZE+count} / ${total} bản ghi`:`0 / ${total} bản ghi`;}
@Directive()
export abstract class PagedScreen<T>{
 protected readonly http=inject(HttpClient);readonly auth=inject(AuthService);
 readonly items=signal<T[]>([]);readonly total=signal(0);readonly page=signal(0);readonly loading=signal(false);readonly error=signal('');readonly message=signal('');
 q='';kind='';status='';terminal='';from='';to='';actor='';action='';readonly label=label;readonly money=money;
 abstract endpoint:string;
 readonly pageSize=PAGE_SIZE;readonly pageRange=pageRange;
 recordNumber(index:number):number{return this.page()*this.pageSize+index+1;}
 params():HttpParams{let p=new HttpParams().set('page',this.page()).set('size',this.pageSize);for(const [key,value] of Object.entries({q:this.q,kind:this.kind,status:this.status,terminal:this.terminal,from:this.from,to:this.to,actor:this.actor,action:this.action}))if(value)p=p.set(key,value);return p;}
 ngOnInit():void{void this.load();}
 search():void{this.page.set(0);void this.load();}
 move(delta:number):void{this.page.update(p=>p+delta);void this.load();}
 async load():Promise<void>{
  if(this.loading())return;this.error.set('');this.items.set([]);this.total.set(0);
  if(!datesValid(this.from,this.to)){this.error.set('Đến ngày phải bằng hoặc sau Từ ngày.');return;}
  this.loading.set(true);
  try{const data=await firstValueFrom(this.http.get<Paged<T>>(this.auth.readApi(this.endpoint),{params:this.params()}));if(!data.masked){this.items.set(data.items??[]);this.total.set(data.total??0);}}
  catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}
 }
}
export const pagination=`<div class="pagination"><span>{{loading()?'Đang tải…':pageRange(page(),items().length,total())}} · Trang {{page()+1}}</span><div><button class="button-secondary" [disabled]="loading()||page()===0" (click)="move(-1)">Trước</button><button class="button-secondary" [disabled]="loading()||(page()+1)*pageSize>=total()" (click)="move(1)">Sau</button></div></div>`;
export const notices=`@if(error()){<p class="error-message" role="alert">{{error()}}</p>}@if(message()){<p class="notice" role="status">{{message()}}</p>}@if(loading()){<p role="status">Đang tải…</p>}`;
