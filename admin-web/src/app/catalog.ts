import {Component,inject,signal} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {AuthService,errorMessage} from './auth';
import {money} from './w2-shared';

interface Policy{version:number;passPrices:number[];tripPrices:number[];passDiscounts:number[];tripDiscounts:number[];}
interface Catalog{version:string;pricing?:Policy;routes:{id:number;code:string;name:string;baseFare:number;stations:{id:number;name:string}[]}[];passProducts:{scope:number;code?:string;name:string;days:number;fee:number}[];}
@Component({imports:[FormsModule],template:`
<div class="page-heading"><div><h1>Danh mục vé và tuyến</h1><p class="muted">Giá gốc và ưu đãi theo đối tượng.</p></div><div class="action-row">@if(auth.hasRole('ADMIN') && catalog()?.pricing && !draft()){<button class="button-primary" (click)="edit()" [disabled]="loading()||saving()">Chỉnh sửa bảng giá</button>}<button class="button-secondary" (click)="load()" [disabled]="loading()||saving()">Làm mới</button></div></div>
@if(error()){<p class="error-message" role="alert">{{error()}}</p>}@if(message()){<p class="notice" role="status">{{message()}}</p>}@if(loading()){<p role="status">Đang tải danh mục…</p>}
@if(draft();as d){
 <section class="panel" aria-label="Chỉnh sửa bảng giá"><h2>Cấu hình giá vé và giảm giá</h2><form class="pricing-form" (ngSubmit)="save()">
  <div class="overview-columns"><div><h3>Giá gốc vé 30 ngày</h3>@for(code of passCodes;track code;let i=$index){<label>{{code}} (đồng)<input type="number" [name]="'pass-price-'+i" [attr.aria-label]="'Giá gốc '+code" [(ngModel)]="d.passPrices[i]" min="1" max="10000000" step="1" required [disabled]="saving()"></label>}</div>
  <div><h3>Giá gốc vé lượt</h3>@for(name of tripNames;track name;let i=$index){<label>{{name}} (đồng)<input type="number" [name]="'trip-price-'+i" [attr.aria-label]="'Giá lượt '+name" [(ngModel)]="d.tripPrices[i]" min="1" max="10000000" step="1" required [disabled]="saving()"></label>}</div></div>
  <h3>Giảm giá theo đối tượng</h3><div class="table-scroll"><table><thead><tr><th scope="col" class="record-number">STT</th><th>Đối tượng</th><th>Vé 30 ngày (%)</th><th>Vé lượt (%)</th></tr></thead><tbody>@for(name of categories;track name;let i=$index){<tr><td class="record-number">{{i+1}}</td><td>{{name}}</td><td><input type="number" [name]="'pass-discount-'+i" [attr.aria-label]="'Giảm vé 30 ngày '+name" [(ngModel)]="d.passDiscounts[i]" min="0" max="100" step="1" required [disabled]="saving()||i===0"></td><td><input type="number" [name]="'trip-discount-'+i" [attr.aria-label]="'Giảm vé lượt '+name" [(ngModel)]="d.tripDiscounts[i]" min="0" max="100" step="1" required [disabled]="saving()||i===0"></td></tr>}</tbody></table></div>
  <p class="muted">Mức giảm từ 0–100%. Số tiền sau giảm làm tròn lên đến đồng. Thay đổi áp dụng cho giao dịch mới; giao dịch đã chốt giá giữ nguyên.</p>
  @if(!valid(d)){<p class="error-message">Nhập giá nguyên từ 1 đến 10.000.000 đồng và mức giảm nguyên từ 0 đến 100%.</p>}
  <div class="action-row"><button class="button-primary" type="submit" [disabled]="saving()||!valid(d)">{{saving()?'Đang lưu…':'Lưu bảng giá'}}</button><button class="button-secondary" type="button" (click)="draft.set(null)" [disabled]="saving()">Hủy</button></div>
 </form></section>
}
@if(catalog();as c){
 <p class="muted">Bảng giá phiên bản {{c.version}}</p>
 <div class="overview-columns"><section class="panel"><h2>Vé 30 ngày · giá gốc</h2>@for(p of c.passProducts;track p.scope){<article class="module-row"><div><h3>{{p.code||passCodes[p.scope-1]}} · {{p.name}}</h3><p>{{p.days}} ngày liên tiếp</p><strong>{{money(p.fee)}}</strong></div></article>}</section>
 <section class="panel"><h2>Vé lượt · giá gốc</h2>@for(r of c.routes;track r.id){<article class="module-row"><div><h3>{{r.name}}</h3><strong>{{money(r.baseFare)}}</strong><p>@for(s of r.stations;track s.id){<span>{{s.name}}</span>@if(!$last){<span aria-hidden="true"> · </span>}}</p></div></article>}</section></div>
 @if(c.pricing;as p){<section class="panel"><h2>Ưu đãi hiện tại</h2><div class="table-scroll"><table><thead><tr><th scope="col" class="record-number">STT</th><th>Đối tượng</th><th>Giảm vé 30 ngày</th><th>Giảm vé lượt</th><th>BUS30 sau giảm</th><th>MET30 sau giảm</th><th>ALL30 sau giảm</th></tr></thead><tbody>@for(name of categories;track name;let i=$index){<tr><td class="record-number">{{i+1}}</td><td>{{name}}</td><td>{{p.passDiscounts[i]}}%</td><td>{{p.tripDiscounts[i]}}%</td><td>{{money(after(p.passPrices[0],p.passDiscounts[i]))}}</td><td>{{money(after(p.passPrices[1],p.passDiscounts[i]))}}</td><td>{{money(after(p.passPrices[2],p.passDiscounts[i]))}}</td></tr>}</tbody></table></div></section>}
}
<p class="notice registry-note">Quầy áp dụng đối tượng trên hồ sơ thẻ và hiển thị giá phải trả trước khi thanh toán. Người dùng không tự đổi đối tượng tại quầy.</p>
`})
export class CatalogComponent{
 private readonly http=inject(HttpClient);readonly auth=inject(AuthService);readonly catalog=signal<Catalog|null>(null);readonly draft=signal<Policy|null>(null);readonly loading=signal(false);readonly saving=signal(false);readonly error=signal('');readonly message=signal('');readonly money=money;
 readonly passCodes=['BUS30','MET30','ALL30'];readonly tripNames=['Xe buýt','Tàu điện'];readonly categories=['Bình thường','Học sinh','Sinh viên','Người cao tuổi'];
 ngOnInit():void{void this.load();}
 after(base:number,discount:number):number{return Math.ceil(base*(100-discount)/100);}
 valid(p:Policy):boolean{const list=(v:number[],n:number,min:number,max:number)=>v.length===n&&v.every(x=>Number.isInteger(x)&&x>=min&&x<=max);return list(p.passPrices,3,1,10000000)&&list(p.tripPrices,2,1,10000000)&&list(p.passDiscounts,4,0,100)&&list(p.tripDiscounts,4,0,100)&&p.passDiscounts[0]===0&&p.tripDiscounts[0]===0;}
 edit():void{const p=this.catalog()?.pricing;if(!p||!this.auth.hasRole('ADMIN'))return;this.message.set('');this.error.set('');this.draft.set({...p,passPrices:[...p.passPrices],tripPrices:[...p.tripPrices],passDiscounts:[...p.passDiscounts],tripDiscounts:[...p.tripDiscounts]});}
 async save():Promise<void>{const p=this.draft();if(!p||!this.valid(p)||this.saving()||!this.auth.hasRole('ADMIN'))return;this.saving.set(true);this.error.set('');try{await this.auth.refreshCsrf();const saved=await firstValueFrom(this.http.put<Policy>('/api/v1/admin/pricing',p));this.draft.set(null);this.message.set('Đã lưu bảng giá phiên bản '+saved.version+'.');await this.load();}catch(e){this.error.set(errorMessage(e));}finally{this.saving.set(false);}}
 async load():Promise<void>{if(this.loading())return;this.loading.set(true);this.error.set('');try{this.catalog.set(await firstValueFrom(this.http.get<Catalog>(this.auth.readApi('/api/v1/catalog'))));}catch(e){this.error.set(errorMessage(e));}finally{this.loading.set(false);}}
}
