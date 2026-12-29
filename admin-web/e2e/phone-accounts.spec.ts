import {test,expect,Page} from '@playwright/test';
const id='10000000-0000-4000-8000-000000000041',handle='e'.repeat(32),phone='0912345678';
async function setup(page:Page,initial='NOT_ISSUED',signedIn=true){
 const requests:{path:string;body:any;csrf:string|undefined}[]=[];
 let account={cardHandle:handle,phoneNumber:phone,userId:initial==='NOT_ISSUED'?null:2,username:initial==='NOT_ISSUED'?null:phone,state:initial,error:null};
 const card={id,cardHandle:handle,cardCode:'TC2026000041',fullName:'Hành khách thử',birthDate:'2000-01-01',priorityCode:0,status:'CONFIRMED',createdBy:'admin',terminalId:'TEST-QUAY',confirmedAt:'2026-12-24T01:00:00Z',photoDigest:null,phoneNumber:phone,accountRequested:false};
 let phoneOperation='';let submittedPhone='';let lastAction='';let physicalHandle=handle;let cardReads=0;let beforePhoneCommit:()=>Promise<void>=async()=>{};
 await page.route('**/api/v1/**',async route=>{
  const r=route.request(),path=new URL(r.url()).pathname,body=r.method()==='POST'?r.postDataJSON():null;
  if(body){requests.push({path,body,csrf:r.headers()['x-csrf-token']});expect(body.pin).toBeUndefined();}
  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'phone-csrf',headerName:'X-CSRF-TOKEN'}});
  if(path==='/api/v1/me')return signedIn?route.fulfill({json:{id:1,username:'admin',displayName:'Admin',roles:['ADMIN'],enabled:true}}):route.fulfill({status:401,json:{}});
  if(path.endsWith('/account/codes'))return route.fulfill({json:{code:'012345',purpose:body.purpose,expiresAt:new Date(await page.evaluate(()=>Date.now())+(body.purpose==='ACTIVATE'?300000:86400000)).toISOString()}});
  if(path.endsWith('/account')){if(body)account={...account,userId:2,username:phone,state:'PENDING_ACTIVATION'};return route.fulfill({json:account});}
  if(path==='/api/v1/auth/account-code')return route.fulfill({status:204});
  if(path==='/api/v1/issuance-requests'){card.accountRequested=body.createAccount;return route.fulfill({json:card});}
  if(path.endsWith('/phone-changes')){phoneOperation=body.id;submittedPhone=body.phoneNumber;return route.fulfill({json:{id:body.id,kind:'PROFILE',status:'PENDING'}});}
  if(path.includes('/card-attempts/by-card/'))return route.fulfill({json:[]});
  if(path.endsWith('/action-grants')||path.endsWith('/bridge/grants')){lastAction=body.action?.kind??'';return route.fulfill({json:{token:'f'.repeat(64)}});}
  if(path.endsWith('/photo'))return route.fulfill({status:204});
  if(path==='/api/v1/cards/'+id)return route.fulfill({json:card});
  if(path.endsWith('/maintenance'))return route.fulfill({json:{snapshot:{revision:1,fullName:card.fullName,birthDate:card.birthDate,priorityCode:0,photoLength:0,phoneNumber:account.phoneNumber},operations:[]}});
  if(path.endsWith('/management'))return route.fulfill({json:{status:'ACTIVE',version:0}});
  return route.fulfill({json:{items:[],transactions:[],snapshot:null,total:0}});
 });
 await page.route('http://127.0.0.1:18768/bridge/status',route=>route.fulfill({json:{terminalId:'TEST-QUAY',busy:false,readers:['Phone reader']}}));
 await page.route('http://127.0.0.1:18768/bridge/issue',route=>{if(card.accountRequested)account={...account,userId:2,username:phone,state:'PENDING_ACTIVATION'};return route.fulfill({json:{id,status:'CONFIRMED',message:'Đã phát hành thẻ. PIN ban đầu 111111.'}});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',async route=>{
  const body=route.request().postDataJSON();expect(body.pin).toBeUndefined();expect(body.reader).toBe('Phone reader');
  if(lastAction==='READ_CARD'){cardReads++;return route.fulfill({json:{id:body.requestId,status:'READ',cardHandle:physicalHandle,issuanceId:id,message:'Đã đọc thẻ'}});}
  await beforePhoneCommit();account={...account,phoneNumber:submittedPhone,username:submittedPhone};return route.fulfill({json:{id:phoneOperation,status:'CONFIRMED',message:'Đã đổi SĐT'}});
 });
 return {requests,account:()=>account,cardReads:()=>cardReads,swapCard:(next:string)=>{physicalHandle=next;},onPhoneCommit:(hook:()=>Promise<void>)=>{beforePhoneCommit=hook;}};
}

