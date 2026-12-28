import {Component,ElementRef,inject,input,signal,OnInit,output,viewChild} from '@angular/core';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {money} from './w2-shared';
import {PassPeriod,passActionLabel} from './pass-action';

interface MyCard {card:{cardHandle:string;cardCode:string}|null;}
interface Product {scope:number;name:string;fee:number;basePrice:number;start:string;end:string;}
interface Shop {previewId:string;cardCode:string;balance:number;products:Product[];bookingDate:string;passes:PassPeriod[];}
interface Command {kind:'TOP_UP'|'PASS';cardHandle:string;body:{id:string;amount?:number;previewId?:string;scope?:number;start?:string;expectedFee?:number};}

@Component({selector:'app-customer-card-action',imports:[DatePipe,FormsModule],templateUrl:'./customer-account.html',styleUrls:['./web-top-up.css','./web-card-action.css']})
export class CustomerAccountComponent implements OnInit {
 readonly handle=input.required<string>();readonly kind=input.required<'TOP_UP'|'PASS'>();
 readonly confirmed=output<void>();readonly topUpRequested=output<void>();
 private readonly auth=inject(AuthService);private readonly http=inject(HttpClient);
 private readonly dialog=viewChild<ElementRef<HTMLDialogElement>>('confirmationDialog');
 readonly data=signal<MyCard|null>(null);readonly shop=signal<Shop|null>(null);
 readonly loading=signal(false);readonly busy=signal(false);readonly error=signal('');readonly notice=signal('');
 readonly confirmation=signal<Command|null>(null);readonly retry=signal<Command|null>(null);readonly money=money;
 readonly amounts=[100000,200000,500000,1000000];readonly codes=['BUS30','MET30','ALL30'];amount:number|null=100000;scope=1;
 private get storageKey():string{return 'transit-customer-request:'+this.auth.user()?.id;}
 ngOnInit():void {
  try{const saved=JSON.parse(sessionStorage.getItem(this.storageKey)??'null');if(saved?.body?.id&&['TOP_UP','PASS'].includes(saved.kind))this.retry.set(saved);}catch{sessionStorage.removeItem(this.storageKey);}
  void this.load();
 }
 selected():Product|undefined{return this.shop()?.products.find(p=>p.scope===this.scope);}
 actionVerb():string{const s=this.shop();return s?passActionLabel(this.scope,s.passes??[],s.bookingDate):'Đăng ký';}
 validAmount():boolean{return this.amount!==null&&Number.isInteger(this.amount)&&this.amount>=1&&this.amount<=5000000;}
 async load():Promise<void>{
  if(this.loading()||this.busy())return;this.loading.set(true);this.error.set('');this.shop.set(null);this.data.set(null);
  try{
   const data=await firstValueFrom(this.http.get<MyCard>('/api/v1/customer/card'));
   if(data.card?.cardHandle!==this.handle()){this.error.set('Thẻ liên kết đã thay đổi. Vui lòng mở lại Chi tiết thẻ.');return;}
   this.data.set(data);
   if(!this.retry())this.shop.set(await firstValueFrom(this.http.get<Shop>('/api/v1/customer/shop')));
  }catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}
 }
 prepare():void{
  const card=this.data()?.card,shop=this.shop(),product=this.selected();
  if(this.busy()||this.loading()||this.retry()||!card||!shop||card.cardHandle!==this.handle())return;
  if(this.kind()==='PASS'){
   if(!product||shop.balance<product.fee)return;
   this.confirmation.set({kind:'PASS',cardHandle:card.cardHandle,body:{id:crypto.randomUUID(),previewId:shop.previewId,scope:product.scope,start:product.start,expectedFee:product.fee}});
  }else if(this.validAmount())this.confirmation.set({kind:'TOP_UP',cardHandle:card.cardHandle,body:{id:crypto.randomUUID(),amount:this.amount!}});
  if(this.confirmation())try{this.dialog()!.nativeElement.showModal();}catch{this.confirmation.set(null);this.error.set('Không mở được hộp xác nhận. Tải lại trang rồi thử lại.');}
 }
 clearSecrets():void{this.dialog()?.nativeElement.close();this.confirmation.set(null);}
 async execute(command:Command):Promise<void>{
  if(this.busy())return;
  if(command.cardHandle!==this.data()?.card?.cardHandle||command.cardHandle!==this.handle()){this.error.set('Thẻ liên kết đã thay đổi. Giao dịch cũ không được gửi cho thẻ mới.');return;}
  try{sessionStorage.setItem(this.storageKey,JSON.stringify(command));}catch{this.error.set('Không lưu được mã giao dịch để chống gửi trùng. Cho phép lưu trữ phiên rồi thử lại.');return;}
  this.retry.set(command);this.clearSecrets();this.busy.set(true);this.error.set('');this.notice.set('');
  try{
   await this.auth.refreshCsrf();const result=await firstValueFrom(this.http.post<{id:string;status:string;message:string}>('/api/v1/customer/'+(command.kind==='TOP_UP'?'top-ups':'pass-purchases'),command.body));
   if(result.id!==command.body.id||!['SUCCESS','REJECTED','FAILED'].includes(result.status))throw new Error('Chưa xác nhận được kết quả giao dịch. Thử lại cùng giao dịch để kiểm tra.');
   this.retry.set(null);sessionStorage.removeItem(this.storageKey);
   if(result.status==='SUCCESS')this.notice.set(result.message);else this.error.set(result.message);
   this.shop.set(null);this.confirmed.emit();
  }catch(e){this.error.set(errorMessage(e));}finally{this.busy.set(false);}
 }
}
