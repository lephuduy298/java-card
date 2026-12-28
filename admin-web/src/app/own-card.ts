import {Component,DestroyRef,inject,signal,OnInit} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {ActivatedRoute,Router} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {errorMessage,UserCard} from './auth';

@Component({template:`
 <div class="page-heading"><div><h1>Chi tiết thẻ</h1><p class="muted">Thông tin và dịch vụ thẻ của bạn.</p></div><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div>
 @if(loading()){<p role="status">Đang mở thẻ của bạn…</p>}
 @else if(error()){<p class="error-message" role="alert">{{error()}}</p>}
 @else{<section class="panel"><h2>Chưa có thẻ liên kết</h2><p class="muted">Vui lòng liên hệ quầy dịch vụ để liên kết thẻ với tài khoản của bạn.</p></section>}
`})
export class OwnCardComponent implements OnInit {
 private readonly http=inject(HttpClient);private readonly router=inject(Router);
 private readonly route=inject(ActivatedRoute);private readonly destroyRef=inject(DestroyRef);
 readonly loading=signal(false);readonly error=signal('');
 ngOnInit():void{void this.load();}
 async load():Promise<void>{
  if(this.loading())return;this.loading.set(true);this.error.set('');
  try{
   const result=await firstValueFrom(this.http.get<{card:UserCard|null}>('/api/v1/customer/card'));
   if(!this.destroyRef.destroyed&&result.card?.id)await this.router.navigate(['/cards',result.card.id],{replaceUrl:true,queryParams:this.route.snapshot.queryParams});
  }catch(e){if(!this.destroyRef.destroyed)this.error.set(errorMessage(e));}finally{this.loading.set(false);}
 }
}