test('issuance immediately shows the first activation code and regenerates with one click',async({page})=>{
 const f=await setup(page);await page.goto('/issuance-requests/new');
 await page.getByLabel('Họ tên',{exact:true}).fill('Hành khách thử');await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByRole('checkbox',{name:/Cấp tài khoản ứng dụng/}).check();
 await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await expect(region).toContainText('Chờ kích hoạt');
 const initialCode=region.getByRole('status',{name:'Mã kích hoạt',exact:true});await expect(initialCode).toContainText('012345');
 expect(f.requests.find(r=>r.path==='/api/v1/issuance-requests')?.body).toMatchObject({phoneNumber:phone,createAccount:true});
 expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(1);expect(f.requests.find(r=>r.path.endsWith('/codes'))).toMatchObject({csrf:'phone-csrf',body:{purpose:'ACTIVATE'}});
 expect((await initialCode.boundingBox())!.y).toBeLessThan((await region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true}).boundingBox())!.y);
 await region.getByRole('button',{name:'Làm mới tài khoản',exact:true}).click();await expect(region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true})).toBeEnabled();await expect(initialCode).toContainText('012345');expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(1);
 await page.screenshot({path:'../.local/initial-activation-code-desktop.png',fullPage:true});await page.setViewportSize({width:390,height:844});await expect(initialCode).toBeVisible();expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();await page.screenshot({path:'../.local/initial-activation-code-mobile.png',fullPage:true});
 await region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true}).click();await expect(initialCode).toContainText('012345');await expect(region.getByRole('button',{name:'Xác nhận cấp mã',exact:true})).toHaveCount(0);expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(2);
 await region.getByRole('button',{name:'Ẩn mã',exact:true}).click();await expect(region).not.toContainText('012345');
 await region.getByRole('button',{name:'Làm mới tài khoản',exact:true}).click();await expect(region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true})).toBeEnabled();expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(2);
 await page.goto('/cards/'+id);await expect(region).toContainText('Chờ kích hoạt');await expect(region.getByRole('status',{name:'Mã kích hoạt',exact:true})).toHaveCount(0);expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(2);
 expect(await page.evaluate(()=>JSON.stringify(localStorage)+JSON.stringify(sessionStorage))).not.toContain('012345');
});

test('a delayed automatic account displays its code as soon as provisioning finishes',async({page})=>{
 const f=await setup(page);let reads=0;
 await page.route('**/api/v1/admin/cards/*/account',r=>{if(r.request().method()==='GET'&&reads++===0)return r.fulfill({json:{cardHandle:handle,phoneNumber:phone,userId:null,username:null,state:'NOT_ISSUED',error:null}});return r.fallback();});
 await page.goto('/issuance-requests/new');await page.getByLabel('Họ tên',{exact:true}).fill('Hành khách thử');await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByRole('checkbox',{name:/Cấp tài khoản ứng dụng/}).check();await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await expect(region).toContainText('Đang cấp tài khoản');expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(0);
 await expect(region.getByRole('status',{name:'Mã kích hoạt',exact:true})).toContainText('012345',{timeout:8000});expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(1);
});

