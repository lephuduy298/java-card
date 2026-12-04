import {Component,inject,input,signal,OnInit,output} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {AuthService} from './auth';
import {LocalCardBridgeClient,LocalReaderStatus,LocalBridgeError} from './local-card-bridge';
interface PendingTopUp {requestId:string;cardHandle:string;amount:number;terminalId:string;dispatched?:boolean;}
@Component({selector:'app-web-top-up',imports:[FormsModule],template:`
@if(canWrite()){
 <section aria-label="Nạp tiền từ website"><h3>Nạp tiền vào thẻ đang kết nối</h3>
 <p class="muted">Mở JavaFX và JCIDE trên máy này. Mỗi lần nạp từ 1 đến 5.000.000 đồng; trần ví 10.000.000 đồng.</p>
 <button type="button" class="button-secondary" (click)="discover()" [disabled]="busy()">Tìm đầu đọc cục bộ</button>
 @if(local();as st){<p>{{st.busy?'Đầu đọc đang bận':'Đã kết nối quầy '+st.terminalId}}</p>@if(st.readerError){<p>{{st.readerError}}</p>}<label>Đầu đọc nạp tiền<select [(ngModel)]="reader" [disabled]="busy()">@for(r of st.readers;track r){<option [value]="r">{{r}}</option>}</select></label>}
 <div class="web-request-form"><label>Số tiền nạp trên web<input type="number" min="1" max="5000000" step="1" [(ngModel)]="amount" [disabled]="busy()||!!pending()"></label>
 <label>PIN nạp tiền<input type="password" inputmode="numeric" maxlength="6" autocomplete="off" [(ngModel)]="pin" [disabled]="busy()"></label>
 <button type="button" class="button-primary" (click)="submit(false)" [disabled]="busy()||!!pending()||!local()||local()?.busy||!reader">Nạp tiền từ web</button>
 @if(pending();as p){<p class="notice">Giao dịch {{p.requestId}}: {{p.dispatched===false?'chưa gửi tới bridge; có thể tiếp tục cùng yêu cầu.':'cần đối chiếu. Giữ đúng thẻ và journal; không tạo giao dịch mới. Có thể đối chiếu không PIN khi kết quả đã lưu.'}}</p><button type="button" class="button-secondary" (click)="submit(true)" [disabled]="busy()||!local()||local()?.busy">{{p.dispatched===false?'Tiếp tục yêu cầu chưa gửi':'Đối chiếu nạp tiền web'}}</button>}
 </div>@if(message()){<p role="status">{{message()}}</p>}@if(error()){<p role="alert" class="error-message">{{error()}}</p>}
 </section>
}`})
export class WebTopUpComponent implements OnInit {
 readonly handle=input.required<string>();readonly confirmed=output<void>();
 private readonly bridge=inject(LocalCardBridgeClient);private readonly auth=inject(AuthService);
 readonly local=signal<LocalReaderStatus|null>(null);readonly pending=signal<PendingTopUp|null>(null);
 readonly busy=signal(false);readonly error=signal('');readonly message=signal('');reader='';amount=100000;pin='';
 private key():string{return 'transport-topup:'+this.auth.user()?.username+':'+this.handle();}
 canWrite():boolean{return this.auth.hasRole('ADMIN')||this.auth.hasRole('OPERATOR');}
 ngOnInit():void{if(!this.canWrite())return;try{const raw=sessionStorage.getItem(this.key());if(raw){const p=JSON.parse(raw) as PendingTopUp;if(p.cardHandle===this.handle()&&/^[a-f0-9-]{36}$/.test(p.requestId)&&Number.isInteger(p.amount)&&p.amount>=1&&p.amount<=5000000&&typeof p.terminalId==='string'){this.pending.set(p);this.amount=p.amount;}}}catch{this.error.set('Không đọc được giao dịch đã lưu. Kiểm tra đối chiếu tại JavaFX trước khi nạp.');}void this.discover();}
 async discover():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');this.local.set(null);try{const st=await this.bridge.status();this.local.set(st);this.reader=st.readers[0]??'';}catch(e){this.error.set(e instanceof Error?e.message:'Không kết nối được JavaFX.');}finally{this.busy.set(false);}}
 async submit(recover:boolean):Promise<void>{
  if(this.busy()||!this.canWrite())return;this.error.set('');this.message.set('');const st=this.local();let p=this.pending();
  if(!st||st.busy){this.error.set('Kết nối quầy và chờ đầu đọc sẵn sàng.');return;}
  if(!recover&&(!this.reader||!Number.isInteger(this.amount)||this.amount<1||this.amount>5000000||!/^[0-9]{6}$/.test(this.pin))){this.error.set('Chọn đầu đọc, số tiền nguyên đồng hợp lệ và PIN 6 chữ số.');return;}
  if(recover&&!p)return;if(p&&p.terminalId!==st.terminalId){this.error.set('Cần đúng quầy đã tạo giao dịch để đối chiếu.');return;}
  if(p?.dispatched===false&&(!this.reader||!/^[0-9]{6}$/.test(this.pin))){this.error.set('Nhập PIN 6 chữ số và chọn đầu đọc để tiếp tục yêu cầu chưa gửi.');return;}
  p??={requestId:crypto.randomUUID(),cardHandle:this.handle(),amount:this.amount,terminalId:st.terminalId,dispatched:false};
  try{sessionStorage.setItem(this.key(),JSON.stringify(p));}catch{this.error.set('Không lưu được mã giao dịch. Chưa gửi yêu cầu nạp; kiểm tra bộ nhớ trình duyệt.');return;}
  this.pending.set(p);this.busy.set(true);let secret=this.pin;this.pin='';
  try{const current=p;const mode=recover&&p.dispatched!==false?'RECOVER':'SUBMIT';const r=await this.bridge.topUp(p.terminalId,this.reader,p.requestId,p.cardHandle,p.amount,secret,mode,()=>{const dispatched={...current,dispatched:true};sessionStorage.setItem(this.key(),JSON.stringify(dispatched));this.pending.set(dispatched);});
   if(r.id!==p.requestId||r.amount!==p.amount||!['SUCCESS','REJECTED'].includes(r.status))throw new Error('Kết quả chưa khớp giao dịch. Giữ mã để đối chiếu.');
   sessionStorage.removeItem(this.key());this.pending.set(null);this.message.set(r.message+' Số dư xác nhận: '+new Intl.NumberFormat('vi-VN').format(r.balanceAfter)+' đ.');this.confirmed.emit();
  }catch(e){if(e instanceof LocalBridgeError&&e.safeToSubmit&&(!recover||p.dispatched===false)){const unsent={...p,dispatched:false};try{sessionStorage.setItem(this.key(),JSON.stringify(unsent));this.pending.set(unsent);}catch{/* Keep the conservative dispatched state when storage fails. */}}this.error.set(e instanceof Error?e.message:'Chưa xác nhận kết quả. Đối chiếu trước khi nạp tiếp.');}finally{secret='';this.pin='';this.busy.set(false);}
 }
}
