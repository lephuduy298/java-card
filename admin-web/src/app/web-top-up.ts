import {Component,ElementRef,inject,input,signal,viewChild,OnInit,output} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {AuthService} from './auth';
import {money} from './w2-shared';
import {requestError} from './request-photo';
import {LocalCardBridgeClient,LocalReaderStatus,LocalTopUpResult} from './local-card-bridge';
import {CardAttempts} from './card-attempts';
interface TopUpConfirmation {amount:number;terminalId:string;reader:string;}
@Component({selector:'app-web-top-up',imports:[FormsModule],templateUrl:'./web-top-up.html',styleUrls:['./issuance-request.css','./web-top-up.css']})
export class WebTopUpComponent implements OnInit {
 readonly handle=input.required<string>();readonly confirmed=output<void>();readonly cardCode=input('');readonly confirmation=signal<TopUpConfirmation|null>(null);
 private readonly confirmationDialog=viewChild<ElementRef<HTMLDialogElement>>('confirmationDialog');
 private readonly bridge=inject(LocalCardBridgeClient);private readonly attempts=inject(CardAttempts);private readonly auth=inject(AuthService);
 readonly local=signal<LocalReaderStatus|null>(null);readonly busy=signal(false);readonly error=signal('');readonly message=signal('');reader='';amount=100000;
 readonly amounts=[100000,200000,500000,1000000];readonly money=money;
 canWrite():boolean{return this.auth.hasRole('ADMIN');}
 ngOnInit():void{if(this.canWrite())void this.discover();}
 async discover():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');this.local.set(null);try{const st=await this.bridge.status();this.local.set(st);this.reader=st.readers[0]??'';await this.attempts.settle(this.handle(),st.terminalId,this.reader);}catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}}
 async requestSubmit():Promise<void>{
  if(this.busy()||!this.canWrite())return;this.error.set('');this.message.set('');const st=this.local();
  if(!st||st.busy||!this.reader){this.error.set('Chưa có đầu đọc sẵn sàng. Kiểm tra kết nối rồi thử lại.');return;}
  if(!Number.isInteger(this.amount)||this.amount<1||this.amount>5000000){this.error.set('Nhập số tiền nguyên từ 1 đến 5.000.000 đồng.');return;}
  this.busy.set(true);try{const prior=await this.attempts.settle(this.handle(),st.terminalId,this.reader);if(prior.length){this.message.set(prior.map(r=>r.message).join(' '));this.confirmed.emit();return;}}catch(e){this.error.set(requestError(e));return;}finally{this.busy.set(false);}
  this.confirmation.set({amount:this.amount,terminalId:st.terminalId,reader:this.reader});try{this.confirmationDialog()!.nativeElement.showModal();}catch{this.confirmation.set(null);this.error.set('Không mở được hộp xác nhận. Tải lại trang rồi thử lại.');}
 }
 cancelConfirmation():void{this.confirmationDialog()?.nativeElement.close();this.confirmation.set(null);}
 async confirmTopUp():Promise<void>{const c=this.confirmation();if(!c||this.busy())return;if(c.amount!==this.amount||c.terminalId!==this.local()?.terminalId||c.reader!==this.reader){this.cancelConfirmation();this.error.set('Thông tin nạp tiền đã thay đổi. Vui lòng xác nhận lại.');return;}this.cancelConfirmation();await this.submit();}
 async submit():Promise<void>{
  if(this.busy()||!this.canWrite())return;const st=this.local();if(!st||st.busy||!this.reader)return;const requestId=crypto.randomUUID(),amount=this.amount;this.busy.set(true);this.error.set('');this.message.set('');let settled=false;
  const accept=(r:LocalTopUpResult)=>{if(r.id!==requestId||r.amount!==amount||!['SUCCESS','REJECTED'].includes(r.status))throw new Error('Chưa xác nhận được kết quả nạp tiền.');this.message.set(r.message+' Số dư: '+money(r.balanceAfter));this.confirmed.emit();settled=true;};
  try{await this.attempts.settle(this.handle(),st.terminalId,this.reader);accept(await this.bridge.topUp(st.terminalId,this.reader,requestId,this.handle(),amount,'SUBMIT'));}
  catch(e){if(!await this.attempts.discard('top-ups',requestId))try{accept(await this.bridge.topUp(st.terminalId,this.reader,requestId,this.handle(),amount,'RECOVER'));}catch{/* Keep only unresolved card-write evidence in the bridge/server. */}if(!settled)this.error.set(requestError(e));}
  finally{this.busy.set(false);}
 }
}