test('an uncertain initial code response is not automatically retried by refresh',async({page})=>{
 await setup(page);let codes=0;
 await page.route('**/api/v1/admin/cards/*/account/codes',r=>{codes++;return codes===1?r.fulfill({status:503,json:{message:'Chưa nhận được mã kích hoạt'}}):r.fallback();});
 await page.goto('/issuance-requests/new');await page.getByLabel('Họ tên',{exact:true}).fill('Hành khách thử');await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByRole('checkbox',{name:/Cấp tài khoản ứng dụng/}).check();await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await expect(region.getByRole('alert')).toBeVisible();await expect(region.getByRole('alert')).not.toBeEmpty();expect(codes).toBe(1);
 await region.getByRole('button',{name:'Làm mới tài khoản',exact:true}).click();await expect(region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true})).toBeEnabled();expect(codes).toBe(1);
 await region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true}).click();await expect(region.getByRole('button',{name:'Xác nhận cấp mã',exact:true})).toHaveCount(0);await expect(region.getByRole('status',{name:'Mã kích hoạt',exact:true})).toContainText('012345');expect(codes).toBe(2);
});

test('issuance without account enrollment does not issue an activation code',async({page})=>{
 const f=await setup(page);await page.goto('/issuance-requests/new');await page.getByLabel('Họ tên',{exact:true}).fill('Hành khách thử');await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await expect(region).toContainText('Chưa cấp');await expect(region.getByRole('button',{name:'Cấp tài khoản ứng dụng',exact:true})).toBeVisible();expect(f.requests.some(r=>r.path.endsWith('/codes'))).toBe(false);
});

test('activation countdown uses the server deadline, stays visible and restarts only for a new code',async({page})=>{
 await page.clock.install({time:new Date('2026-12-28T00:00:00Z')});
 const f=await setup(page);await page.goto('/issuance-requests/new');await page.getByLabel('Họ tên',{exact:true}).fill('Hành khách thử');await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByRole('checkbox',{name:/Cấp tài khoản ứng dụng/}).check();await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true}),code=region.getByRole('status',{name:'Mã kích hoạt',exact:true}),timer=code.getByRole('timer',{name:'Thời gian còn lại của mã kích hoạt',exact:true});
 await expect(timer).toHaveText(/^(05:00|04:59)$/);await page.clock.fastForward(61000);await expect(timer).toHaveText(/^(03:59|03:58)$/);await expect(code).toContainText('012345');
 await region.getByRole('button',{name:'Làm mới tài khoản',exact:true}).click();await expect(region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true})).toBeEnabled();await expect(timer).toHaveText(/^(03:59|03:58)$/);expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(1);
 await page.clock.fastForward(239000);await expect(timer).toHaveText('00:00');await expect(code.getByRole('alert')).toContainText('Mã kích hoạt đã hết hạn');await expect(code).toContainText('012345');expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(1);
 await page.screenshot({path:'../.local/activation-code-expired.png',fullPage:true});
 await region.getByRole('button',{name:'Cấp mã kích hoạt mới',exact:true}).click();await expect(timer).toHaveText(/^(05:00|04:59)$/);await expect(code.getByRole('alert')).toHaveCount(0);expect(f.requests.filter(r=>r.path.endsWith('/codes'))).toHaveLength(2);
 await page.clock.setSystemTime(new Date(await page.evaluate(()=>Date.now())+72000));await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')));await expect(timer).toHaveText(/^(03:48|03:47)$/);
 await page.screenshot({path:'../.local/activation-code-countdown.png',fullPage:true});
 await region.getByRole('button',{name:'Ẩn mã',exact:true}).click();await expect(code).toHaveCount(0);
});

