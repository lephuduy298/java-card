import {Component,ElementRef,inject,input,output,signal,viewChild} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {label} from './w2-shared';
interface Management{status:string;version:number;reason:string;pinLocked?:boolean;baseStatus?:string;reissuePending?:boolean;}
@Component({selector:'app-card-management',imports:[FormsModule],templateUrl:'./management.html',styleUrls:['./web-top-up.css']})
export class CardManagementComponent{
 readonly pinLocked=input(false);readonly unlockRequested=output<boolean>();
 isPinLocked():boolean{return this.pinLocked()||this.state()?.pinLocked===true||this.state()?.status==='LOCKED';}
 requestUnlock(reset:boolean):void{if(this.auth.hasRole('ADMIN')&&this.state()&&this.state()?.status!=='LOST'&&!this.state()?.reissuePending&&this.isPinLocked()&&!this.busy()&&!this.loading())this.unlockRequested.emit(reset);}
 readonly confirmation=signal<{status:string;reason:string;version:number}|null>(null);private readonly confirmationDialog=viewChild<ElementRef<HTMLDialogElement>>('confirmationDialog');
 readonly cardId=input.required<string>();readonly owner=input.required<string>();private readonly http=inject(HttpClient);readonly auth=inject(AuthService);readonly state=signal<Management|null>(null);readonly error=signal('');readonly message=signal('');readonly busy=signal(false);readonly loading=signal(false);readonly editing=signal(false);status='ACTIVE';reason='';readonly statuses=['ACTIVE','SUSPENDED','LOST','RETIRED'];readonly label=label;
 canWrite():boolean{return this.auth.hasRole('ADMIN')&&this.state()?.status!=='LOST'&&!this.state()?.reissuePending&&!this.isPinLocked();}
 edit(unlock:boolean):void{if(!this.canWrite()||this.busy()||this.loading())return;this.status=unlock?'ACTIVE':this.state()?.status??'ACTIVE';this.reason='';this.message.set('');this.editing.set(true);}
 ngOnInit():void{void this.load();}
 async load():Promise<void>{if(this.loading())return;this.loading.set(true);this.error.set('');try{const state=await firstValueFrom(this.http.get<Management>(this.auth.readApi('/api/v1/cards/'+encodeURIComponent(this.cardId())+'/management')));this.state.set(state);this.status=state.status;this.reason='';}catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}}
 save():void{const state=this.state();if(this.busy()||!this.canWrite()||!state||!this.reason.trim()||this.status===state.status)return;this.confirmation.set({status:this.status,reason:this.reason.trim(),version:state.version});try{this.confirmationDialog()!.nativeElement.showModal();}catch{this.confirmation.set(null);this.error.set('Không mở được hộp xác nhận. Tải lại trang rồi thử lại.');}}
 cancelConfirmation():void{this.confirmationDialog()?.nativeElement.close();this.confirmation.set(null);}
 async confirmSave():Promise<void>{const c=this.confirmation();if(!c||this.busy()||!this.canWrite())return;if(c.version!==this.state()?.version||c.status!==this.status||c.reason!==this.reason.trim()){this.cancelConfirmation();this.error.set('Thông tin đã thay đổi. Vui lòng xác nhận lại.');return;}this.cancelConfirmation();this.busy.set(true);this.error.set('');this.message.set('');try{await this.auth.refreshCsrf();await firstValueFrom(this.http.patch('/api/v1/cards/'+encodeURIComponent(this.cardId())+'/management',{status:c.status,expectedVersion:c.version,reason:c.reason}));await this.load();this.editing.set(false);this.message.set('Đã cập nhật trạng thái quản lý.');}catch(e){const message=errorMessage(e);await this.load();this.error.set(message);}finally{this.busy.set(false);}}
}
