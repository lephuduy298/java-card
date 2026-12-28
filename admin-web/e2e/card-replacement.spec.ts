import {test,expect,Page} from '@playwright/test';
const id='10000000-0000-4000-8000-000000000001',nextId='10000000-0000-4000-8000-000000000002',handle='a'.repeat(32),nextHandle='b'.repeat(32),phone='0912345678',instant='2026-12-27T03:00:00Z';
async function setup(page:Page,role='ADMIN',state='LOST',missingSnapshot=false,loseWrite=false,pending=false){
 let current:any=null,writes=0,prepares=0;const modes:string[]=[],requests:string[]=[];
 await page.route('**/api/v1/**',async r=>{
  const request=r.request(),url=new URL(request.url()),path=url.pathname.replace('/api/v1/customer/workspace/','/api/v1/');requests.push(path);
  if(path.endsWith('/me'))return r.fulfill({json:{id:1,username:'admin',displayName:'Quản trị',roles:[role],enabled:true}});
  if(path.endsWith('/csrf'))return r.fulfill({json:{token:'csrf'}});
  if(path.endsWith('/photo'))return r.fulfill({status:204});
  if(path.endsWith('/pin-status'))return r.fulfill({json:{snapshot:null}});
  if(path==='/api/v1/cards/'+id)return r.fulfill({json:{id,cardCode:'TC2026000001',cardHandle:handle,createdBy:'admin',fullName:'Khách cấp lại',birthDate:'2000-01-01',phoneNumber:phone,priorityCode:0,status:'CONFIRMED',createdAt:instant,confirmedAt:instant}});
  if(path.endsWith('/management'))return r.fulfill({json:{status:state,version:1,reissuePending:pending}});
  if(path.endsWith('/maintenance'))return r.fulfill({json:{snapshot:{revision:1,fullName:'Khách cấp lại',birthDate:'2000-01-01',phoneNumber:phone,priorityCode:0}}});
  if(path.endsWith('/wallet'))return r.fulfill({json:{snapshot:missingSnapshot?null:{balance:125000,counter:4,observedAt:instant},transactions:[]}});
  if(path.endsWith('/travel'))return r.fulfill({json:{snapshot:{passes:[{scope:1,start:'2026-12-20',end:'2027-01-18'}]},transactions:[]}});
  if(path.endsWith('/reissue/snapshot'))return missingSnapshot?r.fulfill({status:409,json:{message:'Thiếu dữ liệu đồng bộ'}}):r.fulfill({json:{balance:125000,passes:[{scope:1,start:'2026-12-20',end:'2027-01-18'}],observedAt:instant}});
  if(path.endsWith('/reissue')){
   if(request.method()==='POST'){prepares++;const body=request.postDataJSON();expect(body.ownershipVerified).toBe(true);expect(body.snapshotConfirmed).toBe(true);expect(body.cardCode).toBeUndefined();current={id:body.id,oldCardHandle:handle,newCard:{id:nextId,cardHandle:nextHandle,cardCode:'TC2026000002',status:'ISSUING'},status:'PENDING',userId:2,balance:125000,passes:[{scope:1,start:'2026-12-20',end:'2027-01-18'}],sourceObservedAt:instant};}
   return r.fulfill({json:current});
  }
  if(path.endsWith('/bridge/grants')){expect(request.postDataJSON().issuanceId).toBe(nextId);return r.fulfill({json:{token:'f'.repeat(64)}});}
  if(path.endsWith('/account'))return r.fulfill({json:{cardHandle:nextHandle,phoneNumber:phone,userId:2,username:phone,state:'ACTIVE'}});
  return r.fulfill({json:[]});
 });
 await page.route('http://127.0.0.1:18768/bridge/status',r=>r.fulfill({json:{terminalId:'COUNTER',busy:false,readers:['New card reader']}}));
 await page.route('http://127.0.0.1:18768/bridge/issue',r=>{
  writes++;const body=r.request().postDataJSON();modes.push(body.mode);expect(body.issuanceId).toBe(nextId);current.newCard.status='CONFIRMED';
  if(loseWrite&&writes===1)return r.fulfill({status:503,json:{message:'Mất phản hồi, giữ thẻ để kiểm tra'}});
  current.status='CONFIRMED';return r.fulfill({json:{id:nextId,cardCode:current.newCard.cardCode,status:'CONFIRMED',message:'Đã cấp lại và khôi phục số dư, vé.'}});
 });
 await page.goto('/cards/'+id);return {prepares:()=>prepares,writes:()=>writes,modes,requests};
}
async function fill(page:Page){
 await page.getByRole('button',{name:'Cấp lại thẻ',exact:true}).click();await page.getByLabel('Lý do cấp lại',{exact:true}).fill('Đã đối chiếu giấy tờ chủ thẻ');
 await page.getByLabel('Đã xác minh đúng chủ thẻ và số điện thoại.').check();await page.getByLabel('Đã đối chiếu và đồng ý khôi phục',{exact:false}).check();
}
test('ADMIN reissues directly from the lost card with its frozen balance and keeps the existing account',async({page})=>{
 const f=await setup(page);await page.getByRole('button',{name:'Cấp lại thẻ',exact:true}).click();const panel=page.getByRole('region',{name:'Cấp lại thẻ báo mất',exact:true});
 await expect(panel.getByText('125.000 ₫',{exact:true})).toBeVisible();await expect(panel.getByRole('button',{name:'Xác nhận cấp lại và ghi thẻ'})).toBeDisabled();
 await page.getByLabel('Lý do cấp lại',{exact:true}).fill('Đã đối chiếu giấy tờ chủ thẻ');await page.getByLabel('Đã xác minh đúng chủ thẻ và số điện thoại.').check();await page.getByLabel('Đã đối chiếu và đồng ý khôi phục',{exact:false}).check();
 await page.screenshot({path:'../.local/lost-card-reissue-desktop.png',fullPage:true});await page.setViewportSize({width:390,height:844});await page.screenshot({path:'../.local/lost-card-reissue-mobile.png',fullPage:true});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();
 await page.getByRole('button',{name:'Xác nhận cấp lại và ghi thẻ'}).click();await expect(panel.getByRole('link',{name:'Xem chi tiết thẻ mới →'})).toHaveAttribute('href','/cards/'+nextId);await expect(panel).toContainText('Đã cấp lại thẻ và khôi phục dữ liệu');
 expect(f.prepares()).toBe(1);expect(f.writes()).toBe(1);expect(f.requests.some(p=>p.includes('/users/')&&p.endsWith('/card-replacements'))).toBe(false);
});
test('reopening a lost card resumes the same server request and reconciles an interrupted write',async({page})=>{
 const f=await setup(page,'ADMIN','LOST',false,true);await fill(page);await page.getByRole('button',{name:'Xác nhận cấp lại và ghi thẻ'}).click();await expect(page.getByRole('alert')).toContainText('Mất phản hồi');
 await page.reload();await expect(page.getByText('Yêu cầu đã được lưu.',{exact:false})).toBeVisible();await page.getByRole('button',{name:'Tìm đầu đọc',exact:true}).click();await page.getByRole('button',{name:'Tiếp tục / kiểm tra cấp lại',exact:true}).click();
 await expect(page.getByRole('link',{name:'Xem chi tiết thẻ mới →'})).toBeVisible();expect(f.prepares()).toBe(1);expect(f.modes).toEqual(['ISSUE','RECOVER']);
});
test('a missing financial snapshot cannot silently restore a made-up zero balance',async({page})=>{
 const f=await setup(page,'ADMIN','LOST',true);await fill(page);await expect(page.getByRole('button',{name:'Xác nhận cấp lại và ghi thẻ'})).toBeDisabled();expect(f.prepares()).toBe(0);
});
for(const [role,state] of [['USER','LOST'],['ADMIN','ACTIVE']])test(role+' '+state+' has no reissue control',async({page})=>{
 const f=await setup(page,role,state);await expect(page.getByRole('heading',{name:'Thông tin thẻ',exact:true})).toBeVisible();await expect(page.locator('app-lost-card-reissue')).toHaveCount(0);expect(f.requests.some(p=>p.endsWith('/reissue'))).toBe(false);
});
test('a new card awaiting restore has no ordinary services or manual activation controls',async({page})=>{
 await setup(page,'ADMIN','SUSPENDED',false,false,true);await expect(page.locator('.identity-meta .badge')).toHaveText('Tạm ngưng');await expect(page.locator('app-card-account')).toHaveCount(0);await expect(page.getByRole('region',{name:'Trạng thái quản lý',exact:true}).getByRole('button')).toHaveCount(0);
 for(const action of ['topup','pass','edit','unlock']){await page.goto('/cards/'+id+'?action='+action);await expect(page.locator('app-web-card-action, app-web-top-up, app-card-maintenance')).toHaveCount(0);}
});
test('phone is required for normal issuance and an existing account only produces the duplicate-phone notice',async({page})=>{
 const f=await setup(page);let creates=0;
 await page.route('**/api/v1/issuance-requests',r=>{creates++;expect(r.request().postDataJSON().phoneNumber).toBe(phone);return r.fulfill({status:409,json:{code:'PHONE_IN_USE',message:'Số điện thoại đã được sử dụng.'}});});
 await page.route('**/api/v1/issuance-requests/*/discard',r=>r.fulfill({json:null}));
 await page.goto('/issuance-requests/new');await page.getByLabel('Họ tên',{exact:true}).fill('Khách mới');await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();expect(creates).toBe(0);
 await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();await expect(page.getByRole('alert')).toHaveText('Số điện thoại đã được sử dụng.');expect(creates).toBe(1);expect(f.writes()).toBe(0);
});
