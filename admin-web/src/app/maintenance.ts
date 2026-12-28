import {Component,effect,inject,input,output,signal,OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
import {readRequestPhoto,requestError} from './request-photo';
import {LocalCardBridgeClient,LocalReaderStatus} from './local-card-bridge';
import {CardAttempts} from './card-attempts';

interface Snapshot {revision:number;fullName:string;birthDate:string;priorityCode:number;photoLength:number;observedAt:string;}
interface Operation {id:string;kind:string;expectedRevision:number;fullName:string|null;birthDate:string|null;priorityCode:number|null;status:string;createdBy:string;terminalId?:string|null;}
@Component({selector:'app-card-maintenance',imports:[FormsModule],templateUrl:'./maintenance.html',styleUrls:['./issuance-request.css','./maintenance.css']})
export class CardMaintenanceComponent implements OnInit {
 readonly handle=input.required<string>();readonly confirmed=output<void>();readonly photoUrl=input<string|null>(null);readonly photoMissing=signal(false);
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);private readonly bridge=inject(LocalCardBridgeClient);private readonly attempts=inject(CardAttempts);
 readonly snapshot=signal<Snapshot|null>(null);readonly operations=signal<Operation[]>([]);readonly local=signal<LocalReaderStatus|null>(null);readonly busy=signal(false);readonly error=signal('');readonly message=signal('');readonly masked=signal(false);
 name='';birth='';priority=0;reader='';photo:string|null=null;readonly photoPreview=signal('');
 constructor(){effect(()=>{this.photoUrl();this.photoMissing.set(false);});}
 clearPhoto():void{if(this.busy())return;this.photo=null;this.photoPreview.set('');}
 canWrite():boolean{return this.auth.hasRole('ADMIN');}
 today():string{return new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Ho_Chi_Minh',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());}
 ready():boolean{return !!this.local()&&!this.local()?.busy&&!!this.reader;}
 ngOnInit():void{void this.initialize();}
 private async initialize():Promise<void>{await this.load();if(this.canWrite())await this.discover();}
 async load():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');try{await this.fetch();}catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}}
 private async fetch():Promise<void>{const r=await firstValueFrom(this.http.get<{snapshot?:Snapshot;operations?:Operation[];masked?:boolean}>('/api/v1/cards/by-handle/'+encodeURIComponent(this.handle())+'/maintenance'));this.masked.set(!!r.masked);this.snapshot.set(r.masked?null:r.snapshot??null);this.operations.set(r.masked?[]:r.operations??[]);if(r.snapshot&&!r.masked){this.name=r.snapshot.fullName;this.birth=r.snapshot.birthDate;this.priority=r.snapshot.priorityCode;}}
 async discover():Promise<void>{if(this.busy()||!this.canWrite())return;this.busy.set(true);this.error.set('');this.local.set(null);try{const st=await this.bridge.status();this.local.set(st);this.reader=st.readers[0]??'';await this.attempts.settle(this.handle(),st.terminalId,this.reader);await this.fetch();}catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}}
 async choosePhoto(event:Event):Promise<void>{const field=event.target as HTMLInputElement,file=field.files?.[0];this.photo=null;this.photoPreview.set('');if(!file||this.busy())return;this.busy.set(true);this.error.set('');try{this.photo=await readRequestPhoto(file);this.photoPreview.set('data:'+file.type+';base64,'+this.photo);}catch(e){this.error.set(requestError(e));}finally{field.value='';this.busy.set(false);}}
 async update(kind:'PROFILE'|'PHOTO'):Promise<void>{
  const snapshot=this.snapshot(),st=this.local();if(this.busy()||!this.canWrite()||!snapshot)return;this.error.set('');this.message.set('');
  if(!st||st.busy||!this.reader){this.error.set('Chọn đầu đọc đang có đúng thẻ cần cập nhật.');return;}
  const name=this.name.trim().normalize('NFC');
  if(kind==='PROFILE'){
   if(!name||new TextEncoder().encode(name).length>120||/[\u0000-\u001f\u007f]/.test(name)){this.error.set('Kiểm tra họ tên.');return;}
   if(!/^\d{4}-\d{2}-\d{2}$/.test(this.birth)||this.birth<'1900-01-01'||this.birth>this.today()){this.error.set('Ngày sinh từ 1900 đến hôm nay.');return;}
   if(!Number.isInteger(this.priority)||this.priority<0||this.priority>3){this.error.set('Vui lòng chọn đối tượng hợp lệ.');return;}
  }
  if(kind==='PHOTO'&&!this.photo){this.error.set('Chọn ảnh JPEG/PNG để cập nhật.');return;}
  const id=crypto.randomUUID();this.busy.set(true);let settled=false;
  const accept=(r:{id:string;status:string;message:string})=>{if(r.id!==id||r.status!=='CONFIRMED')throw new Error('Chưa xác nhận được cập nhật trên thẻ.');this.photo=null;this.photoPreview.set('');this.message.set(r.message);this.confirmed.emit();settled=true;};
  try{
   const prior=await this.attempts.settle(this.handle(),st.terminalId,this.reader);if(prior.length){await this.fetch();throw new Error('Thông tin thẻ đã được cập nhật. Kiểm tra lại trước khi xác nhận.');}
   await this.auth.refreshCsrf();const payload=kind==='PROFILE'?{id,cardHandle:this.handle(),kind,expectedRevision:snapshot.revision,fullName:name,birthDate:this.birth,priorityCode:this.priority}:{id,cardHandle:this.handle(),expectedRevision:snapshot.revision,photoBase64:this.photo};
   const operation=await firstValueFrom(this.http.post<Operation>(kind==='PROFILE'?'/api/v1/card-operations/counter':'/api/v1/card-photo-requests/counter',payload));if(operation.id!==id||operation.kind!==kind)throw new Error('Nội dung cập nhật chưa khớp.');
   accept(await this.bridge.cardAction(st.terminalId,id,this.handle(),{kind},this.reader,'SUBMIT','','',null));
  }catch(e){if(!await this.attempts.discard('card-operations',id))try{accept(await this.bridge.cardAction(st.terminalId,id,this.handle(),{kind},this.reader,'RECOVER','','',null));}catch{/* Reconcile only evidence of a write, without locking the draft form. */}if(!settled)this.error.set(requestError(e));}
  finally{if(settled)try{await this.fetch();}catch{this.error.set('Thẻ đã cập nhật. Bấm Làm mới để xem kết quả.');}this.busy.set(false);}
 }
}