test('existing card can be enrolled without issuing or rewriting a card',async({page})=>{
 const f=await setup(page);await page.goto('/cards/'+id);const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});
 await region.getByRole('button',{name:'Cấp tài khoản ứng dụng',exact:true}).click();await expect(region).toContainText('Chờ kích hoạt');
 expect(f.requests.filter(r=>r.path==='/api/v1/admin/cards/'+handle+'/account')).toHaveLength(1);expect(f.requests.some(r=>r.path==='/api/v1/issuance-requests'||r.path.endsWith('/action-grants'))).toBe(false);
});
test('activation posts a purpose-bound code and matching passwords with CSRF',async({page})=>{
 const f=await setup(page,'NOT_ISSUED',false);await page.goto('/activate');await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByLabel('Mã kích hoạt',{exact:true}).fill('012345');
 await expect(page.locator('.field-feedback:visible')).toHaveCount(0);
 await page.getByLabel('Mật khẩu mới',{exact:true}).fill('12345678');await expect(page.getByRole('button',{name:'Xác nhận đặt mật khẩu',exact:true})).toBeDisabled();await page.getByLabel('Nhập lại mật khẩu',{exact:true}).fill('12345678');
 await page.getByRole('button',{name:'Hiện mật khẩu mới',exact:true}).click();await expect(page.getByLabel('Mật khẩu mới',{exact:true})).toHaveAttribute('type','text');
 await page.getByRole('button',{name:'Ẩn mật khẩu mới',exact:true}).click();await expect(page.getByLabel('Mật khẩu mới',{exact:true})).toHaveAttribute('type','password');
 await page.getByLabel('Mã kích hoạt',{exact:true}).fill('01234');await expect(page.getByRole('button',{name:'Xác nhận đặt mật khẩu',exact:true})).toBeDisabled();await page.getByLabel('Mã kích hoạt',{exact:true}).fill('012345');
 await page.getByRole('button',{name:'Xác nhận đặt mật khẩu',exact:true}).click();await expect(page.getByRole('status')).toContainText('thành công');
 expect(f.requests.find(r=>r.path==='/api/v1/auth/account-code')).toMatchObject({csrf:'phone-csrf',body:{phoneNumber:phone,purpose:'ACTIVATE',code:'012345',password:'12345678',confirmation:'12345678'}});
 expect(await page.evaluate(()=>JSON.stringify(localStorage)+JSON.stringify(sessionStorage))).not.toContain('012345');
});
test('recovery issues a six-digit code after confirmation and conceals it after 60 seconds',async({page})=>{
 await page.clock.install();const f=await setup(page,'ACTIVE');await page.goto('/cards/'+id);
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});
 await region.getByRole('button',{name:'Cấp mã khôi phục mật khẩu',exact:true}).click();expect(f.requests.some(r=>r.path.endsWith('/codes'))).toBe(false);
 await region.getByRole('button',{name:'Xác nhận cấp mã',exact:true}).click();
 const code=region.getByRole('status',{name:'Mã khôi phục',exact:true});await expect(code.locator('.account-code-value')).toHaveText('012345');await expect(code).toContainText('24 giờ');
 expect(f.requests.find(r=>r.path.endsWith('/codes'))).toMatchObject({csrf:'phone-csrf',body:{purpose:'RESET'}});
 await page.clock.fastForward(60000);await expect(code).toHaveCount(0);
});

test('recovery accepts six digits including a leading zero and rejects incomplete or nonnumeric codes',async({page})=>{
 const f=await setup(page,'NOT_ISSUED',false);await page.goto('/activate?purpose=RESET');
 const code=page.getByLabel('Mã khôi phục',{exact:true}),submit=page.getByRole('button',{name:'Xác nhận đặt mật khẩu',exact:true});
 await expect(code).toHaveAttribute('inputmode','numeric');await expect(code).toHaveAttribute('placeholder','Nhập mã gồm 6 chữ số');
 await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByLabel('Mật khẩu mới',{exact:true}).fill('12345678');await page.getByLabel('Nhập lại mật khẩu',{exact:true}).fill('12345678');
 for(const invalid of ['01234','0123456','abcdef']){await code.fill(invalid);await expect(submit).toBeDisabled();}
 await code.fill('012345');await expect(submit).toBeEnabled();await submit.click();await expect(page.getByRole('status')).toContainText('thành công');
 expect(f.requests.find(r=>r.path==='/api/v1/auth/account-code')).toMatchObject({csrf:'phone-csrf',body:{phoneNumber:phone,purpose:'RESET',code:'012345',password:'12345678',confirmation:'12345678'}});
 expect(await page.evaluate(()=>JSON.stringify(localStorage)+JSON.stringify(sessionStorage))).not.toContain('012345');
});

