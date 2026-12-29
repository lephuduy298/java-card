import {Component,OnInit,OnDestroy,inject,input,output,signal} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {AuthService} from './auth';
import {requestError} from './request-photo';
import {LocalCardBridgeClient,LocalReaderStatus} from './local-card-bridge';
import {CardAttempts} from './card-attempts';

interface AccountStatus {cardHandle:string;phoneNumber:string|null;userId:number|null;username:string|null;state:string;error:string|null;}
@Component({selector:'app-card-account',imports:[FormsModule],styleUrl:'./card-account.css',template:`
 <section class="panel" aria-label="Tài khoản ứng dụng">
  <div class="panel-heading"><h2>Tài khoản ứng dụng</h2><button class="button-quiet" (click)="load()" [disabled]="busy()">Làm mới tài khoản</button></div>
  @if(error()){<p class="error-message" role="alert">{{error()}}</p>}@if(message()){<p class="notice" role="status">{{message()}}</p>}
  @if(account();as a){
   <div class="account-summary">
    <p><span>Số điện thoại:</span><strong>{{a.phoneNumber||'Chưa có'}}</strong></p>
    <p><span>Trạng thái:</span><strong class="account-state" [class.account-state-active]="a.state==='ACTIVE'">{{stateName(a.state)}}</strong></p>
    @if(a.username){<p><span>Tên đăng nhập:</span><strong>{{a.username}}</strong></p>}
   </div>
   @if(a.error&&!a.userId){<p class="error-message">Thẻ đã phát hành. Cấp tài khoản chưa hoàn tất: {{a.error}}</p>}
   @if(initialCodeLoading()){<p class="notice" role="status">Đang tạo mã kích hoạt…</p>}
   @if(code()){
    <div class="notice account-code" [class.account-code-expired]="issuedPurpose==='ACTIVATE'&&codeRemaining()===0" role="status" [attr.aria-label]="issuedPurpose==='ACTIVATE'?'Mã kích hoạt':'Mã khôi phục'">
     <div class="account-code-heading"><span>Mã {{issuedPurpose==='ACTIVATE'?'kích hoạt':'khôi phục'}}</span><button class="button-quiet" (click)="hideCode()">Ẩn mã</button></div>
     <strong class="account-code-value" [class.activation-code-value]="issuedPurpose==='ACTIVATE'">{{code()}}</strong>
     @if(issuedPurpose==='ACTIVATE'){
      <div class="account-code-expiry"><span>{{codeRemaining()===0?'Đã hết hạn':'Còn hiệu lực'}}</span><span class="account-code-countdown" role="timer" aria-live="off" aria-label="Thời gian còn lại của mã kích hoạt">{{countdownLabel()}}</span></div>
      @if(codeRemaining()===0){<p class="account-code-expired-message" role="alert">Mã kích hoạt đã hết hạn. Bấm “Cấp mã kích hoạt mới” để lấy mã khác.</p>}
     }@else{<p>Khách dùng SĐT và mã để tự đặt mật khẩu trên app/web. Mã có hạn 24 giờ và sẽ ẩn khỏi màn hình sau 60 giây.</p>}
    </div>
   }
   <div class="request-actions account-actions">
    @if(!a.userId){<button class="button-primary" (click)="enroll()" [disabled]="busy()||!a.phoneNumber">Cấp tài khoản ứng dụng</button>}
    @if(a.state==='PENDING_ACTIVATION'){<button class="button-secondary" (click)="requestCode('ACTIVATE')" [disabled]="busy()">Cấp mã kích hoạt mới</button>}
    @if(a.state==='ACTIVE'){<button class="button-secondary" (click)="requestCode('RESET')" [disabled]="busy()">Cấp mã khôi phục mật khẩu</button>}
    @if(allowPhoneChange()){<button class="button-quiet" (click)="openPhone()" [disabled]="busy()||phoneOpen()" [attr.aria-expanded]="phoneOpen()">{{a.phoneNumber?'Đổi số điện thoại':'Bổ sung số điện thoại'}}</button>}
   </div>
   @if(!a.phoneNumber){<p class="muted">Cập nhật SĐT lên thẻ và xác nhận trước khi cấp tài khoản.</p>}
  }
  @if(codePurpose()==='RESET'){
   <div class="notice" role="alert"><p>Đã xác minh đúng chủ tài khoản trước khi cấp mã khôi phục? Mã khôi phục cũ sẽ hết hiệu lực.</p><button class="button-primary" (click)="issueCode()" [disabled]="busy()">Xác nhận cấp mã</button> <button class="button-quiet" (click)="codePurpose.set('')" [disabled]="busy()">Hủy</button></div>
  }
  @if(phoneOpen()){
   <form (ngSubmit)="changePhone()" class="phone-change-form" aria-label="Cập nhật số điện thoại">
    <div class="phone-change-heading">
     <h3>{{account()?.phoneNumber?'Đổi số điện thoại':'Bổ sung số điện thoại'}}</h3>
     <p>Đặt đúng thẻ đang mở vào đầu đọc, bấm Đọc thẻ rồi nhập số điện thoại mới.</p>
    </div>
    <div class="phone-change-fields">
     <label>SĐT mới<input name="newPhone" [(ngModel)]="newPhone" type="tel" inputmode="tel" autocomplete="off" placeholder="Nhập số điện thoại mới" required maxlength="20" [disabled]="busy()||!!pendingPhone"></label>
    </div>
    @if(account()?.username&&account()?.username!==account()?.phoneNumber){<label class="checkbox-label"><input type="checkbox" name="changeLogin" [(ngModel)]="changeLogin" [disabled]="busy()||!!pendingPhone">Chuyển tên đăng nhập hiện tại sang SĐT mới</label>}
    <div class="phone-card-check">
     <button type="button" class="button-secondary" (click)="readPhoneCard()" [disabled]="busy()">{{readingCard()?'Đang đọc thẻ…':'Đọc thẻ'}}</button>
     @if(phoneCardVerified()){<p class="phone-card-matched" role="status">Đã đọc đúng thẻ đang mở. Giữ thẻ trên đầu đọc.</p>}
     @else{<p role="status">Chưa xác nhận thẻ. Cần đọc đúng thẻ trước khi đổi số.</p>}
    </div>
    <p class="phone-change-note">Đổi SĐT sẽ kết thúc các phiên đăng nhập. Mật khẩu, số dư và vé được giữ nguyên.</p>
    <div class="phone-change-actions">
     <button type="button" class="button-quiet" (click)="phoneOpen.set(false)" [disabled]="busy()">Đóng</button>
     @if(pendingPhone){<button type="button" class="button-primary" (click)="recoverPhone()" [disabled]="busy()||!phoneCardVerified()">Kiểm tra kết quả đổi số</button>}
     @else{<button class="button-primary" type="submit" [disabled]="busy()||!phoneCardVerified()||!newPhone.trim()">{{busy()?'Đang xử lý…':'Xác nhận ghi SĐT lên thẻ'}}</button>}
    </div>
   </form>
  }
 </section>`})
