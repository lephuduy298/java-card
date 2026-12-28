import {Component,inject,signal} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {FormsModule} from '@angular/forms';
import {ActivatedRoute,RouterLink} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';

@Component({imports:[FormsModule,RouterLink],templateUrl:'./account-code.html',styleUrl:'./account-code.css'})
export class AccountCodeComponent {
 private readonly http=inject(HttpClient);private readonly auth=inject(AuthService);readonly purpose=inject(ActivatedRoute).snapshot.queryParamMap.get('purpose')==='RESET'?'RESET':'ACTIVATE';
 phone='';code='';password='';confirmation='';readonly busy=signal(false);readonly error=signal('');readonly success=signal(false);
 readonly showPassword=signal(false);readonly showConfirmation=signal(false);
 validCode():boolean{return (this.purpose==='ACTIVATE'?/^(?:[0-9]{6}|[a-fA-F0-9]{24})$/:/^[a-fA-F0-9]{24}$/).test(this.code.trim());}
 passwordError():string{if(!this.password)return '';if(this.password.length<8)return `Mật khẩu chưa đủ 8 ký tự (hiện có ${this.password.length}).`;if(new TextEncoder().encode(this.password).length>72)return 'Mật khẩu quá dài. Vui lòng rút ngắn mật khẩu.';return '';}
 valid():boolean{return !!this.phone.trim()&&this.validCode()&&this.password.length>=8&&!this.passwordError()&&this.password===this.confirmation;}
 async submit():Promise<void>{if(this.busy()||!this.valid())return;this.busy.set(true);this.error.set('');try{await this.auth.refreshCsrf();await firstValueFrom(this.http.post('/api/v1/auth/account-code',{phoneNumber:this.phone,code:this.code,password:this.password,confirmation:this.confirmation,purpose:this.purpose}));this.success.set(true);this.code='';}catch(e){this.error.set(errorMessage(e));}finally{this.password='';this.confirmation='';this.busy.set(false);}}
}
