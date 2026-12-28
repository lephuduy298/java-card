import {Component,inject,input,signal} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {label,money} from './w2-shared';
interface PassPeriod{scope:number;start:string;end:string;}
interface Pass{passScope:number;passStart:string|null;passEnd:string|null;observedAt:string;passes?:PassPeriod[];}
interface Travel{id:string;kind:string;status:string;route:number;station:number;date:string;charge:number|null;fee:number;allowWallet:boolean;feeConfirmed:boolean;balanceBefore:number;balanceAfter:number|null;result:string|null;reason:string|null;counter:number|null;passScope:number|null;passStart:string|null;passEnd:string|null;createdAt:string;confirmedAt:string|null;}
@Component({selector:'app-card-travel',imports:[DatePipe],templateUrl:'./travel.html'})
export class CardTravelComponent{
 readonly handle=input.required<string>();private readonly http=inject(HttpClient);readonly auth=inject(AuthService);readonly snapshot=signal<Pass|null>(null);readonly transactions=signal<Travel[]>([]);readonly masked=signal(false);readonly loading=signal(false);readonly error=signal('');readonly label=label;readonly money=money;
 scopeName(scope:number):string{return ['Chưa có vé','BUS30 — Xe buýt','MET30 — Tàu điện','ALL30 — Liên tuyến'][scope]??'Không xác định';}
 periodStatus(p:PassPeriod):string{const parts=new Intl.DateTimeFormat('en',{timeZone:'Asia/Ho_Chi_Minh',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date());const get=(type:string)=>parts.find(part=>part.type===type)!.value;const today=`${get('year')}-${get('month')}-${get('day')}`;return today<p.start?'Chờ hiệu lực':today>p.end?'Hết hạn':'Đang hiệu lực';}
 routeName(route:number):string{return ({1:'B01',2:'M01'} as Record<number,string>)[route]??'Không xác định';}
 ngOnInit():void{void this.load();}
 async load():Promise<void>{if(this.loading())return;this.loading.set(true);this.error.set('');this.snapshot.set(null);this.transactions.set([]);this.masked.set(false);try{const data=await firstValueFrom(this.http.get<{snapshot:Pass|null;transactions:Travel[];masked?:boolean}>(this.auth.readApi('/api/v1/cards/by-handle/'+encodeURIComponent(this.handle())+'/travel')));this.masked.set(!!data.masked);if(!data.masked){this.snapshot.set(data.snapshot??null);this.transactions.set(data.transactions??[]);}}catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}}
}
