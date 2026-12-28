import {LostCardReissueComponent} from './lost-card-reissue';
import {CardAccountComponent} from './card-account';
import {Component, ElementRef, inject, signal, viewChild, viewChildren, OnInit, OnDestroy} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {DatePipe} from '@angular/common';
import {ActivatedRoute, Router, RouterLink} from '@angular/router';
import {firstValueFrom} from 'rxjs';
import {AuthService, errorMessage} from './auth';
import {Card, stateLabel, priorityLabel} from './cards';
import {CardMaintenanceComponent} from './maintenance';
import {CardManagementComponent} from './management';
import {CardWalletComponent} from './wallet';
import {CardTravelComponent} from './travel';
import {WebTopUpComponent} from './web-top-up';
import {WebCardActionComponent} from './web-card-action';
import {CustomerAccountComponent} from './customer-account';
import {money} from './w2-shared';

type Tab = 'info' | 'transactions' | 'topups';
type Action = '' | 'edit' | 'topup' | 'pass' | 'pin' | 'unlock';
interface Profile {phoneNumber?:string|null;fullName:string; birthDate:string; priorityCode:number;}
interface Wallet {balance:number; observedAt:string;}
interface PinStatus {blocked:boolean;remainingAttempts:number;observedAt:string;}
interface PassPeriod {scope:number; start:string; end:string;}
interface PassSnapshot {passes?:PassPeriod[]; passScope:number; passStart:string|null; passEnd:string|null;}

@Component({
  imports:[LostCardReissueComponent,CardAccountComponent,DatePipe,RouterLink,CardMaintenanceComponent,CardManagementComponent,CardWalletComponent,CardTravelComponent,WebTopUpComponent,WebCardActionComponent,CustomerAccountComponent],
  templateUrl:'./card-detail.html',
  styleUrl:'./card-detail.css'
})
export class CardDetailComponent implements OnInit,OnDestroy {
  readonly auth=inject(AuthService);
  private readonly http=inject(HttpClient);
  private readonly route=inject(ActivatedRoute);
  private readonly router=inject(Router);
  private readonly element=inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly topUp=viewChild(WebTopUpComponent);
  private readonly customerAction=viewChild(CustomerAccountComponent);
  private readonly maintenance=viewChild(CardMaintenanceComponent);
  private readonly services=viewChildren(WebCardActionComponent);
  private readonly reissuePanel=viewChild(LostCardReissueComponent);
  private readonly accountPanel=viewChild(CardAccountComponent);
  private readonly management=viewChild(CardManagementComponent);
  private readonly walletHistory=viewChild(CardWalletComponent);
  private readonly travelHistory=viewChild(CardTravelComponent);
  readonly card=signal<Card|null>(null);
  readonly loading=signal(false);
  readonly error=signal('');
  readonly photoAvailable=signal(true);
  readonly photoVersion=signal(0);
  readonly profile=signal<Profile|null>(null);
  readonly wallet=signal<Wallet|null>(null);
  readonly passes=signal<PassPeriod[]>([]);
  readonly walletMasked=signal(false);
  readonly travelMasked=signal(false);
  readonly walletUnavailable=signal(false);
  readonly travelUnavailable=signal(false);
  readonly overviewLoading=signal(false);
  readonly pinStatus=signal<PinStatus|null>(null);
  private pinPoll?:ReturnType<typeof setInterval>;
  private pinVersion=0;
  private destroyed=false;
  readonly tab=signal<Tab>('info');
  readonly action=signal<Action>('');
  readonly tabs:{id:Tab;label:string}[]=[{id:'info',label:'Thông tin thẻ'},{id:'transactions',label:'Lịch sử giao dịch'},{id:'topups',label:'Lịch sử nạp tiền'}];
  readonly stateLabel=stateLabel;
  readonly priorityLabel=priorityLabel;
  readonly money=money;
  private overviewVersion=0;