for(const purpose of ['ACTIVATE','RESET'])test(`${purpose} explains disabled confirmation for short, mismatched and oversized passwords`,async({page})=>{
 const f=await setup(page,'NOT_ISSUED',false);await page.goto('/activate?purpose='+purpose);
 const password=page.getByLabel('Mật khẩu mới',{exact:true}),confirmation=page.getByLabel('Nhập lại mật khẩu',{exact:true}),submit=page.getByRole('button',{name:'Xác nhận đặt mật khẩu',exact:true});
 await expect(page.locator('#password-hint')).toContainText('ít nhất 8 ký tự');
 await page.getByLabel('Số điện thoại',{exact:true}).fill(phone);await page.getByLabel(purpose==='ACTIVATE'?'Mã kích hoạt':'Mã khôi phục',{exact:true}).fill('a'.repeat(24));
 await password.fill('1234567');await confirmation.fill('1234567');
 await expect(submit).toBeDisabled();await expect(password).toHaveAttribute('aria-invalid','true');await expect(page.locator('#password-feedback')).toContainText('hiện có 7');
 await password.press('Enter');expect(f.requests.some(r=>r.path==='/api/v1/auth/account-code')).toBe(false);
 await password.fill('Password-123');await confirmation.fill('Password-124');await expect(page.locator('#password-feedback')).toBeEmpty();await expect(page.locator('#confirmation-feedback')).toContainText('chưa trùng khớp');await expect(submit).toBeDisabled();
 await password.fill('ế'.repeat(25));await confirmation.fill('ế'.repeat(25));await expect(page.locator('#password-feedback')).toContainText('quá dài');await expect(submit).toBeDisabled();
 await password.fill('ế'.repeat(24));await confirmation.fill('ế'.repeat(24));await expect(page.locator('#password-feedback')).toBeEmpty();await expect(page.locator('#confirmation-feedback')).toBeEmpty();await expect(submit).toBeEnabled();
 await password.fill('abcdefgh');await confirmation.fill('abcdefgh');await expect(submit).toBeEnabled();
 await submit.click();await expect(page.getByRole('status')).toContainText('thành công');expect(f.requests.filter(r=>r.path==='/api/v1/auth/account-code')).toHaveLength(1);
});

test('phone login changes on screen only after the card write is confirmed',async({page})=>{
 const f=await setup(page,'ACTIVE');let commit:()=>void=()=>{};let reached=false;const gate=new Promise<void>(resolve=>commit=resolve);f.onPhoneCommit(async()=>{reached=true;await gate;});
 await page.goto('/cards/'+id);const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await region.getByRole('button',{name:'Đổi số điện thoại',exact:true}).click();
 await expect(region.getByRole('combobox')).toHaveCount(0);await expect(region.getByRole('button',{name:'Tìm lại đầu đọc',exact:true})).toHaveCount(0);
 await expect(region.getByLabel('Lý do thay đổi',{exact:true})).toHaveCount(0);await region.getByLabel('SĐT mới',{exact:true}).fill('0987654321');await expect(region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true})).toBeDisabled();
 await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();await expect(region.getByRole('status')).toContainText('Đã đọc đúng thẻ đang mở');
 await region.screenshot({path:'../.local/phone-change-compact-desktop.png'});await page.setViewportSize({width:390,height:844});await expect(region.getByLabel('SĐT mới',{exact:true})).toBeVisible();expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();await region.screenshot({path:'../.local/phone-change-compact-mobile.png'});
 await region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true}).click();
 await expect.poll(()=>reached).toBeTruthy();expect(f.account().username).toBe(phone);await expect(region.locator('p').filter({hasText:'Tên đăng nhập:'})).toContainText(phone);
 commit();await expect(region.locator('p').filter({hasText:'Tên đăng nhập:'})).toContainText('0987654321');expect(f.requests.find(r=>r.path.endsWith('/phone-changes'))?.body).toMatchObject({phoneNumber:'0987654321'});expect(f.requests.find(r=>r.path.endsWith('/phone-changes'))?.body.reason).toBeUndefined();expect(f.cardReads()).toBe(2);
});

