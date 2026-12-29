import {Injectable,inject} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
export interface LocalReaderStatus {terminalId:string;backend:string;busy:boolean;readers:string[];readerError?:string;}
export interface LocalWriteResult {id:string;cardCode:string;status:string;message:string;}
export interface LocalTopUpResult {id:string;status:'SUCCESS'|'REJECTED';amount:number;balanceAfter:number;counter:number;message:string;}
export interface CardActionSpec {kind:'READ_CARD'|'READ_PASS'|'PASS'|'PIN'|'RESET_PIN'|'UNLOCK_PIN'|'PROFILE'|'PHOTO';scope?:number;start?:string;feeConfirmed?:boolean;expectedFee?:number;}
export interface PassQuote {version:number;basePrice:number;discounts:number[];priorityCode:number;payable:number;}
export interface CardActionResult {id:string;status:string;message:string;cardHandle?:string;issuanceId?:string;reason?:string;previewId?:string;bookingDate?:string;balance?:number;quotes?:PassQuote[];passes?:{scope:number;start:string;end:string}[];}
export class LocalBridgeError extends Error{constructor(message:string,readonly safeToSubmit=false){super(message);}}
@Injectable({providedIn:'root'})
export class LocalCardBridgeClient {
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);
 private readonly url='http://127.0.0.1:18768';
 private async local<T>(path:string,body?:unknown):Promise<T>{
  let response:Response;
  try{response=await fetch(this.url+path,{method:body===undefined?'GET':'POST',mode:'cors',credentials:'omit',redirect:'error',cache:'no-store',referrerPolicy:'no-referrer',headers:body===undefined?{}:{'Content-Type':'application/json'},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(body===undefined?5000:60000)});}
  catch{throw new Error(body===undefined?'Không kết nối được dịch vụ thẻ cục bộ. Mở DesktopLauncher rồi thử lại.':'Chưa nhận được kết quả. Giữ thẻ trên đầu đọc và thử lại để hệ thống tự kiểm tra.');}
  const result=await response.json();if(!response.ok)throw new LocalBridgeError(result.message??'Dịch vụ thẻ từ chối yêu cầu.',result.safeToSubmit===true);return result as T;
 }
 status():Promise<LocalReaderStatus>{return this.local('/bridge/status');}
 async cardAction(terminalId:string,requestId:string,cardHandle:string,action:CardActionSpec,reader:string,mode:'PREVIEW'|'SUBMIT'|'RECOVER',pin:string,newPin:string,previewId:string|null,beforeDispatch:()=>void=()=>{}):Promise<CardActionResult>{
  await this.auth.refreshCsrf();const grant=await firstValueFrom(this.http.post<{token:string}>('/api/v1/bridge/action-grants',{terminalId,requestId,cardHandle,action}));
  beforeDispatch();
  const credentials=['READ_CARD','PROFILE','PHOTO','RESET_PIN','UNLOCK_PIN','READ_PASS','PASS'].includes(action.kind)?{}:{pin,newPin};
  return this.local('/bridge/card-action',{requestId,grant:grant.token,reader,cardHandle,mode,...credentials,previewId});
 }
 async topUp(terminalId:string,reader:string,requestId:string,cardHandle:string,amount:number,mode:'SUBMIT'|'RECOVER',beforeDispatch:()=>void=()=>{}):Promise<LocalTopUpResult>{
  await this.auth.refreshCsrf();const grant=await firstValueFrom(this.http.post<{token:string}>('/api/v1/bridge/top-up-grants',{requestId,terminalId,cardHandle,amount}));
  beforeDispatch();
  return this.local('/bridge/top-up',{requestId,grant:grant.token,reader,cardHandle,amount,mode});
 }
 async write(terminalId:string,reader:string,issuanceId:string,pin:string,mode:'ISSUE'|'RECOVER'):Promise<LocalWriteResult>{
  await this.auth.refreshCsrf();const grant=await firstValueFrom(this.http.post<{token:string}>('/api/v1/bridge/grants',{issuanceId,terminalId}));
  // PIN is intentionally only in the loopback request; never in backend HTTP requests or browser storage.
  return this.local('/bridge/issue',{issuanceId,grant:grant.token,reader,pin,mode});
 }
}