  ngOnInit():void {
    const tab=this.route.snapshot.queryParamMap.get('tab');
    if(tab==='transactions'||tab==='topups')this.selectTab(tab);
    const action=this.route.snapshot.queryParamMap.get('action');
    if(['edit','topup','pass','pin','unlock'].includes(action??''))this.openAction(action as Action);
    void this.load();
    this.pinPoll=setInterval(()=>{const c=this.card();if(c?.status==='CONFIRMED'&&!this.loading()&&!this.actionBusy())void this.loadPinStatus(c);},10000);
  }
  ngOnDestroy():void{this.destroyed=true;this.pinVersion++;if(this.pinPoll)clearInterval(this.pinPoll);}
  pinBlocked():boolean{return !this.isLost()&&this.pinStatus()?.blocked===true;}
  cardLocked():boolean{return !this.isLost()&&(this.pinBlocked()||this.management()?.state()?.pinLocked===true||this.management()?.state()?.status==='LOCKED');}
  canAdministerLock():boolean{return this.canWrite()&&!!this.management()?.state()&&!this.management()?.state()?.reissuePending&&!this.isLost();}
  async loadPinStatus(c:Card):Promise<void>{
    const version=++this.pinVersion;
    try{
      const result=await firstValueFrom(this.http.get<{snapshot?:PinStatus|null}>(this.auth.readApi('/api/v1/cards/by-handle/'+encodeURIComponent(c.cardHandle)+'/pin-status')));
      const snapshot=result?.snapshot;
      if(snapshot===undefined||snapshot!==null&&(typeof snapshot.blocked!=='boolean'||!Number.isInteger(snapshot.remainingAttempts)||snapshot.remainingAttempts<0||snapshot.remainingAttempts>5||!Number.isFinite(Date.parse(snapshot.observedAt))))return;
      if(!this.destroyed&&version===this.pinVersion&&this.card()?.cardHandle===c.cardHandle){const changed=!!this.pinStatus()?.blocked!==!!snapshot?.blocked;this.pinStatus.set(snapshot);if(changed)await this.management()?.load();}
    }catch{/* A network failure cannot confirm that a previously observed PIN lock has cleared. */}
  }
  canWrite():boolean{return this.auth.hasRole('ADMIN');}
  managementPending():boolean{return this.management()?.state()?.reissuePending===true;}
  isLost():boolean{return this.management()?.state()?.status==='LOST';}
  canUseCard():boolean{return !!this.management()?.state()&&!this.management()?.state()?.reissuePending&&!this.isLost()&&!this.cardLocked();}
  canOpenAction(action:Action):boolean{return !action||(!this.management()?.state()?.reissuePending&&!this.isLost()&&(this.cardLocked()?this.canWrite()&&['pin','unlock'].includes(action):this.canWrite()||(['topup','pass'].includes(action)&&this.auth.hasRole('USER'))));}
  photoUrl(c:Card):string{return this.auth.readApi('/api/v1/cards/'+c.id+'/photo')+'?v='+this.photoVersion();}
  actionBusy():boolean{return !!this.reissuePanel()?.busy()||!!this.customerAction()?.busy()||!!this.accountPanel()?.busy()||!!this.topUp()?.busy()||!!this.maintenance()?.busy()||!!this.management()?.busy()||this.services().some(s=>s.busy());}
  private clearSecrets():void{this.customerAction()?.clearSecrets();this.services().forEach(s=>s.clearSecrets());}
  selectTab(tab:Tab):void {
    if(this.actionBusy())return;
    this.clearSecrets();
    this.tab.set(tab);
    if(tab!=='info')this.action.set('');
    const card=this.card();if(tab==='info'&&card?.status==='CONFIRMED')void this.loadOverview(card);
    void this.router.navigate([],{relativeTo:this.route,queryParams:{tab:tab==='info'?null:tab,...(tab!=='info'?{action:null}:{})},queryParamsHandling:'merge',replaceUrl:true});
  }
  tabKey(event:KeyboardEvent):void {
    const index=this.tabs.findIndex(t=>t.id===this.tab());
    let next=index;
    if(event.key==='ArrowRight')next=(index+1)%this.tabs.length;
    else if(event.key==='ArrowLeft')next=(index+this.tabs.length-1)%this.tabs.length;
    else if(event.key==='Home')next=0;
    else if(event.key==='End')next=this.tabs.length-1;
    else return;
    event.preventDefault();if(this.actionBusy())return;
    this.selectTab(this.tabs[next].id);
    (event.currentTarget as HTMLElement).querySelectorAll<HTMLButtonElement>('[role=tab]')[next]?.focus();
  }
  openAction(action:Action):void {
    if(this.actionBusy()||!this.canOpenAction(action))return;
    this.selectTab('info');this.action.set(action);
    void this.router.navigate([],{relativeTo:this.route,queryParams:{action:action||null,tab:null},queryParamsHandling:'merge',replaceUrl:true});
    if(action)requestAnimationFrame(()=>{const panel=this.element.nativeElement.querySelector<HTMLElement>('#card-actions');panel?.focus({preventScroll:true});panel?.scrollIntoView({behavior:'smooth',block:'start'});});
  }
  closeAction():void{if(!this.actionBusy())this.openAction('');}
  actionTitle():string{return ({'':'',edit:'Chỉnh sửa thông tin thẻ',topup:'Nạp tiền',pass:'Đăng ký vé tháng',pin:this.cardLocked()?'Mở khóa thẻ và reset mã PIN':'Reset PIN thẻ',unlock:'Mở khóa thẻ'})[this.action()];}
  scopeName(scope:number):string{return ['Chưa có vé','Xe buýt · BUS30','Tàu điện · MET30','Liên tuyến · ALL30'][scope]??'Không xác định';}
  serviceConfirmed(c:Card):void{void this.loadOverview(c);void this.loadPinStatus(c);void this.management()?.load();void this.walletHistory()?.load();void this.travelHistory()?.load();}
  maintenanceConfirmed(c:Card):void{this.photoAvailable.set(true);this.photoVersion.update(v=>v+1);this.serviceConfirmed(c);}
  async load():Promise<void> {
    if(this.loading()||this.actionBusy())return;
    this.loading.set(true);this.error.set('');this.photoAvailable.set(true);this.photoVersion.update(v=>v+1);
    try {
      const c=await firstValueFrom(this.http.get<Card>(this.auth.readApi('/api/v1/cards/'+encodeURIComponent(this.route.snapshot.paramMap.get('id')??''))));
      if(this.card()?.cardHandle!==c.cardHandle)this.pinStatus.set(null);
      this.card.set(c);
      if(c.status==='CONFIRMED')await Promise.all([this.loadOverview(c),this.loadPinStatus(c)]);
      await Promise.allSettled([this.management()?.load(),this.walletHistory()?.load(),this.travelHistory()?.load()]);
    } catch(e){this.error.set(errorMessage(e));this.card.set(null);}
    finally{this.loading.set(false);}
  }
  async loadOverview(c:Card):Promise<void> {
    const version=++this.overviewVersion;
    this.overviewLoading.set(true);this.profile.set(null);this.wallet.set(null);this.passes.set([]);this.walletMasked.set(false);this.travelMasked.set(false);this.walletUnavailable.set(false);this.travelUnavailable.set(false);
    const base=this.auth.readApi('/api/v1/cards/by-handle/'+encodeURIComponent(c.cardHandle));
    const [profile,wallet,travel]=await Promise.allSettled([
      firstValueFrom(this.http.get<{snapshot?:Profile;masked?:boolean}>(base+'/maintenance')),
      firstValueFrom(this.http.get<{snapshot?:Wallet;masked?:boolean}>(base+'/wallet')),
      firstValueFrom(this.http.get<{snapshot?:PassSnapshot;masked?:boolean}>(base+'/travel'))
    ]);
    if(version!==this.overviewVersion)return;
    this.walletUnavailable.set(wallet.status==='rejected');this.travelUnavailable.set(travel.status==='rejected');
    if(profile.status==='fulfilled'&&!profile.value.masked)this.profile.set(profile.value.snapshot??null);
    if(wallet.status==='fulfilled'){this.walletMasked.set(!!wallet.value.masked);if(!wallet.value.masked)this.wallet.set(wallet.value.snapshot??null);}
    if(travel.status==='fulfilled'){
      this.travelMasked.set(!!travel.value.masked);
      const s=travel.value.snapshot;
      if(s&&!travel.value.masked)this.passes.set(s.passes??(s.passScope&&s.passStart&&s.passEnd?[{scope:s.passScope,start:s.passStart,end:s.passEnd}]:[]));
    }
    this.overviewLoading.set(false);
  }
}
