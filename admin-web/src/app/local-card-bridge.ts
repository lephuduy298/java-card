import {Injectable,inject} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
export interface LocalReaderStatus {terminalId:string;backend:string;busy:boolean;readers:string[];}
export interface LocalWriteResult {id:string;cardCode:string;status:string;message:string;}
@Injectable({providedIn:'root'})
export class LocalCardBridgeClient {
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);
 private readonly url='http://127.0.0.1:8765';
 private async local<T>(path:string,token:string,body?:unknown):Promise<T>{
  let response:Response;
  try{response=await fetch(this.url+path,{method:body===undefined?'GET':'POST',mode:'cors',credentials:'omit',redirect:'error',cache:'no-store',referrerPolicy:'no-referrer',headers:{Authorization:'Bearer '+token,...(body===undefined?{}:{'Content-Type':'application/json'})},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(body===undefined?5000:60000)});}
  catch{throw new Error(body===undefined?'Không kết nối được dịch vụ thẻ cục bộ. Mở DesktopLauncher và kiểm tra mã ở tab Kết nối web.':'Chưa nhận kết quả ghi thẻ. Giữ đúng thẻ gốc, nhập lại PIN và dùng Đối chiếu kết quả; không tạo phiếu khác.');}
  const result=await response.json();if(!response.ok)throw new Error(result.message??'Dịch vụ thẻ từ chối yêu cầu.');return result as T;
 }
 status(token:string):Promise<LocalReaderStatus>{return this.local('/bridge/status',token);}
 async write(token:string,terminalId:string,reader:string,issuanceId:string,pin:string,mode:'ISSUE'|'RECOVER'):Promise<LocalWriteResult>{
  await this.auth.refreshCsrf();const grant=await firstValueFrom(this.http.post<{token:string}>('/api/v1/bridge/grants',{issuanceId,terminalId}));
  // PIN is intentionally only in the loopback request; never in backend HTTP requests or browser storage.
  return this.local('/bridge/issue',token,{issuanceId,grant:grant.token,reader,pin,mode});
 }
}
