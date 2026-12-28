import {test,expect,Page} from '@playwright/test';
const id='10000000-0000-4000-8000-000000000001',handle='a'.repeat(32),instant='2026-12-22T03:00:00Z';
const quote={version:2,basePrice:200000,discounts:[0,50,50,100],priorityCode:1,payable:100000};
const quotes=[quote,{...quote,basePrice:300000,payable:150000},{...quote,basePrice:450000,payable:225000}];
async function setup(page:Page,role='ADMIN',managementStatus='ACTIVE',pinStatus:unknown=null){
 let state={status:managementStatus,version:4,reason:managementStatus==='LOST'?'mất thẻ':''};
 await page.route('**/api/v1/**',route=>{
  const r=route.request(),path=new URL(r.url()).pathname.replace('/api/v1/customer/workspace/','/api/v1/');
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:'admin',displayName:'Quản trị',roles:[role],enabled:true}});
  if(path.startsWith('/api/v1/card-attempts/by-card/'))return route.fulfill({json:[]});
  if(path.startsWith('/api/v1/card-attempts/')&&path.endsWith('/discard'))return route.fulfill({json:{id:path.split('/')[5],status:'DISCARDED'}});  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/action-grants')){expect(r.postDataJSON().pin).toBeUndefined();expect(r.postDataJSON().newPin).toBeUndefined();return route.fulfill({json:{token:'f'.repeat(64)}});}
  if(path.endsWith('/reissue'))return route.fulfill({json:null});
  if(path.endsWith('/photo'))return route.fulfill({status:204});
  if(path.endsWith('/pin-status'))return route.fulfill({json:{snapshot:pinStatus}});
  if(path==='/api/v1/cards/'+id)return route.fulfill({json:{id,cardCode:'BUS-2026-001',cardHandle:handle,createdBy:'admin',fullName:'Tên lúc phát hành',birthDate:'2000-01-01',priorityCode:0,status:'CONFIRMED',createdAt:instant,confirmedAt:instant,terminalId:'COUNTER'}});
  if(path.endsWith('/maintenance'))return route.fulfill({json:{snapshot:{revision:2,fullName:'Nguyễn Minh Anh',birthDate:'2005-03-10',priorityCode:1,photoLength:0,observedAt:instant},operations:[]}});
  if(path.endsWith('/management')){if(r.method()==='PATCH'){expect(r.postDataJSON().expectedVersion).toBe(state.version);state={status:r.postDataJSON().status,version:state.version+1,reason:r.postDataJSON().reason};}return route.fulfill({json:state});}
  if(path.endsWith('/wallet'))return route.fulfill({json:{snapshot:{balance:350000,counter:1,observedAt:instant},transactions:[{id:'topup-1',amount:350000,balanceBefore:0,balanceAfter:350000,counter:1,status:'SUCCESS',createdAt:instant,confirmedAt:instant}]}});
  if(path.endsWith('/travel'))return route.fulfill({json:{snapshot:{passScope:1,passStart:'2026-12-01',passEnd:'2026-12-30',observedAt:instant},transactions:[{id:'trip-1',kind:'TRIP',route:1,station:1,date:'2026-12-22',status:'SUCCESS',charge:0,balanceAfter:350000,fee:0,createdAt:instant,confirmedAt:instant}]}});
  return route.fulfill({json:{}});
 });
 await page.route('http://127.0.0.1:18768/bridge/status',r=>r.fulfill({json:{terminalId:'COUNTER',busy:false,readers:['Test reader']}}));
 await page.goto('/cards/'+id);
}

test('overview uses current profile and keeps history and action forms out of the initial screen',async({page})=>{
 await setup(page);
 await expect(page.getByRole('heading',{name:'Nguyễn Minh Anh',exact:true})).toBeVisible();
 await expect(page.getByText('Học sinh',{exact:true})).toBeVisible();
 await expect(page.locator('.detail-fields dt')).toHaveText(['Số điện thoại','Ngày sinh','Ngày phát hành']);
 await expect(page.getByRole('table')).toHaveCount(0);
 await expect(page.getByRole('textbox')).toHaveCount(0);
 await expect(page.getByText(handle,{exact:true})).toHaveCount(0);
 await expect(page.locator('app-web-top-up')).toHaveCount(0);
 await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();
 await expect(page.getByRole('columnheader',{name:'Giao dịch',exact:true})).toBeVisible();
 await expect(page.getByRole('columnheader',{name:'Số tiền nạp',exact:true})).toHaveCount(0);
 await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).click();
 await expect(page.getByRole('columnheader',{name:'Số tiền nạp',exact:true})).toBeVisible();
 await page.reload();
 await expect(page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true})).toHaveAttribute('aria-selected','true');
 await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).press('Home');
 await expect(page.getByRole('tab',{name:'Thông tin thẻ',exact:true})).toBeFocused();
 await expect(page.getByRole('table')).toBeHidden();
 await page.screenshot({path:'test-results/card-detail-overview.png',fullPage:true});
});

