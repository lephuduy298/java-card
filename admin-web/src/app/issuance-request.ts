import {CardAccountComponent} from './card-account';
import {Component,inject,signal,OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {RouterLink,Router,ActivatedRoute} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
import {readRequestPhoto,requestError} from './request-photo';
import {LocalCardBridgeClient,LocalReaderStatus} from './local-card-bridge';
interface IssuedCard {id:string;cardHandle:string;phoneNumber?:string|null;accountRequested?:boolean;cardCode:string;fullName:string;photoDigest:string|null;pinChangeRequired:boolean;status?:string;}
@Component({imports:[FormsModule,RouterLink,CardAccountComponent],templateUrl:'./issuance-request.html',styleUrl:'./issuance-request.css'})
export class IssuanceRequestComponent implements OnInit {
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);private readonly bridge=inject(LocalCardBridgeClient);
 private readonly router=inject(Router);private readonly route=inject(ActivatedRoute);
 reader='';name='';phoneNumber='';createAccount=false;birth='2000-01-01';priority=0;photo:string|null=null;
 readonly localStatus=signal<LocalReaderStatus|null>(null);readonly finished=signal(false);readonly writeMessage=signal('');
 readonly photoUnavailable=signal(false);readonly busy=signal(false);readonly error=signal('');readonly photoPreview=signal('');readonly created=signal<IssuedCard|null>(null);
 ngOnInit():void{if(this.route.snapshot.queryParamMap.has('request'))void this.router.navigate([],{relativeTo:this.route,queryParams:{request:null},replaceUrl:true});if(this.canWrite())void this.discover();}
 canWrite():boolean{return this.auth.hasRole('ADMIN');}
 async choose(event:Event):Promise<void>{const file=(event.target as HTMLInputElement).files?.[0];this.clearPhoto();if(!file)return;this.busy.set(true);this.error.set('');try{this.photo=await readRequestPhoto(file);this.photoPreview.set('data:'+file.type+';base64,'+this.photo);}catch(e){this.error.set(requestError(e));}finally{(event.target as HTMLInputElement).value='';this.busy.set(false);}}
 clearPhoto():void{this.photo=null;this.photoPreview.set('');}
 reset():void{this.finished.set(false);this.writeMessage.set('');this.created.set(null);this.name='';this.phoneNumber='';this.createAccount=false;this.birth='2000-01-01';this.priority=0;this.clearPhoto();this.photoUnavailable.set(false);this.error.set('');}
 async discover():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');this.localStatus.set(null);this.reader='';try{const st=await this.bridge.status();this.localStatus.set(st);this.reader=st.readers[0]??'';}catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}}
 async create():Promise<void>{
  if(this.busy()||!this.canWrite())return;this.error.set('');if(!this.phoneNumber.trim()){this.error.set('Vui lòng nhập số điện thoại.');return;}const st=this.localStatus();
  if(!st||st.busy||!this.reader){this.error.set('Kết nối dịch vụ thẻ và chọn đầu đọc trước khi phát hành.');return;}
  const request={clientRequestId:crypto.randomUUID(),fullName:this.name,birthDate:this.birth,priorityCode:this.priority,phoneNumber:this.phoneNumber,createAccount:this.createAccount,...(this.photo?{photoBase64:this.photo}:{})};
  this.busy.set(true);
  try{
   await this.auth.refreshCsrf();const card=await firstValueFrom(this.http.post<IssuedCard>('/api/v1/issuance-requests',request));
   const result=await this.bridge.write(st.terminalId,this.reader,card.id,'','ISSUE');
   if(result.status!=='CONFIRMED')throw new Error('Phát hành chưa hoàn tất. Kiểm tra thẻ trước khi thử lại.');
   this.created.set(card);this.finished.set(true);this.writeMessage.set(result.message);this.clearPhoto();
  }catch(e){
   // The browser discards its attempt. The backend keeps written-card evidence when the result is unknown.
   let confirmed:IssuedCard|null=null;
   try{await this.auth.refreshCsrf();const closed=await firstValueFrom(this.http.post<IssuedCard|null>('/api/v1/issuance-requests/'+request.clientRequestId+'/discard',{}));if(closed?.status==='CONFIRMED')confirmed=closed;}catch{/* No pending request is saved in the browser when the server is unavailable. */}
   if(confirmed){this.created.set(confirmed);this.finished.set(true);this.writeMessage.set('Thẻ đã được xác nhận phát hành. PIN ban đầu: 111111. Đổi PIN khi sử dụng lần đầu.');this.clearPhoto();}
   else{this.created.set(null);this.finished.set(false);this.error.set(requestError(e));}
  }finally{this.busy.set(false);}
 }
}
