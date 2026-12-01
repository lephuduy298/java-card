import {Component,inject,input,signal,OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {readRequestPhoto,requestError} from './request-photo';
interface Snapshot {revision:number;fullName:string;birthDate:string;priorityCode:number;photoLength:number;observedAt:string;}
interface Operation {id:string;kind:string;expectedRevision:number;fullName:string|null;birthDate:string|null;priorityCode:number|null;status:string;createdAt:string;createdBy:string;}
@Component({selector:'app-card-maintenance',imports:[DatePipe,FormsModule],template:`
<section class="panel maintenance-panel"><div class="panel-heading"><h2>Hồ sơ hiện tại đã xác nhận</h2><button class="button-secondary" (click)="load()" [disabled]="busy()">Làm mới hồ sơ</button></div>
@if(error()){<p class="error-message" role="alert">{{error()}}</p>}
@if(masked()){<p class="muted">Hồ sơ và phiếu cập nhật được ẩn theo quyền tài khoản.</p>}
@if(snapshot();as s){
<dl class="card-detail"><div><dt>Họ tên</dt><dd>{{s.fullName}}</dd></div><div><dt>Ngày sinh</dt><dd>{{s.birthDate|date:'dd/MM/yyyy'}}</dd></div><div><dt>Phiên bản trạng thái</dt><dd>{{s.revision}}</dd></div><div><dt>Ảnh trên thẻ</dt><dd>{{s.photoLength}} byte · không hiển thị ảnh chủ thẻ</dd></div><div><dt>Quan sát gần nhất</dt><dd>{{s.observedAt|date:'dd/MM/yyyy HH:mm:ss':'+0700'}}</dd></div></dl>
@if(canWrite()){
<h3>Đề nghị cập nhật hồ sơ tại quầy</h3><p class="muted">Tạo phiếu rồi mang đúng thẻ đến JavaFX. Hồ sơ hiện tại chỉ đổi sau khi quầy ghi và đọc lại thành công.</p>
<form class="maintenance-form" (ngSubmit)="create()"><label>Họ tên<input name="name" [(ngModel)]="name" required maxlength="120" [disabled]="busy()||!!profileRetry()||!!photoRetry()"></label><label>Ngày sinh<input name="birth" type="date" [(ngModel)]="birth" required [disabled]="busy()||!!profileRetry()||!!photoRetry()"></label><label>Đối tượng<select name="priority" [(ngModel)]="priority" [disabled]="busy()||!!profileRetry()||!!photoRetry()"><option [ngValue]="0">Bình thường</option><option [ngValue]="1">Học sinh</option><option [ngValue]="2">Sinh viên</option><option [ngValue]="3">Người cao tuổi</option></select></label><button class="button-primary" [disabled]="busy()||hasPending()||!!photoRetry()" type="submit">{{profileRetry()?'Gửi lại cùng phiếu hồ sơ':'Tạo phiếu cập nhật'}}</button></form>
@if(profileRetry()){<p class="notice">Chưa nhận kết quả phiếu {{profileRetry()}}; gửi lại cùng nội dung hoặc làm mới để đối chiếu.</p>}@if(hasPending()){<p class="muted">Thẻ đang có phiếu chờ. Hoàn tất tại quầy trước khi tạo phiếu khác.</p>}}
@if(canWrite()){
<h3>Đề nghị thay ảnh tại quầy</h3><form class="web-request-form" (ngSubmit)="createPhoto()"><label>Ảnh mới JPEG/PNG<input type="file" accept="image/jpeg,image/png" (change)="choosePhoto($event)" [disabled]="busy()||hasPending()||!!photoRetry()||!!profileRetry()"></label>
@if(photoPreview()){<img class="request-photo-preview" [src]="photoPreview()" alt="Ảnh đề nghị ghi vào thẻ">}
<p class="muted">Ảnh được lưu tạm để chuyển tới quầy và xóa khỏi bảng tác nghiệp khi xác nhận ghi ảnh. PIN nhập trực tiếp tại JavaFX.</p>
@if(photoRetry()){<p class="notice">Chưa nhận kết quả phiếu {{photoRetry()}}. Bấm lại để gửi cùng nội dung hoặc làm mới danh sách để đối chiếu.</p>}
<button class="button-primary" type="submit" [disabled]="busy()||hasPending()||!photo||!!profileRetry()">{{photoRetry()?'Gửi lại cùng phiếu ảnh':'Tạo phiếu thay ảnh'}}</button></form>}
<h3>Phiếu cập nhật gần đây</h3><div class="table-scroll"><table><thead><tr><th>Nghiệp vụ</th><th>Nội dung đề nghị</th><th>Trạng thái</th><th>Mã phiếu dùng tại JavaFX</th></tr></thead><tbody>@for(o of operations();track o.id){<tr><td>{{kindLabel(o.kind)}}</td><td>{{o.kind==='PROFILE'?o.fullName:'Không hiển thị dữ liệu nhạy cảm'}}</td><td>{{o.status==='CONFIRMED'?'Đã xác nhận':'Chờ quầy / cần đối chiếu'}}</td><td class="technical-value">{{o.id}}</td></tr>}@empty{<tr><td colspan="4">Chưa có phiếu cập nhật.</td></tr>}</tbody></table></div>
<p class="muted">Chứng cứ: quầy báo cáo, chưa có chữ ký thẻ. Thông tin phát hành phía trên được giữ làm lịch sử.</p>}
</section>`})
export class CardMaintenanceComponent implements OnInit {
 readonly handle=input.required<string>();private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);
 readonly snapshot=signal<Snapshot|null>(null);readonly operations=signal<Operation[]>([]);readonly busy=signal(false);readonly error=signal('');readonly masked=signal(false);
 name='';birth='';priority=0;readonly profileRetry=signal('');private profileRequest:{id:string;cardHandle:string;kind:string;expectedRevision:number;fullName:string;birthDate:string;priorityCode:number}|null=null;photo:string|null=null;readonly photoPreview=signal('');readonly photoRetry=signal('');private photoRequest:{id:string;cardHandle:string;expectedRevision:number;photoBase64:string}|null=null;
 canWrite():boolean{return this.auth.hasRole('ADMIN')||this.auth.hasRole('OPERATOR');}
 hasPending():boolean{return this.operations().some(o=>o.status!=='CONFIRMED');}
 kindLabel(k:string):string{return ({PROFILE:'Hồ sơ',PHOTO:'Ảnh',PIN:'Đổi PIN'} as Record<string,string>)[k]??k;}
 ngOnInit():void{void this.load();}
 async load():Promise<void>{if(this.busy())return;this.busy.set(true);this.error.set('');try{await this.fetch();}catch(e){this.error.set(errorMessage(e));}finally{this.busy.set(false);}}
 private async fetch():Promise<void>{const r=await firstValueFrom(this.http.get<{snapshot?:Snapshot;operations?:Operation[];masked?:boolean}>('/api/v1/cards/by-handle/'+this.handle()+'/maintenance'));this.masked.set(!!r.masked);this.snapshot.set(r.snapshot??null);this.operations.set(r.operations??[]);if(r.snapshot){this.name=r.snapshot.fullName;this.birth=r.snapshot.birthDate;this.priority=r.snapshot.priorityCode;}}
 async create():Promise<void>{const s=this.snapshot();if(!s||this.busy())return;this.busy.set(true);this.error.set('');this.profileRequest??={id:crypto.randomUUID(),cardHandle:this.handle(),kind:'PROFILE',expectedRevision:s.revision,fullName:this.name,birthDate:this.birth,priorityCode:this.priority};
 try{await this.auth.refreshCsrf();await firstValueFrom(this.http.post('/api/v1/card-operations',this.profileRequest));this.profileRequest=null;this.profileRetry.set('');await this.fetch();}
 catch(e){this.error.set(requestError(e));if((e as {status?:number}).status===400){this.profileRequest=null;this.profileRetry.set('');}else this.profileRetry.set(this.profileRequest?.id??'');}finally{this.busy.set(false);}}

 async choosePhoto(event:Event):Promise<void>{const file=(event.target as HTMLInputElement).files?.[0];this.photo=null;this.photoPreview.set('');if(!file)return;this.busy.set(true);this.error.set('');try{this.photo=await readRequestPhoto(file);this.photoPreview.set('data:'+file.type+';base64,'+this.photo);}catch(e){this.error.set(requestError(e));(event.target as HTMLInputElement).value='';}finally{(event.target as HTMLInputElement).value='';this.busy.set(false);}}
 async createPhoto():Promise<void>{const s=this.snapshot();if(!s||!this.photo||this.busy())return;this.busy.set(true);this.error.set('');this.photoRequest??={id:crypto.randomUUID(),cardHandle:this.handle(),expectedRevision:s.revision,photoBase64:this.photo};
 try{await this.auth.refreshCsrf();await firstValueFrom(this.http.post('/api/v1/card-photo-requests',this.photoRequest));this.photoRequest=null;this.photo=null;this.photoPreview.set('');this.photoRetry.set('');await this.fetch();}
 catch(e){this.error.set(requestError(e));if((e as {status?:number}).status===400){this.photoRequest=null;this.photoRetry.set('');}else this.photoRetry.set(this.photoRequest?.id??'');}finally{this.busy.set(false);}}

}