test('unlock only appears for a locked management state and requires a reason',async({page})=>{
 await setup(page,'ADMIN','SUSPENDED');
 await page.getByRole('button',{name:'Mở khóa thẻ',exact:true}).click();
 await expect(page.getByRole('button',{name:'Xác nhận mở khóa',exact:true})).toBeDisabled();
 await page.getByLabel('Lý do thay đổi trạng thái').fill('Đã kiểm tra giấy tờ chủ thẻ');
 await page.getByRole('button',{name:'Xác nhận mở khóa',exact:true}).click();
 await page.getByRole('dialog',{name:'Xác nhận đổi trạng thái'}).getByRole('button',{name:'Đồng ý đổi trạng thái'}).click();
 await expect(page.getByRole('button',{name:'Mở khóa thẻ',exact:true})).toHaveCount(0);
 await expect(page.getByRole('region',{name:'Trạng thái quản lý'})).toContainText('Hoạt động');
});

for(const role of ['ADMIN','USER'])test(`${role} sees lost status without card actions or application account even through action links`,async({page})=>{
 const accountRequests:string[]=[];page.on('request',r=>{if(new URL(r.url()).pathname.startsWith('/api/v1/admin/cards/')&&new URL(r.url()).pathname.endsWith('/account'))accountRequests.push(r.url());});
 await setup(page,role,'LOST',{blocked:true,remainingAttempts:0,observedAt:instant});
 for(const action of ['', 'pin', 'edit', 'topup', 'pass']){
  await page.goto('/cards/'+id+(action?'?action='+action:''));
  const management=page.getByRole('region',{name:'Trạng thái quản lý',exact:true});await expect(management.locator('.badge')).toHaveText('Báo mất');
  await expect(management.getByRole('button')).toHaveCount(0);await expect(management.getByText('Lý do:',{exact:false})).toHaveCount(0);
  await expect(page.locator('.identity-meta .badge')).toHaveText('Báo mất');
  await expect(page.getByRole('status',{name:'Thẻ bị khóa',exact:true})).toHaveCount(0);
  await expect(page.locator('app-card-account, app-web-card-action, app-web-top-up, app-card-maintenance, app-customer-card-action')).toHaveCount(0);
  for(const name of ['Reset PIN thẻ','Nạp tiền','Đăng ký vé tháng','Chỉnh sửa thông tin'])await expect(page.getByRole('button',{name,exact:true})).toHaveCount(0);
  await expect(page.getByRole('heading',{name:'Thông tin thẻ',exact:true})).toBeVisible();
 }
 expect(accountRequests).toEqual([]);
 await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();await expect(page.getByRole('columnheader',{name:'Giao dịch',exact:true})).toBeVisible();
});

test('reporting a card lost immediately hides account information and all card actions',async({page})=>{
 await setup(page);
 await expect(page.getByRole('region',{name:'Tài khoản ứng dụng',exact:true})).toBeVisible();
 await page.getByRole('button',{name:'Đổi trạng thái',exact:true}).click();
 await page.getByLabel('Trạng thái quản lý mới').selectOption('LOST');await page.getByLabel('Lý do thay đổi trạng thái').fill('Chủ thẻ thông báo mất thẻ');
 await page.getByTestId('management-save').click();await page.getByRole('dialog',{name:'Xác nhận đổi trạng thái'}).getByRole('button',{name:'Đồng ý đổi trạng thái'}).click();
 const management=page.getByRole('region',{name:'Trạng thái quản lý',exact:true});await expect(management.locator('.badge')).toHaveText('Báo mất');
 await expect(management.getByRole('button')).toHaveCount(0);await expect(management.getByRole('textbox')).toHaveCount(0);
 await expect(page.locator('app-card-account')).toHaveCount(0);await expect(page.locator('.identity-meta .badge')).toHaveText('Báo mất');
 for(const name of ['Reset PIN thẻ','Nạp tiền','Đăng ký vé tháng','Chỉnh sửa thông tin'])await expect(page.getByRole('button',{name,exact:true})).toHaveCount(0);
});

