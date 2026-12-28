import {Component,ElementRef,inject,input,signal,output,OnInit,viewChild} from '@angular/core';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {AuthService} from './auth';
import {CardActionSpec,CardActionResult,LocalCardBridgeClient,LocalReaderStatus} from './local-card-bridge';
import {money} from './w2-shared';
import {CardAttempts} from './card-attempts';
import {passActionLabel} from './pass-action';
interface Confirmation {terminalId:string;reader:string;scope:number;start:string|null;fee:number|null;previewId:string|null;cash:boolean;}
@Component({selector:'app-web-card-action',imports:[FormsModule,DatePipe],templateUrl:'./web-card-action.html',styleUrls:['./issuance-request.css','./web-top-up.css','./web-card-action.css']})
export class WebCardActionComponent implements OnInit {
 readonly handle=input.required<string>();readonly kind=input.required<'PASS'|'RESET_PIN'|'UNLOCK_PIN'>();readonly confirmed=output<void>();readonly topUpRequested=output<void>();
 private readonly attempts=inject(CardAttempts);private readonly auth=inject(AuthService);private readonly bridge=inject(LocalCardBridgeClient);private readonly confirmationDialog=viewChild<ElementRef<HTMLDialogElement>>('confirmationDialog');
 readonly confirmation=signal<Confirmation|null>(null);readonly local=signal<LocalReaderStatus|null>(null);readonly busy=signal(false);readonly error=signal('');readonly message=signal('');readonly insufficient=signal(false);readonly preview=signal<CardActionResult|null>(null);
 readonly money=money;readonly products=['Xe buýt · BUS30','Tàu điện · MET30','Liên tuyến · ALL30'];readonly codes=['BUS30','MET30','ALL30'];readonly names=['Xe buýt','Tàu điện','Liên tuyến'];
 reader='';scope=1;payment:'WALLET'|'CASH'='WALLET';
 today():string{return new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Ho_Chi_Minh',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());}
 canWrite():boolean{return this.auth.hasRole('ADMIN');}
 ngOnInit():void{if(this.canWrite())void this.discover();}
 async discover():Promise<void>{
  if(this.busy()||!this.canWrite())return;this.busy.set(true);this.local.set(null);this.error.set('');
  try{const st=await this.bridge.status();this.local.set(st);this.reader=st.readers.includes(this.reader)?this.reader:st.readers[0]??'';await this.attempts.settle(this.handle(),st.terminalId,this.reader);}catch(e){this.error.set(e instanceof Error?e.message:'Không kết nối được dịch vụ thẻ.');}finally{this.busy.set(false);}
  if(this.kind()==='PASS'&&this.reader&&!this.local()?.busy&&!this.error())await this.readPass();
 }
 quote(scope=this.scope){return this.preview()?.quotes?.[scope-1];}
 booking():{start:string;end:string}|null{
  const preview=this.preview();if(!preview)return null;let start=preview.bookingDate??this.today();
  const addDays=(day:string,days:number):string|null=>{if(!/^\d{4}-\d{2}-\d{2}$/.test(day))return null;const value=new Date(day+'T00:00:00Z');if(!Number.isFinite(value.getTime())||value.toISOString().slice(0,10)!==day)return null;value.setUTCDate(value.getUTCDate()+days);return value.toISOString().slice(0,10);};
  if(!addDays(start,0))return null;for(const period of preview.passes??[])if((period.scope&this.scope)!==0&&period.end>=start){const next=addDays(period.end,1);if(!next)return null;start=next;}const end=addDays(start,29);return end&&end<='2099-12-31'?{start,end}:null;
 }
 actionVerb():string{return passActionLabel(this.scope,this.preview()?.passes??[],this.preview()?.bookingDate??this.today());}
 selectScope(scope:number):void{if(this.busy())return;this.scope=scope;this.insufficient.set(false);this.message.set('');}
 selectPayment(payment:'WALLET'|'CASH'):void{if(this.busy())return;this.payment=payment;this.insufficient.set(false);this.message.set('');}
 async readPass(preserveMessage=false):Promise<void>{
  const st=this.local();if(this.busy()||!this.canWrite())return;
  if(!st||st.busy||!this.reader){this.error.set('Chọn đầu đọc đang có đúng thẻ.');return;}this.busy.set(true);this.error.set('');if(!preserveMessage){this.message.set('');this.insufficient.set(false);}this.preview.set(null);
  try{await this.attempts.settle(this.handle(),st.terminalId,this.reader);const requestId=crypto.randomUUID();const r=await this.bridge.cardAction(st.terminalId,requestId,this.handle(),{kind:'READ_PASS'},this.reader,'PREVIEW','','',null);if(r.id!==requestId||r.status!=='PREVIEW'||!r.previewId||r.quotes?.length!==3)throw new Error('Chưa đọc được giá và kỳ vé. Vui lòng thử lại.');this.preview.set(r);}
  catch(e){this.error.set(e instanceof Error?e.message:'Không đọc được thẻ.');}finally{this.busy.set(false);}
 }
 async requestSubmit():Promise<void>{
  if(this.busy()||!this.canWrite())return;
  const st=this.local(),period=this.booking(),quote=this.quote();if(!st||st.busy||!this.reader){this.error.set('Kết nối quầy và đầu đọc để tiếp tục.');return;}
  this.busy.set(true);try{const prior=await this.attempts.settle(this.handle(),st.terminalId,this.reader);if(prior.length){this.message.set(prior.map(r=>r.message).join(' '));this.confirmed.emit();if(this.kind()==='PASS'){this.busy.set(false);await this.readPass(true);}return;}}catch(e){this.error.set(e instanceof Error?e.message:'Chưa kiểm tra được giao dịch.');return;}finally{this.busy.set(false);}
  if(this.kind()==='PASS'&&(!this.preview()||!period||!quote)){this.error.set('Làm mới thẻ để xem giá và thời hạn trước khi xác nhận.');return;}
  this.confirmation.set({terminalId:st.terminalId,reader:this.reader,scope:this.scope,start:period?.start??null,fee:quote?.payable??null,previewId:this.preview()?.previewId??null,cash:this.payment==='CASH'});
  try{this.confirmationDialog()!.nativeElement.showModal();}catch{this.confirmation.set(null);this.error.set('Không mở được hộp xác nhận. Tải lại trang rồi thử lại.');}
 } cancelConfirmation():void{this.confirmationDialog()?.nativeElement.close();this.confirmation.set(null);}
 async confirmAction():Promise<void>{
  const c=this.confirmation();if(!c||this.busy())return;
  if(c.terminalId!==this.local()?.terminalId||c.reader!==this.reader||this.kind()==='PASS'&&(c.scope!==this.scope||c.start!==this.booking()?.start||c.fee!==this.quote()?.payable||c.previewId!==this.preview()?.previewId||c.cash!==(this.payment==='CASH'))){this.cancelConfirmation();this.error.set('Thông tin đã thay đổi. Vui lòng xác nhận lại.');return;}
  this.cancelConfirmation();await this.submit();
 }
 async submit():Promise<void>{
  if(this.busy()||!this.canWrite())return;const st=this.local();this.error.set('');this.message.set('');this.insufficient.set(false);
  if(!st||st.busy||!this.reader){this.error.set('Kết nối quầy và chờ đầu đọc sẵn sàng.');return;}
  if(this.kind()==='PASS'&&(!this.preview()||!this.quote()||!this.booking())){this.error.set('Làm mới thẻ trước khi xác nhận.');return;}
  const requestId=crypto.randomUUID(),action:CardActionSpec=this.kind()!=='PASS'?{kind:this.kind() as 'RESET_PIN'|'UNLOCK_PIN'}:{kind:'PASS',scope:this.scope,start:this.booking()!.start,feeConfirmed:this.payment==='CASH',expectedFee:this.quote()!.payable};this.busy.set(true);let settled=false;
  const accept=(r:CardActionResult)=>{if(r.id!==requestId||!(this.kind()!=='PASS'?['CONFIRMED']:['SUCCESS','REJECTED']).includes(r.status))throw new Error('Chưa xác nhận được kết quả trên thẻ.');this.preview.set(null);this.insufficient.set(r.reason==='INSUFFICIENT');this.message.set(r.reason==='INSUFFICIENT'?'Số dư không đủ':r.message);this.confirmed.emit();settled=true;};
  try{accept(await this.bridge.cardAction(st.terminalId,requestId,this.handle(),action,this.reader,'SUBMIT','','',this.preview()?.previewId??null));}
  catch(e){const discarded=await this.attempts.discard(this.kind()==='PASS'?'travel-intents':'card-operations',requestId);
   if(!discarded)try{accept(await this.bridge.cardAction(st.terminalId,requestId,this.handle(),action,this.reader,'RECOVER','','',null));}catch{/* The server and bridge retain only unresolved card-write evidence. */}
   if(!settled)this.error.set(e instanceof Error?e.message:'Không hoàn tất thao tác. Vui lòng thử lại.');
  }finally{this.busy.set(false);}
  if(this.kind()==='PASS'){const error=this.error();await this.readPass(true);if(error)this.error.set(error);}
 } clearSecrets():void{this.cancelConfirmation();}
}