export class CardAccountComponent implements OnInit,OnDestroy {
 readonly handle=input.required<string>();readonly autoRequested=input(false);readonly allowPhoneChange=input(true);readonly confirmed=output<void>();
 readonly busy=signal(false);readonly account=signal<AccountStatus|null>(null);readonly error=signal('');readonly message=signal('');readonly code=signal('');readonly codePurpose=signal('');readonly phoneOpen=signal(false);readonly local=signal<LocalReaderStatus|null>(null);
 readonly initialCodeLoading=signal(false);private initialCodeAttempted=false;
 readonly phoneCardVerified=signal(false);readonly readingCard=signal(false);
 readonly codeRemaining=signal<number|null>(null);private codeExpiresAt:number|null=null;private expiryTimer?:ReturnType<typeof setInterval>;
 private readonly visibilityChanged=()=>this.updateCountdown();
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);private readonly bridge=inject(LocalCardBridgeClient);private readonly attempts=inject(CardAttempts);
 private poll?:ReturnType<typeof setInterval>;private conceal?:ReturnType<typeof setTimeout>;private destroyed=false;
 issuedPurpose='';newPhone='';changeLogin=false;reader='';pendingPhone='';
 ngOnInit():void{document.addEventListener('visibilitychange',this.visibilityChanged);void this.load();if(this.autoRequested())this.poll=setInterval(()=>{if(this.account()?.userId||this.account()?.error){if(this.poll)clearInterval(this.poll);}else if(!this.busy())void this.load();},3000);}
 ngOnDestroy():void{this.destroyed=true;document.removeEventListener('visibilitychange',this.visibilityChanged);if(this.poll)clearInterval(this.poll);this.hideCode();}
 stateName(state:string):string{if(state==='NOT_ISSUED'&&this.autoRequested()&&!this.account()?.error)return 'Đang cấp tài khoản';return ({NOT_ISSUED:'Chưa cấp',PENDING_ACTIVATION:'Chờ kích hoạt',ACTIVE:'Đang sử dụng',DISABLED:'Đang ngưng'} as Record<string,string>)[state]??state;}
 private endpoint():string{return '/api/v1/admin/cards/'+encodeURIComponent(this.handle())+'/account';}
 async load():Promise<void>{if(this.busy())return;try{const a=await firstValueFrom(this.http.get<AccountStatus>(this.endpoint()));if(!this.destroyed){this.account.set(a);await this.issueInitialCode(a);}}catch(e){if(!this.destroyed)this.error.set(requestError(e));}}
 private async issueInitialCode(account:AccountStatus):Promise<void>{
  if(this.destroyed||!this.autoRequested()||!this.auth.hasRole('ADMIN')||this.initialCodeAttempted||this.busy()||!account.userId||account.state!=='PENDING_ACTIVATION')return;
  // A lost response must not make polling or refresh rotate an unseen code repeatedly.
  this.initialCodeAttempted=true;this.initialCodeLoading.set(true);
  try{await this.generateCode('ACTIVATE');}finally{this.initialCodeLoading.set(false);}
 }
 hideCode():void{if(this.conceal)clearTimeout(this.conceal);if(this.expiryTimer)clearInterval(this.expiryTimer);this.expiryTimer=undefined;this.codeExpiresAt=null;this.codeRemaining.set(null);this.code.set('');}
 countdownLabel():string{const remaining=this.codeRemaining()??0;return String(Math.floor(remaining/60)).padStart(2,'0')+':'+String(remaining%60).padStart(2,'0');}
 private updateCountdown():void{if(this.codeExpiresAt===null)return;const remaining=Math.max(0,Math.ceil((this.codeExpiresAt-Date.now())/1000));this.codeRemaining.set(remaining);if(remaining===0&&this.expiryTimer){clearInterval(this.expiryTimer);this.expiryTimer=undefined;}}
 async requestCode(purpose:string):Promise<void>{if(this.busy())return;this.hideCode();this.codePurpose.set('');if(purpose==='ACTIVATE'){this.initialCodeAttempted=true;await this.generateCode(purpose);}else this.codePurpose.set(purpose);}
 async enroll():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');this.message.set('');try{await this.auth.refreshCsrf();this.account.set(await firstValueFrom(this.http.post<AccountStatus>(this.endpoint(),{})));this.message.set(this.autoRequested()?'Đã cấp tài khoản.':'Đã cấp tài khoản. Cấp mã kích hoạt để bàn giao cho khách.');}catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}const account=this.account();if(account)await this.issueInitialCode(account);}
 async issueCode():Promise<void>{if(this.busy()||!this.codePurpose())return;const purpose=this.codePurpose();this.codePurpose.set('');await this.generateCode(purpose);}
 private async generateCode(purpose:string):Promise<void>{
  this.hideCode();this.busy.set(true);this.error.set('');
  try{
   await this.auth.refreshCsrf();const r=await firstValueFrom(this.http.post<{code:string;expiresAt:string}>(this.endpoint()+'/codes',{purpose}));
   const expiresAt=Date.parse(r.expiresAt);if(purpose==='ACTIVATE'&&!Number.isFinite(expiresAt))throw new Error('Chưa đọc được thời hạn mã kích hoạt. Vui lòng cấp mã mới.');
   if(!this.destroyed){
    this.issuedPurpose=purpose;this.code.set(r.code);
    if(purpose==='ACTIVATE'){this.codeExpiresAt=expiresAt;this.updateCountdown();if((this.codeRemaining()??0)>0)this.expiryTimer=setInterval(()=>this.updateCountdown(),1000);}
    else this.conceal=setTimeout(()=>this.hideCode(),60000);
   }
  }catch(e){this.error.set(requestError(e));}finally{this.busy.set(false);}
 }
 openPhone():void{this.hideCode();this.error.set('');this.message.set('');this.phoneCardVerified.set(false);this.phoneOpen.set(true);if(!this.pendingPhone)this.newPhone='';}
 private async verifyPhoneCard():Promise<void>{
  this.phoneCardVerified.set(false);this.reader='';this.local.set(null);
  const st=await this.bridge.status();const reader=st.readers[0];
  if(!reader)throw new Error(st.busy?'Đầu đọc đang bận. Chờ thao tác hiện tại kết thúc rồi đọc lại.':'Chưa tìm thấy đầu đọc. Kiểm tra kết nối rồi bấm Đọc thẻ.');
  const id=crypto.randomUUID();const result=await this.bridge.cardAction(st.terminalId,id,this.handle(),{kind:'READ_CARD'},reader,'PREVIEW','','',null);
  if(result.id!==id||result.status!=='READ'||result.cardHandle!==this.handle())throw new Error('Thẻ trên đầu đọc khác thẻ đang mở. Đặt đúng thẻ rồi bấm Đọc thẻ.');
  this.reader=reader;this.local.set(st);this.phoneCardVerified.set(true);
 }
 async readPhoneCard():Promise<void>{
  if(this.busy())return;this.busy.set(true);this.readingCard.set(true);this.error.set('');
  try{await this.verifyPhoneCard();const st=this.local()!;const settled=await this.attempts.settle(this.handle(),st.terminalId,this.reader);if(settled.some(r=>r.id===this.pendingPhone))this.pendingPhone='';if(settled.length)this.confirmed.emit();}
  catch(e){this.phoneCardVerified.set(false);this.error.set(requestError(e));}
  finally{this.readingCard.set(false);this.busy.set(false);await this.load();}
 }
 private async acceptPhone(id:string,mode:'SUBMIT'|'RECOVER'):Promise<void>{const st=this.local();if(!st||!this.reader)throw new Error('Chưa kết nối đầu đọc. Kiểm tra kết nối rồi thử lại.');const r=await this.bridge.cardAction(st.terminalId,id,this.handle(),{kind:'PROFILE'},this.reader,mode,'','',null);if(r.id!==id||r.status!=='CONFIRMED')throw new Error('Chưa xác nhận kết quả đổi số.');this.pendingPhone='';this.phoneOpen.set(false);this.message.set('Đã cập nhật SĐT trên thẻ và tài khoản. Khách đăng nhập lại bằng tên đăng nhập hiện hành và mật khẩu đang dùng.');this.confirmed.emit();}
 async changePhone():Promise<void>{
  if(this.busy()||this.pendingPhone||!this.phoneCardVerified()||!this.newPhone.trim())return;this.busy.set(true);this.error.set('');let id='';
  try{await this.verifyPhoneCard();id=crypto.randomUUID();this.pendingPhone=id;await this.auth.refreshCsrf();await firstValueFrom(this.http.post('/api/v1/admin/cards/'+this.handle()+'/phone-changes',{id,phoneNumber:this.newPhone,changeLogin:this.changeLogin}));await this.acceptPhone(id,'SUBMIT');}
  catch(e){this.phoneCardVerified.set(false);if(id&&await this.attempts.discard('card-operations',id))this.pendingPhone='';this.error.set(requestError(e));}
  finally{this.busy.set(false);await this.load();}
 }
 async recoverPhone():Promise<void>{if(this.busy()||!this.pendingPhone||!this.phoneCardVerified())return;this.busy.set(true);this.error.set('');try{await this.verifyPhoneCard();const id=this.pendingPhone;if(await this.attempts.discard('card-operations',id)){this.pendingPhone='';this.message.set('Lần trước chưa ghi thẻ và đã được hủy. Kiểm tra thông tin rồi xác nhận lại.');}else await this.acceptPhone(id,'RECOVER');}catch(e){this.phoneCardVerified.set(false);this.error.set(requestError(e));}finally{this.busy.set(false);await this.load();}}
}
