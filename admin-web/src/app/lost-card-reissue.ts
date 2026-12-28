import {Component,OnInit,inject,input,signal,output} from '@angular/core';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
import {requestError} from './request-photo';
import {LocalCardBridgeClient,LocalReaderStatus} from './local-card-bridge';
import {CardAccountComponent} from './card-account';
import {money} from './w2-shared';

interface Pass {scope:number;start:string;end:string;}
interface Reissue {id:string;oldCardHandle:string;newCard:{id:string;cardHandle:string;cardCode:string;status:string;};status:string;balance:number;passes:Pass[];sourceObservedAt:string;userId:number|null;}
@Component({selector:'app-lost-card-reissue',imports:[DatePipe,FormsModule,RouterLink,CardAccountComponent],templateUrl:'./lost-card-reissue.html',styleUrl:'./lost-card-reissue.css'})
export class LostCardReissueComponent implements OnInit {
 readonly handle=input.required<string>();readonly cardCode=input.required<string>();readonly balance=input<number|null>(null);readonly passes=input<Pass[]>([]);readonly observedAt=input<string|null>(null);readonly completed=output<void>();
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);private readonly bridge=inject(LocalCardBridgeClient);
 readonly source=signal<{balance:number;passes:Pass[];observedAt:string}|null>(null);
 readonly current=signal<Reissue|null>(null);readonly opened=signal(false);readonly loading=signal(false);readonly busy=signal(false);readonly error=signal('');readonly message=signal('');readonly local=signal<LocalReaderStatus|null>(null);
 readonly money=money;reader='';reason='';ownershipVerified=false;snapshotConfirmed=false;private requestId:string|null=null;private recover=false;
 private endpoint():string{return '/api/v1/admin/cards/'+this.handle()+'/reissue';}
 ngOnInit():void{void this.load();}
 async load():Promise<void>{if(!this.auth.hasRole('ADMIN'))return;this.loading.set(true);try{const r=await firstValueFrom(this.http.get<Reissue|null>(this.endpoint()));this.current.set(r);if(r){this.opened.set(true);this.requestId=r.id;this.recover=r.newCard.status!=='ISSUING';}else this.source.set(await firstValueFrom(this.http.get<{balance:number;passes:Pass[];observedAt:string}>(this.endpoint()+'/snapshot')));}catch(e){this.error.set(requestError(e));}finally{this.loading.set(false);}}
 async open():Promise<void>{this.opened.set(true);await this.discover();}
 async discover():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');try{const st=await this.bridge.status();this.local.set(st);this.reader=st.readers[0]??'';}catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}}
 scope(scope:number):string{return ['','Xe buýt','Tàu điện','Liên tuyến'][scope]??'Vé tháng';}
 valid():boolean{return !!this.current()||Number.isFinite(this.source()?.balance)&&this.reason.trim().length>=3&&this.reason.trim().length<=500&&this.ownershipVerified&&this.snapshotConfirmed;}
 async submit():Promise<void>{
  const local=this.local();if(this.busy()||!this.auth.hasRole('ADMIN')||!local||local.busy||!this.reader||!this.valid()||this.current()?.status==='CONFIRMED')return;
  this.busy.set(true);this.error.set('');this.message.set('');
  try{
   let current=this.current();
   if(!current){this.requestId??=crypto.randomUUID();await this.auth.refreshCsrf();current=await firstValueFrom(this.http.post<Reissue>(this.endpoint(),{id:this.requestId,reason:this.reason.trim(),ownershipVerified:this.ownershipVerified,snapshotConfirmed:this.snapshotConfirmed}));this.current.set(current);}
   const result=await this.bridge.write(local.terminalId,this.reader,current.newCard.id,'',this.recover?'RECOVER':'ISSUE');
   if(result.id!==current.newCard.id)throw new Error('Kết quả không khớp thẻ mới. Giữ thẻ để đối chiếu.');
   const checked=await firstValueFrom(this.http.get<Reissue|null>(this.endpoint()));if(checked)this.current.set(checked);
   if(result.status==='CONFIRMED'&&checked?.status==='CONFIRMED'){this.message.set(result.message);this.completed.emit();}
   else{this.recover=result.status!=='ISSUING';this.message.set(result.message);}
  }catch(e){this.recover=true;this.error.set(requestError(e));try{const r=await firstValueFrom(this.http.get<Reissue|null>(this.endpoint()));if(r)this.current.set(r);else this.requestId=null;}catch{/* Keep the prepared request on the server; reopening the lost card resumes it. */}}
  finally{this.busy.set(false);}
 }
}
