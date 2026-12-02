import {Component,inject,signal} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {errorMessage} from './auth';
import {money} from './w2-shared';
interface Catalog{version:string;routes:{id:number;code:string;name:string;baseFare:number;stations:{id:number;name:string}[]}[];passProducts:{scope:number;name:string;days:number;fee:number}[];}
@Component({template:`<div class="page-heading"><div><h1>Danh mục vé và tuyến</h1><p class="muted">Giá demo và phạm vi phục vụ do máy chủ cung cấp.</p></div><button class="button-secondary" (click)="load()" [disabled]="loading()">Làm mới</button></div>@if(error()){<p class="error-message" role="alert">{{error()}}</p>}@if(loading()){<p role="status">Đang tải danh mục…</p>}@if(catalog();as c){<p>Phiên bản {{c.version}}</p><div class="overview-columns"><section class="panel"><h2>Tuyến và trạm</h2>@for(r of c.routes;track r.id){<article class="module-row"><div><h3>{{r.code}} · {{r.name}}</h3><p>Cước cơ bản: {{money(r.baseFare)}}</p>@for(s of r.stations;track s.id){<p>{{s.name}}</p>}</div></article>}</section><section class="panel"><h2>Vé tháng</h2>@for(p of c.passProducts;track p.scope){<article class="module-row"><div><h3>{{p.name}}</h3><p>{{p.days}} ngày liên tiếp, bao gồm hai đầu</p><strong>{{money(p.fee)}}</strong></div></article>}</section></div>}<p class="notice registry-note">Gia hạn thu phí mô phỏng tại quầy, không trừ ví. Thẻ tính cước từ hồ sơ ưu tiên và tuyến. Website không bán vé hoặc tự trừ tiền.</p>`})
export class CatalogComponent{
 private readonly http=inject(HttpClient);readonly catalog=signal<Catalog|null>(null);readonly loading=signal(false);readonly error=signal('');readonly money=money;
 ngOnInit():void{void this.load();}
 async load():Promise<void>{if(this.loading())return;this.loading.set(true);this.error.set('');this.catalog.set(null);try{this.catalog.set(await firstValueFrom(this.http.get<Catalog>('/api/v1/catalog')));}catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}}
}