for(const role of ['ADMIN','USER'])test(`${role} sees a locked card with only the two administrator unlock choices`,async({page})=>{
 await setup(page,role,'ACTIVE',{blocked:true,remainingAttempts:0,observedAt:instant});
 const notice=page.getByRole('status',{name:'Thẻ bị khóa',exact:true});await expect(notice).toContainText('Thẻ đã bị khóa');
 const management=page.getByRole('region',{name:'Trạng thái quản lý',exact:true});await expect(management).toContainText('Bị khóa');
 await expect(page.locator('.identity-meta .badge')).toHaveText('Bị khóa');await expect(page.locator('app-card-account')).toHaveCount(0);
 for(const name of ['Nạp tiền','Đăng ký vé tháng','Chỉnh sửa thông tin','Reset PIN thẻ'])await expect(page.getByRole('button',{name,exact:true})).toHaveCount(0);
 if(role==='ADMIN'){
  await expect(management.getByRole('button')).toHaveText(['Mở khóa thẻ','Mở khóa thẻ và reset mã PIN']);
  await management.getByRole('button',{name:'Mở khóa thẻ',exact:true}).click();await expect(page.getByRole('heading',{name:'Mở khóa thẻ',exact:true})).toBeVisible();
 }else{await expect(notice).toContainText('mang thẻ đến quầy');await expect(management.getByRole('button')).toHaveCount(0);}
 await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();
});

