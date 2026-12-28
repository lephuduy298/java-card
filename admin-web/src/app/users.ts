import {Component,ElementRef,inject,signal,viewChild} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {Router,RouterLink} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {User,Role,errorMessage} from './auth';
import {PagedScreen} from './w2-shared';

@Component({imports:[FormsModule,RouterLink],templateUrl:'./users.html',styleUrl:'./users.css'})
export class UsersComponent extends PagedScreen<User>{
 endpoint='/api/v1/admin/users';username='';displayName='';password='';newRole:Role='USER';readonly roles:Role[]=['ADMIN','USER'];busy=false;
 readonly cardCodes:Record<number,string>={};readonly unlinking=signal<User|null>(null);private readonly unlinkDialog=viewChild<ElementRef<HTMLDialogElement>>('unlinkDialog');
 private readonly router=inject(Router);currentPassword='';newPassword='';confirmationPassword='';
 canManage():boolean{return this.auth.hasRole('ADMIN');}
 roleName(r:Role):string{return {ADMIN:'Quản trị viên',USER:'Người dùng'}[r];}
 setRole(u:User,r:Role):void{if(this.canManage())u.roles=[r];}
 async create():Promise<void>{
  if(!this.canManage()||this.busy||!this.username.trim()||!this.displayName.trim()||this.password.length<8)return;
  this.busy=true;this.error.set('');this.message.set('');
  try{await this.auth.refreshCsrf();await firstValueFrom(this.http.post(this.endpoint,{username:this.username.trim(),displayName:this.displayName.trim(),password:this.password,roles:[this.newRole]}));this.username='';this.displayName='';await this.load();this.message.set('Đã tạo tài khoản.');}
  catch(e){this.error.set(errorMessage(e));}finally{this.password='';this.busy=false;}
 }
 async save(u:User):Promise<void>{
  if(!this.canManage()||this.busy||!u.displayName.trim()||u.roles.length!==1)return;
  this.busy=true;this.error.set('');this.message.set('');
  try{await this.auth.refreshCsrf();await firstValueFrom(this.http.patch(this.endpoint+'/'+u.id,{displayName:u.displayName.trim(),enabled:u.enabled,roles:u.roles}));await this.load();this.message.set('Đã cập nhật tài khoản.');}
  catch(e){const message=errorMessage(e);await this.load();this.error.set(message);}finally{this.busy=false;}
 }
 async link(u:User):Promise<void>{
  const cardCode=this.cardCodes[u.id]?.trim();if(!this.canManage()||this.busy||!cardCode)return;
  this.busy=true;this.error.set('');this.message.set('');
  try{await this.auth.refreshCsrf();await firstValueFrom(this.http.put(this.endpoint+'/'+u.id+'/card',{cardCode}));delete this.cardCodes[u.id];await this.load();this.message.set('Đã liên kết thẻ với tài khoản.');}
  catch(e){this.error.set(errorMessage(e));}finally{this.busy=false;}
 }
 confirmUnlink(u:User):void{if(!this.canManage()||this.busy)return;this.unlinking.set(u);this.unlinkDialog()?.nativeElement.showModal();}
 cancelUnlink():void{if(this.busy)return;this.unlinkDialog()?.nativeElement.close();this.unlinking.set(null);}
 async unlink():Promise<void>{
  const u=this.unlinking();if(!this.canManage()||!u||this.busy)return;this.busy=true;this.error.set('');this.message.set('');
  try{await this.auth.refreshCsrf();await firstValueFrom(this.http.delete(this.endpoint+'/'+u.id+'/card'));this.unlinkDialog()?.nativeElement.close();this.unlinking.set(null);await this.load();this.message.set('Đã hủy liên kết thẻ.');}
  catch(e){this.error.set(errorMessage(e));}finally{this.busy=false;}
 }
 async changePassword():Promise<void>{
  if(this.canManage()||this.busy||!this.currentPassword||this.newPassword.length<8||this.newPassword!==this.confirmationPassword)return;
  this.busy=true;this.error.set('');
  try{await this.auth.refreshCsrf();await firstValueFrom(this.http.post('/api/v1/customer/password',{currentPassword:this.currentPassword,newPassword:this.newPassword}));this.auth.user.set(null);await this.router.navigateByUrl('/login');}
  catch(e){this.error.set(errorMessage(e));}finally{this.currentPassword='';this.newPassword='';this.confirmationPassword='';this.busy=false;}
 }
}
