import {Injectable,inject} from '@angular/core';
import {HttpClient,HttpErrorResponse} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
import {CardActionSpec,LocalCardBridgeClient} from './local-card-bridge';
interface Attempt {id:string;type:'top-ups'|'travel-intents'|'card-operations';terminalId:string|null;writeStarted:boolean;kind?:CardActionSpec['kind'];amount?:number;scope?:number;start?:string;expectedFee?:number;feeConfirmed?:boolean;}
export interface AttemptSettlement {id:string;status:string;message:string;reason?:string;}
/** Failed drafts are discarded; only card-write evidence is reconciled, without a browser resume queue. */
@Injectable({providedIn:'root'})
export class CardAttempts {
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);private readonly bridge=inject(LocalCardBridgeClient);
 private clearLegacy(handle:string):void{const username=this.auth.user()?.username;for(const key of [`transport-topup:${username}:${handle}`,`transport-card-action:${username}:${handle}:PASS`,`transport-card-action:${username}:${handle}:RESET_PIN`,`transport-maintenance:${username}:${handle}`])try{sessionStorage.removeItem(key);}catch{/* No browser resume state is needed. */}}
 async settle(handle:string,terminalId:string,reader:string):Promise<AttemptSettlement[]>{
  this.clearLegacy(handle);
  const pending=await firstValueFrom(this.http.get<Attempt[]>('/api/v1/card-attempts/by-card/'+encodeURIComponent(handle)));if(!Array.isArray(pending))throw new Error('Chưa kiểm tra được trạng thái giao dịch. Vui lòng thử lại.');
  const results:AttemptSettlement[]=[];
  for(const attempt of pending){
   if(!attempt.writeStarted){await this.auth.refreshCsrf();const closed=await firstValueFrom(this.http.post<{id:string;status:string}>(`/api/v1/card-attempts/${attempt.type}/${attempt.id}/discard`,{}));if(closed.id!==attempt.id||!['DISCARDED','SUCCESS','REJECTED','CONFIRMED'].includes(closed.status))throw new Error('Chưa kết thúc được yêu cầu trước. Vui lòng thử lại.');if(closed.status==='DISCARDED')continue;}
   if(attempt.terminalId!==terminalId)throw new Error('Giao dịch trước cần được kiểm tra tại đúng quầy đã thực hiện.');
   if(attempt.type==='top-ups')results.push(await this.bridge.topUp(terminalId,reader,attempt.id,handle,attempt.amount!,'RECOVER'));
   else{const action:CardActionSpec=attempt.type==='travel-intents'?{kind:'PASS',scope:attempt.scope,start:attempt.start,expectedFee:attempt.expectedFee,feeConfirmed:attempt.feeConfirmed}:{kind:attempt.kind!};results.push(await this.bridge.cardAction(terminalId,attempt.id,handle,action,reader,'RECOVER','','',null));}
   if(results[results.length-1].id!==attempt.id)throw new Error('Kết quả chưa khớp giao dịch. Giữ thẻ trên đầu đọc và thử lại.');
  }
  if(results.some(r=>!['SUCCESS','REJECTED','CONFIRMED'].includes(r.status)))throw new Error('Đang kiểm tra kết quả trên thẻ. Giữ thẻ trên đầu đọc và thử lại.');
  return results;
 }
 /** Best-effort closure after a failed call. A write that may have reached the card is never discarded. */
 async discard(type:Attempt['type'],id:string):Promise<boolean>{try{await this.auth.refreshCsrf();const r=await firstValueFrom(this.http.post<{id:string;status:string}>(`/api/v1/card-attempts/${type}/${id}/discard`,{}));return r.id===id&&r.status==='DISCARDED';}catch(e){if(e instanceof HttpErrorResponse&&e.status===404)return true;return false;}}
}