test('unlock without reset confirms keeping the existing PIN and only then sends UNLOCK_PIN',async({page})=>{
 await setup(page,'ADMIN','ACTIVE',{blocked:true,remainingAttempts:0,observedAt:instant});let unlocked=false,writes=0;const grants:any[]=[];
 await page.route('**/api/v1/cards/by-handle/*/pin-status',r=>r.fulfill({json:{snapshot:unlocked?null:{blocked:true,remainingAttempts:0,observedAt:instant}}}));
 await page.route('**/api/v1/bridge/action-grants',r=>{grants.push(r.request().postDataJSON());return r.fulfill({json:{token:'f'.repeat(64)}});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',r=>{const request=r.request().postDataJSON();expect(request.pin).toBeUndefined();expect(request.newPin).toBeUndefined();writes++;unlocked=true;return r.fulfill({json:{id:request.requestId,status:'CONFIRMED',message:'Đã mở khóa thẻ. Khách tiếp tục sử dụng PIN cũ.'}});});
 await page.getByRole('region',{name:'Trạng thái quản lý',exact:true}).getByRole('button',{name:'Mở khóa thẻ',exact:true}).click();
 const action=page.locator('app-web-card-action');await expect(action).toContainText('Giữ nguyên PIN hiện tại');await action.getByRole('button',{name:'Mở khóa thẻ',exact:true}).click();
 const dialog=page.getByRole('dialog',{name:'Xác nhận mở khóa thẻ',exact:true});await expect(dialog).toContainText('giữ nguyên PIN');expect(writes).toBe(0);expect(grants).toHaveLength(0);
 await dialog.getByRole('button',{name:'Đồng ý mở khóa thẻ',exact:true}).click();await expect(action.getByRole('status')).toContainText('PIN cũ');
 expect(writes).toBe(1);expect(grants[0].action).toEqual({kind:'UNLOCK_PIN'});await expect(page.locator('.identity-meta .badge')).toHaveText('Đã phát hành');
});

test('PIN lock polling retains a known lock through errors and clears it only after a successful observation',async({page})=>{
 await page.clock.install();await setup(page);
 await expect(page.getByRole('button',{name:'Làm mới',exact:true})).toBeEnabled();await expect(page.locator('.identity-meta .badge').filter({hasText:'Bị khóa'})).toHaveCount(0);
 let state:'BLOCKED'|'ERROR'|'ACTIVE'='BLOCKED';let reads=0;
 await page.route('**/api/v1/cards/by-handle/*/pin-status',r=>{reads++;return state==='ERROR'?r.fulfill({status:503,json:{}}):r.fulfill({json:{snapshot:{blocked:state==='BLOCKED',remainingAttempts:state==='BLOCKED'?0:5,observedAt:instant}}});});
 await page.clock.runFor(10000);await expect(page.locator('.identity-meta .badge').filter({hasText:'Bị khóa'})).toBeVisible();
 state='ERROR';await page.clock.runFor(10000);await expect.poll(()=>reads).toBe(2);await expect(page.locator('.identity-meta .badge').filter({hasText:'Bị khóa'})).toBeVisible();
 state='ACTIVE';await page.clock.runFor(10000);await expect(page.locator('.identity-meta .badge').filter({hasText:'Bị khóa'})).toHaveCount(0);await expect(page.getByRole('status',{name:'Thẻ bị khóa',exact:true})).toHaveCount(0);
});

test('pass purchase confirms and automatically reconciles a lost response without browser resume state',async({page})=>{
 await setup(page);let sent:any=null,pending:any=null,calls=0;
 await page.route('**/api/v1/card-attempts/**',route=>{const path=new URL(route.request().url()).pathname.replace('/api/v1/customer/workspace/','/api/v1/');if(path.endsWith('/discard'))return route.fulfill({status:409,json:{code:'WRITE_OUTCOME_PENDING'}});return route.fulfill({json:pending?[pending]:[]});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{
  const r=route.request().postDataJSON();
  expect(r.pin).toBeUndefined();expect(r.newPin).toBeUndefined();if(r.mode==='PREVIEW')return route.fulfill({json:{id:r.requestId,status:'PREVIEW',previewId:'20000000-0000-4000-8000-000000000001',balance:350000,quotes,message:'Đã đọc thẻ'}});
  calls++;if(calls===1){sent=r;pending={id:r.requestId,type:'travel-intents',terminalId:'COUNTER',writeStarted:true,kind:'PASS',scope:1,start:new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Ho_Chi_Minh'}).format(new Date()),expectedFee:100000,feeConfirmed:false};return route.fulfill({status:503,json:{message:'Mất phản hồi thử nghiệm'}});}
  expect(r.requestId).toBe(sent.requestId);expect(r.mode).toBe('RECOVER');expect(r.pin).toBeUndefined();expect(r.newPin).toBeUndefined();
  pending=null;return route.fulfill({json:{id:r.requestId,status:'SUCCESS',message:'Đã đăng ký vé tháng'}});
 });
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();
 const action=page.locator('app-web-card-action');
 await expect(action.locator('input[type=password]')).toHaveCount(0);
 await expect(action).toContainText('100.000');
 await action.locator('.pass-footer button').click();
 const confirmation=page.getByRole('dialog',{name:'Xác nhận vé tháng'});await expect(confirmation).toContainText('100.000');expect(calls).toBe(0);
 await confirmation.getByRole('button',{name:'Hủy',exact:true}).click();expect(calls).toBe(0);await action.locator('.pass-footer button').click();
 const grantRequest=page.waitForRequest(r=>r.url().endsWith('/action-grants')&&r.postDataJSON().action.kind==='PASS');
 await confirmation.getByRole('button',{name:'Xác nhận thanh toán'}).click();
 expect((await grantRequest).postDataJSON().action).toMatchObject({kind:'PASS',scope:1,expectedFee:100000,feeConfirmed:false});
 await expect(action.getByRole('status')).toContainText('Đã đăng ký vé tháng');await expect(action.getByRole('button',{name:'Đối chiếu kết quả',exact:true})).toHaveCount(0);
 expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toContain('234567');
 expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toContain('f'.repeat(64));
 await page.reload();await expect(page.getByRole('button',{name:'Đối chiếu kết quả',exact:true})).toHaveCount(0);
 expect(calls).toBe(2);
});

test('stale failed pass drafts never lock a new scope, date or price',async({page})=>{
 await setup(page);await page.evaluate(({handle})=>sessionStorage.setItem('transport-card-action:admin:'+handle+':PASS',JSON.stringify({requestId:'11111111-1111-4111-8111-111111111111',cardHandle:handle,terminalId:'COUNTER',dispatched:false,action:{kind:'PASS',scope:1,start:'2020-01-01',expectedFee:123,feeConfirmed:false}})),{handle});let submitted:any;
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{const r=route.request().postDataJSON();if(r.mode==='PREVIEW')return route.fulfill({json:{id:r.requestId,status:'PREVIEW',previewId:crypto.randomUUID(),balance:500000,quotes}});submitted=r;return route.fulfill({json:{id:r.requestId,status:'SUCCESS',message:'Đã đăng ký vé tháng'}});});
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();const action=page.locator('app-web-card-action');await action.getByRole('button',{name:'Tàu điện · MET30',exact:true}).click();await action.locator('.pass-footer button').click();await page.getByRole('dialog',{name:'Xác nhận vé tháng'}).getByRole('button',{name:'Xác nhận thanh toán'}).click();await expect(action.getByRole('status')).toContainText('Đã đăng ký');expect(submitted.requestId).not.toBe('11111111-1111-4111-8111-111111111111');await expect(action.getByRole('alert')).toHaveCount(0);expect(await page.evaluate(()=>Object.keys(sessionStorage).filter(k=>k.startsWith('transport-card-action:')))).toEqual([]);
});

test('returning from top-up reads the new card balance and purchases from the fresh preview',async({page})=>{
 await setup(page);let balance=0,credits=0,purchases=0;const previews:string[]=[];let passes:{scope:number;start:string;end:string}[]=[];
 await page.route('**/api/v1/cards/by-handle/*/wallet',route=>route.fulfill({json:{snapshot:{balance,counter:credits+purchases,observedAt:instant},transactions:[]}}));
 await page.route('http://127.0.0.1:18768/bridge/top-up',route=>{const body=route.request().postDataJSON();expect(body.mode).toBe('SUBMIT');credits++;balance+=body.amount;return route.fulfill({json:{id:body.requestId,status:'SUCCESS',amount:body.amount,balanceAfter:balance,counter:credits+purchases,message:'Đã nạp tiền'}});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{const body=route.request().postDataJSON();expect(body.pin).toBeUndefined();if(body.mode==='PREVIEW'){const previewId=crypto.randomUUID();previews.push(previewId);return route.fulfill({json:{id:body.requestId,status:'PREVIEW',previewId,bookingDate:'2026-12-23',balance,passes,quotes}});}expect(body.mode).toBe('SUBMIT');expect(body.previewId).toBe(previews[1]);expect(balance).toBe(100000);purchases++;balance-=100000;passes=[{scope:1,start:'2026-12-23',end:'2027-01-21'}];return route.fulfill({json:{id:body.requestId,status:'SUCCESS',message:'Đã đăng ký vé tháng'}});});
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();const action=page.locator('app-web-card-action');await expect(action.locator('.pass-wallet strong')).toHaveText(/^0\s*[₫đ]$/);
 await page.getByRole('button',{name:'Nạp tiền',exact:true}).click();const topup=page.locator('app-web-top-up');await topup.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await page.getByRole('dialog',{name:'Xác nhận nạp tiền',exact:true}).getByRole('button',{name:'Đã chuyển tiền',exact:true}).click();await expect(topup.getByRole('status')).toContainText('Đã nạp tiền');
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();await expect(action.locator('.pass-wallet strong')).toHaveText(/100\.000/);expect(previews).toHaveLength(2);
 await action.locator('.pass-footer button').click();await page.getByRole('dialog',{name:'Xác nhận vé tháng'}).getByRole('button',{name:'Xác nhận thanh toán'}).click();await expect(action.getByTestId('pass-period')).toHaveText('Hiệu lực: 22/01/2027 – 20/02/2027');await expect(action.locator('.pass-wallet strong')).toHaveText(/^0\s*[₫đ]$/);
 await page.getByRole('button',{name:'Nạp tiền',exact:true}).click();await expect(topup.getByRole('button',{name:'Xác nhận nạp tiền',exact:true})).toBeEnabled();await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();await expect(action.getByTestId('pass-period')).toHaveText('Hiệu lực: 22/01/2027 – 20/02/2027');await expect(action.locator('.pass-wallet strong')).toHaveText(/^0\s*[₫đ]$/);expect(previews).toHaveLength(4);expect(credits).toBe(1);expect(purchases).toBe(1);
});

test('revisiting history tabs and card information reloads synchronized data',async({page})=>{
 await setup(page);let count=1,balance=100000;
 await page.route('**/api/v1/cards/by-handle/*/wallet',route=>route.fulfill({json:{snapshot:{balance,counter:count,observedAt:instant},transactions:Array.from({length:count},(_,i)=>({id:'credit-'+i,amount:100000,balanceBefore:i*100000,balanceAfter:(i+1)*100000,counter:i+1,status:'SUCCESS',createdAt:instant,confirmedAt:instant}))}}));
 await page.route('**/api/v1/cards/by-handle/*/travel',route=>route.fulfill({json:{snapshot:null,transactions:Array.from({length:count},(_,i)=>({id:'trip-'+i,kind:'TRIP',route:1,station:1,date:'2026-12-23',status:'SUCCESS',charge:8000,balanceAfter:balance,fee:0,createdAt:instant,confirmedAt:instant}))}}));
 await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).click();await expect(page.locator('app-card-wallet tbody tr')).toHaveCount(1);await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();await expect(page.locator('app-card-travel tbody tr')).toHaveCount(1);
 count=2;balance=250000;await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).click();await expect(page.locator('app-card-wallet tbody tr')).toHaveCount(2);await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();await expect(page.locator('app-card-travel tbody tr')).toHaveCount(2);
 await page.getByRole('tab',{name:'Thông tin thẻ',exact:true}).click();await expect(page.locator('.card-summary-item').first().locator('strong')).toHaveText(/250\.000/);
});

test('cash passes require collection confirmation, keep the wallet unchanged and show their payment method',async({page})=>{
 await setup(page);const grants:any[]=[];let purchases=0,booked=false;
 await page.route('**/api/v1/bridge/action-grants',route=>{const body=route.request().postDataJSON();if(body.action.kind==='PASS')grants.push(body.action);return route.fulfill({json:{token:'f'.repeat(64)}});});
 await page.route('**/api/v1/cards/by-handle/*/wallet',route=>route.fulfill({json:{snapshot:{balance:0,counter:booked?1:0,observedAt:instant},transactions:[]}}));
 await page.route('**/api/v1/cards/by-handle/*/travel',route=>route.fulfill({json:{snapshot:null,transactions:booked?[{id:'cash-pass',kind:'RENEW',route:1,station:0,date:'2026-12-23',allowWallet:false,feeConfirmed:true,fee:100000,charge:0,balanceBefore:0,balanceAfter:0,status:'SUCCESS',result:'SUCCESS',reason:'OK',createdAt:instant,confirmedAt:instant}]:[]}}));
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{const r=route.request().postDataJSON();expect(r.pin).toBeUndefined();if(r.mode==='PREVIEW')return route.fulfill({json:{id:r.requestId,status:'PREVIEW',previewId:crypto.randomUUID(),balance:0,quotes,bookingDate:'2026-12-23',passes:booked?[{scope:1,start:'2026-12-23',end:'2027-01-21'}]:[]}});expect(r.mode).toBe('SUBMIT');purchases++;booked=true;return route.fulfill({json:{id:r.requestId,status:'SUCCESS',balanceAfter:0,message:'Đã đăng ký vé tháng bằng tiền mặt. Số dư ví được giữ nguyên.'}});});
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();const action=page.locator('app-web-card-action');await expect(action.getByRole('radio',{name:'Số dư ví',exact:true})).toBeChecked();await action.getByRole('radio',{name:'Tiền mặt',exact:true}).check();await action.locator('.pass-footer button').click();const dialog=page.getByRole('dialog',{name:'Xác nhận vé tháng'});await expect(dialog).toContainText('100.000');await expect(dialog).toContainText('Nhân viên xác nhận đã thu đủ tiền mặt');await expect(dialog).toContainText('Số dư ví được giữ nguyên');expect(grants).toHaveLength(0);expect(purchases).toBe(0);await dialog.getByRole('button',{name:'Hủy',exact:true}).click();
 await action.getByRole('radio',{name:'Số dư ví',exact:true}).check();await action.locator('.pass-footer button').click();await expect(dialog).toContainText('Thanh toán bằng số dư ví');await expect(dialog.getByRole('button',{name:'Đã thu tiền mặt',exact:true})).toHaveCount(0);await dialog.getByRole('button',{name:'Hủy',exact:true}).click();expect(grants).toHaveLength(0);
 await action.getByRole('radio',{name:'Tiền mặt',exact:true}).check();await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();await page.screenshot({path:'test-results/monthly-pass-cash-mobile.png',fullPage:true});await action.locator('.pass-footer button').click();await dialog.getByRole('button',{name:'Đã thu tiền mặt',exact:true}).click();await expect(action.getByRole('status')).toContainText('bằng tiền mặt');await expect(action.locator('.pass-wallet strong')).toHaveText(/^0\s*[₫đ]$/);expect(purchases).toBe(1);expect(grants).toEqual([{kind:'PASS',scope:1,start:'2026-12-23',feeConfirmed:true,expectedFee:100000}]);
 await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();const history=page.locator('app-card-travel');await history.getByText('Xem thêm',{exact:true}).click();await expect(history.getByText('Tiền mặt',{exact:true})).toBeVisible();await expect(history.getByText('100.000 ₫',{exact:true})).toBeVisible();
});

test('insufficient wallet shows only its message and links to simulated top-up before buying a pass',async({page})=>{
 await setup(page);let transferred=false,grants=0,credits=0;const passGrants:any[]=[];
 await page.route('**/api/v1/bridge/action-grants',r=>{const body=r.request().postDataJSON();if(body.action.kind==='PASS')passGrants.push(body.action);return r.fulfill({json:{token:'f'.repeat(64)}});});
 await page.route('**/api/v1/bridge/top-up-grants',r=>{grants++;return r.fulfill({json:{token:'f'.repeat(64)}});});
 await page.route('http://127.0.0.1:18768/bridge/top-up',r=>{credits++;transferred=true;const body=r.request().postDataJSON();return r.fulfill({json:{id:body.requestId,status:'SUCCESS',amount:body.amount,balanceAfter:body.amount,counter:1,message:'Đã nạp tiền'}});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',r=>{const body=r.request().postDataJSON();if(body.mode==='PREVIEW')return r.fulfill({json:{id:body.requestId,status:'PREVIEW',previewId:crypto.randomUUID(),balance:transferred?100000:0,quotes}});return r.fulfill({json:{id:body.requestId,status:transferred?'SUCCESS':'REJECTED',reason:transferred?'OK':'INSUFFICIENT',message:transferred?'Đã đăng ký vé tháng':'Số dư không đủ',balanceAfter:0}});});
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();const action=page.locator('app-web-card-action');
 await expect(action.getByLabel('Thanh toán',{exact:true})).toHaveCount(0);await expect(action.getByText('Đã thu tiền tại quầy',{exact:true})).toHaveCount(0);
 async function buy(){await expect(action.locator('input[type=password],input[type=checkbox]')).toHaveCount(0);await expect(action.getByTestId('pass-period')).toBeVisible();await action.locator('.pass-footer button').click();await page.getByRole('dialog',{name:'Xác nhận vé tháng'}).getByRole('button',{name:'Xác nhận thanh toán'}).click();}
 await buy();await expect(action.getByRole('status')).toHaveText('Số dư không đủ');await action.getByRole('button',{name:'Nạp tiền',exact:true}).click();
 const topUp=page.locator('app-web-top-up');await expect(topUp).toBeVisible();await topUp.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();const dialog=page.getByRole('dialog',{name:'Xác nhận nạp tiền',exact:true});
 await expect(dialog).not.toContainText('mô phỏng');await expect(dialog).not.toContainText('thu tiền');expect(grants).toBe(0);expect(credits).toBe(0);await expect(dialog.locator('img,canvas')).toHaveCount(0);
 await dialog.getByRole('button',{name:'Đã chuyển tiền',exact:true}).click();await expect(topUp.getByRole('status')).toContainText('Đã nạp tiền');expect(grants).toBe(1);expect(credits).toBe(1);
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();await buy();await expect(action.getByRole('status')).toContainText('Đã đăng ký vé tháng');expect(passGrants).toHaveLength(2);expect(passGrants.every(g=>g.feeConfirmed===false)).toBeTruthy();
});

test('monthly periods are read-only: today for new rights and previous end plus one for following rights',async({page})=>{
 await setup(page);const actions:any[]=[];let purchases=0;let passes:{scope:number;start:string;end:string}[]=[];
 await page.route('**/api/v1/bridge/action-grants',r=>{const body=r.request().postDataJSON();if(body.action.kind==='PASS')actions.push(body.action);return r.fulfill({json:{token:'f'.repeat(64)}});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',r=>{const body=r.request().postDataJSON();if(body.mode==='PREVIEW')return r.fulfill({json:{id:body.requestId,status:'PREVIEW',previewId:crypto.randomUUID(),bookingDate:'2026-12-23',passes,balance:1000000,quotes}});purchases++;passes=[{scope:1,start:'2026-12-23',end:purchases===1?'2027-01-21':'2027-02-20'}];return r.fulfill({json:{id:body.requestId,status:'SUCCESS',reason:'OK',message:'Đã đăng ký vé tháng',balanceAfter:500000}});});
 await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();const action=page.locator('app-web-card-action');await expect(action.locator('input[type=date]')).toHaveCount(0);
 async function buy(){const before=purchases;await action.locator('.pass-footer button').click();await page.getByRole('dialog',{name:'Xác nhận vé tháng'}).getByRole('button',{name:'Xác nhận thanh toán'}).click();await expect.poll(()=>purchases).toBe(before+1);await expect(action.getByRole('status')).toContainText('Đã đăng ký vé tháng');}
 await expect(action.getByTestId('pass-period')).toHaveText('Hiệu lực: 23/12/2026 – 21/01/2027');await buy();expect(actions[0].start).toBe('2026-12-23');
 await expect(action.getByTestId('pass-period')).toHaveText('Hiệu lực: 22/01/2027 – 20/02/2027');await buy();expect(actions[1].start).toBe('2027-01-22');
 await action.getByRole('button',{name:'Liên tuyến · ALL30',exact:true}).click();await expect(action.getByTestId('pass-period')).toHaveText('Hiệu lực: 21/02/2027 – 22/03/2027');
 await action.getByRole('button',{name:'Tàu điện · MET30',exact:true}).click();await expect(action.getByTestId('pass-period')).toHaveText('Hiệu lực: 23/12/2026 – 21/01/2027');
 await action.getByRole('button',{name:'Liên tuyến · ALL30',exact:true}).click();await page.screenshot({path:'test-results/monthly-pass-desktop.png',fullPage:true});await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();await page.screenshot({path:'test-results/monthly-pass-mobile.png',fullPage:true});await buy();expect(actions[2].start).toBe('2027-02-21');expect(actions).toHaveLength(3);
});

test('PIN reset confirms 111111 and sends no customer PIN',async({page})=>{
 await setup(page,'ADMIN','ACTIVE',{blocked:true,remainingAttempts:0,observedAt:instant});let localPayload:any;let reset=false;
 await page.route('**/api/v1/cards/by-handle/*/pin-status',r=>r.fulfill({json:{snapshot:reset?null:{blocked:true,remainingAttempts:0,observedAt:instant}}}));
 await expect(page.locator('.identity-meta .badge').filter({hasText:'Bị khóa'})).toBeVisible();
 const grants:any[]=[];await page.route('**/api/v1/bridge/action-grants',r=>{grants.push(r.request().postDataJSON());return r.fulfill({json:{token:'f'.repeat(64)}});});
 await page.route('http://127.0.0.1:18768/bridge/card-action',r=>{localPayload=r.request().postDataJSON();reset=true;return r.fulfill({json:{id:localPayload.requestId,status:'CONFIRMED',message:'Đã reset PIN về 111111. Khách cần đổi PIN ở lần sử dụng tiếp theo.'}});});
 await page.getByRole('button',{name:'Mở khóa thẻ và reset mã PIN',exact:true}).click();const action=page.locator('app-web-card-action');await expect(action.locator('input[type=password]')).toHaveCount(0);
 await action.getByRole('button',{name:'Reset PIN',exact:true}).click();const dialog=page.getByRole('dialog',{name:'Xác nhận reset PIN'});await expect(dialog).toContainText('111111');expect(grants).toHaveLength(0);expect(localPayload).toBeUndefined();
 await dialog.getByRole('button',{name:'Hủy',exact:true}).click();expect(grants).toHaveLength(0);await action.getByRole('button',{name:'Reset PIN',exact:true}).click();await dialog.getByRole('button',{name:'Đồng ý reset PIN'}).click();
 await expect(action.getByRole('status')).toContainText('Đã reset PIN về 111111');expect(localPayload.pin).toBeUndefined();expect(localPayload.newPin).toBeUndefined();expect(grants[0].action).toEqual({kind:'RESET_PIN'});
 await expect(page.locator('.identity-meta .badge').filter({hasText:'Bị khóa'})).toHaveCount(0);
 expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toMatch(/234567|345678/);
 await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();await page.reload();
 await expect(page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true})).toHaveAttribute('aria-selected','true');
});

test('USER shares detail screens with restricted actions and mobile tabs do not overflow',async({page})=>{
 await setup(page,'USER');await expect(page).toHaveURL(new RegExp('/cards/'+id));await expect(page.getByRole('button',{name:'Nạp tiền',exact:true})).toBeVisible();await expect(page.getByRole('button',{name:'Reset PIN thẻ',exact:true})).toHaveCount(0);await expect(page.getByRole('button',{name:'Đổi trạng thái',exact:true})).toHaveCount(0);
 for(const role of ['USER','ADMIN']){
  await page.unrouteAll({behavior:'wait'});await setup(page,role);await page.setViewportSize({width:390,height:844});
  for(const name of ['Thông tin thẻ','Lịch sử giao dịch','Lịch sử nạp tiền']){await page.getByRole('tab',{name,exact:true}).click();expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();}
 }
 await page.screenshot({path:'test-results/card-detail-mobile.png',fullPage:true});
});