test('phone change can reconnect a missing reader without asking for reader information',async({page})=>{
 const f=await setup(page,'ACTIVE');let connected=false;
 await page.route('http://127.0.0.1:18768/bridge/status',route=>route.fulfill({json:{terminalId:'TEST-QUAY',busy:false,readers:connected?['Phone reader']:[]}}));
 await page.goto('/cards/'+id);const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await region.getByRole('button',{name:'Đổi số điện thoại',exact:true}).click();
 await region.getByLabel('SĐT mới',{exact:true}).fill('0987654321');await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();
 await expect(region.getByRole('alert')).toContainText('Chưa tìm thấy đầu đọc');await expect(region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true})).toBeDisabled();expect(f.requests.some(r=>r.path.endsWith('/phone-changes'))).toBe(false);
 connected=true;await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();await expect(region.getByRole('status')).toContainText('Đã đọc đúng thẻ đang mở');await expect(region.getByLabel('SĐT mới',{exact:true})).toHaveValue('0987654321');
 await region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true}).click();await expect(region.locator('p').filter({hasText:'Tên đăng nhập:'})).toContainText('0987654321');
});

test('lost phone preparation is discarded before any write and a corrected attempt uses a fresh UUID',async({page})=>{
 const f=await setup(page,'ACTIVE');const ids:string[]=[];let writes=0;f.onPhoneCommit(async()=>{writes++;});
 await page.route('**/api/v1/admin/cards/*/phone-changes',async route=>{ids.push(route.request().postDataJSON().id);if(ids.length===1)return route.abort('failed');await route.fallback();});
 await page.route('**/api/v1/card-attempts/card-operations/*/discard',route=>route.fulfill({json:{id:new URL(route.request().url()).pathname.split('/').at(-2),status:'DISCARDED'}}));
 await page.goto('/cards/'+id);const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true});await region.getByRole('button',{name:'Đổi số điện thoại',exact:true}).click();
 await region.getByLabel('SĐT mới',{exact:true}).fill('0987654321');await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();await expect(region.getByRole('status')).toContainText('Đã đọc đúng thẻ đang mở');await region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true}).click();
 await expect(region.getByRole('alert')).toBeVisible();await expect(region.getByLabel('SĐT mới',{exact:true})).toBeEnabled();expect(writes).toBe(0);
 await region.getByLabel('SĐT mới',{exact:true}).fill('0987654322');await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();await expect(region.getByRole('status')).toContainText('Đã đọc đúng thẻ đang mở');await region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true}).click();await expect(region.locator('p').filter({hasText:'Tên đăng nhập:'})).toContainText('0987654322');expect(writes).toBe(1);expect(ids).toHaveLength(2);expect(ids[0]).not.toBe(ids[1]);
});

test('a different card blocks phone changes and replacing the card after reading is checked again',async({page})=>{
 const f=await setup(page,'ACTIVE');f.swapCard('b'.repeat(32));await page.goto('/cards/'+id);
 const region=page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true}),submit=region.getByRole('button',{name:'Xác nhận ghi SĐT lên thẻ',exact:true});await region.getByRole('button',{name:'Đổi số điện thoại',exact:true}).click();await region.getByLabel('SĐT mới',{exact:true}).fill('0987654321');
 await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();await expect(region.getByRole('alert')).toContainText('Thẻ trên đầu đọc khác thẻ đang mở');await expect(submit).toBeDisabled();expect(f.requests.some(r=>r.path.endsWith('/phone-changes'))).toBe(false);
 f.swapCard(handle);await region.getByRole('button',{name:'Đọc thẻ',exact:true}).click();await expect(submit).toBeEnabled();
 f.swapCard('c'.repeat(32));await submit.click();await expect(region.getByRole('alert')).toContainText('Thẻ trên đầu đọc khác thẻ đang mở');await expect(submit).toBeDisabled();expect(f.requests.some(r=>r.path.endsWith('/phone-changes'))).toBe(false);expect(f.account().username).toBe(phone);
});
