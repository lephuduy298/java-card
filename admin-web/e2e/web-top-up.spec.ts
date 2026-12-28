import {test,expect,Page} from '@playwright/test';
const id='00000000-0000-0000-0000-000000000001',handle='a'.repeat(32);
async function open(page:Page,role='ADMIN'){
 await page.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname.replace('/api/v1/customer/workspace/','/api/v1/');
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:'admin',displayName:'Admin',enabled:true,roles:[role]}});
  if(path.startsWith('/api/v1/card-attempts/by-card/'))return route.fulfill({json:[]});
  if(path.startsWith('/api/v1/card-attempts/')&&path.endsWith('/discard'))return route.fulfill({json:{id:path.split('/')[5],status:'DISCARDED'}});  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/top-up-grants')){expect(route.request().postDataJSON().pin).toBeUndefined();return route.fulfill({json:{token:'f'.repeat(64)}});}
  if(path.endsWith('/wallet'))return route.fulfill({json:{snapshot:{balance:0,counter:0,observedAt:'2026-12-04T00:00:00Z'},transactions:[]}});
  if(path==='/api/v1/cards/'+id)return route.fulfill({json:{id,cardCode:'TEST-001',cardHandle:handle,createdBy:'admin',status:'CONFIRMED',fullName:'Demo',birthDate:'2000-01-01',priorityCode:0}});
  if(path.endsWith('/photo'))return route.fulfill({status:204});
  return route.fulfill({json:{snapshot:null,operations:[]}});
 });
 await page.route('http://127.0.0.1:18768/bridge/status',route=>{expect(route.request().headers()['authorization']).toBeUndefined();return route.fulfill({json:{terminalId:'TEST-QUAY',backend:'http://127.0.0.1:8081',busy:false,readers:['Demo reader']}});});
 await page.goto('/cards/'+id);
 if(role==='ADMIN')await page.getByRole('button',{name:'Nạp tiền',exact:true}).click();
}
async function approveTopUp(page:Page){
 await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();
 const dialog=page.getByRole('dialog',{name:'Xác nhận nạp tiền',exact:true});await expect(dialog).toBeVisible();
 await dialog.getByRole('button',{name:'Đã chuyển tiền',exact:true}).click();
}
test('confirmation shows the exact card and amount and cancellation creates no financial request',async({page})=>{
 await open(page);let grants=0,writes=0;
 page.on('request',r=>{if(r.url().endsWith('/top-up-grants'))grants++;if(r.url().endsWith('/bridge/top-up'))writes++;});
 await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();
 const dialog=page.getByRole('dialog',{name:'Xác nhận nạp tiền',exact:true});await expect(dialog).toContainText('TEST-001');await expect(dialog).toContainText('100.000');expect(grants).toBe(0);expect(writes).toBe(0);
 await dialog.getByRole('button',{name:'Hủy',exact:true}).click();await expect(dialog).not.toBeVisible();await expect(page.getByLabel('PIN nạp tiền',{exact:true})).toHaveCount(0);
 await page.getByLabel('Số tiền nạp',{exact:true}).fill('250000');await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await expect(dialog).toContainText('250.000');
 await page.screenshot({path:'test-results/web-top-up-confirmation.png',fullPage:true});await dialog.press('Escape');await expect(dialog).not.toBeVisible();expect(grants).toBe(0);expect(writes).toBe(0);
 expect(await page.evaluate(()=>Object.keys(sessionStorage).filter(k=>k.startsWith('transport-topup:')))).toEqual([]);
});
test('invalid amount displays an error and valid simulated transfer needs no PIN',async({page})=>{
 await open(page);let writes=0;page.on('request',r=>{if(r.url().endsWith('/top-up-grants')||r.url().endsWith('/bridge/top-up'))writes++;});
 await page.getByLabel('Số tiền nạp',{exact:true}).fill('0');await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Nhập số tiền nguyên');
 await expect(page.getByRole('dialog')).not.toBeVisible();expect(writes).toBe(0);
 await page.getByLabel('Số tiền nạp',{exact:true}).fill('100000');await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await expect(page.getByRole('dialog')).not.toContainText('mô phỏng');
 await expect(page.getByLabel('PIN nạp tiền',{exact:true})).toHaveCount(0);expect(writes).toBe(0);
});
test('lost top-up reply is reconciled automatically without a browser resume flow',async({page})=>{
 let pending:any=null;const requests:any[]=[];
 await page.route('http://127.0.0.1:18768/bridge/top-up',route=>{const r=route.request().postDataJSON();requests.push(r);expect(r.pin).toBeUndefined();if(r.mode==='SUBMIT'){pending={id:r.requestId,type:'top-ups',amount:r.amount,terminalId:'TEST-QUAY',writeStarted:true};return route.fulfill({status:503,json:{message:'Mất phản hồi'}});}expect(r.requestId).toBe(requests[0].requestId);pending=null;return route.fulfill({json:{id:r.requestId,status:'SUCCESS',amount:r.amount,balanceAfter:100000,counter:1,message:'Đã nạp tiền'}});});
 await open(page);await page.route('**/api/v1/card-attempts/**',route=>{const path=new URL(route.request().url()).pathname;return path.endsWith('/discard')?route.fulfill({status:409,json:{code:'WRITE_OUTCOME_PENDING'}}):route.fulfill({json:pending?[pending]:[]});});
 await approveTopUp(page);await expect(page.getByRole('status')).toContainText('Đã nạp tiền');expect(requests).toHaveLength(2);expect(requests[1].mode).toBe('RECOVER');await expect(page.getByLabel('Số tiền nạp',{exact:true})).toBeEnabled();await expect(page.getByRole('button',{name:'Kiểm tra kết quả',exact:true})).toHaveCount(0);expect(await page.evaluate(()=>Object.keys(sessionStorage).filter(k=>k.startsWith('transport-topup:')))).toEqual([]);
});
test('USER shares card details without ADMIN bridge controls',async({page})=>{await open(page,'USER');await expect(page).toHaveURL(new RegExp('/cards/'+id));await expect(page.getByRole('button',{name:'Nạp tiền',exact:true})).toBeVisible();await expect(page.locator('app-web-top-up')).toHaveCount(0);await expect(page.getByRole('button',{name:'Reset PIN thẻ',exact:true})).toHaveCount(0);});
test('a completed server transaction with a lost browser reply is shown as success without a second credit',async({page})=>{
 await open(page);const requests:any[]=[];let completed=false;await page.route('**/api/v1/card-attempts/**',route=>{const path=new URL(route.request().url()).pathname;return route.fulfill({json:path.endsWith('/discard')?{id:requests[0].requestId,status:'SUCCESS'}:[]});});
 await page.route('http://127.0.0.1:18768/bridge/top-up',route=>{const r=route.request().postDataJSON();requests.push(r);if(r.mode==='SUBMIT'){expect(completed).toBe(false);completed=true;return route.abort();}expect(completed).toBe(true);expect(r.requestId).toBe(requests[0].requestId);return route.fulfill({json:{id:r.requestId,status:'SUCCESS',amount:r.amount,balanceAfter:100000,counter:1,message:'Đã nạp tiền'}});});
 await approveTopUp(page);await expect(page.getByRole('status')).toContainText('Đã nạp tiền');await expect(page.getByRole('alert')).toHaveCount(0);expect(requests.map(r=>r.mode)).toEqual(['SUBMIT','RECOVER']);await expect(page.getByLabel('Số tiền nạp',{exact:true})).toBeEnabled();
});
test('prewrite refusal is discarded and a changed amount uses a fresh UUID',async({page})=>{
 let requestId='',calls=0;await page.route('http://127.0.0.1:18768/bridge/top-up',route=>{const r=route.request().postDataJSON();calls++;if(calls===1){requestId=r.requestId;return route.fulfill({status:409,json:{message:'Quầy chưa sẵn sàng; chưa ghi',safeToSubmit:true}});}expect(r.requestId).not.toBe(requestId);expect(r.mode).toBe('SUBMIT');return route.fulfill({json:{id:r.requestId,status:'REJECTED',amount:r.amount,balanceAfter:10000000,counter:1,message:'Vượt trần ví; không cộng tiền.'}});});
 await open(page);await approveTopUp(page);await expect(page.getByRole('alert')).toContainText('Quầy chưa sẵn sàng');await expect(page.getByRole('button',{name:'Tiếp tục yêu cầu chưa gửi',exact:true})).toHaveCount(0);await expect(page.getByText(requestId,{exact:true})).toHaveCount(0);
 await page.getByLabel('Số tiền nạp',{exact:true}).fill('200000');await approveTopUp(page);await expect(page.getByRole('status').filter({hasText:'Vượt trần ví; không cộng tiền.'})).toBeVisible();await expect(page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true})).toBeEnabled();
});
test('stored bridge receipt is reconciled automatically even without readers',async({page})=>{
 await open(page);let pending=true;const saved='11111111-1111-4111-8111-111111111111';await page.route('**/api/v1/card-attempts/by-card/*',route=>route.fulfill({json:pending?[{id:saved,type:'top-ups',amount:100000,terminalId:'TEST-QUAY',writeStarted:true}]:[]}));
 await page.route('http://127.0.0.1:18768/bridge/status',route=>route.fulfill({json:{terminalId:'TEST-QUAY',busy:false,readers:[]}}));
 await page.route('http://127.0.0.1:18768/bridge/top-up',route=>{const r=route.request().postDataJSON();expect(r.reader).toBe('');expect(r.mode).toBe('RECOVER');expect(r.requestId).toBe(saved);pending=false;return route.fulfill({json:{id:saved,status:'SUCCESS',amount:100000,balanceAfter:100000,counter:1,message:'Đã gửi kết quả'}});});
 await page.reload();await expect.poll(()=>pending).toBe(false);await expect(page.getByRole('button',{name:'Kiểm tra kết quả',exact:true})).toHaveCount(0);
});
test('grant failure discards the attempt and the next confirmation uses a fresh UUID',async({page})=>{
 await open(page);let failedId='';await page.route('**/api/v1/bridge/top-up-grants',route=>{failedId=route.request().postDataJSON().requestId;return route.fulfill({status:503,json:{message:'Máy chủ tạm ngưng'}});});
 await approveTopUp(page);await expect(page.getByRole('alert')).toContainText('Chưa kết nối được máy chủ');
 await page.unroute('**/api/v1/bridge/top-up-grants');await page.route('http://127.0.0.1:18768/bridge/top-up',route=>{const r=route.request().postDataJSON();expect(r.requestId).not.toBe(failedId);expect(r.mode).toBe('SUBMIT');return route.fulfill({json:{id:r.requestId,status:'SUCCESS',amount:r.amount,balanceAfter:100000,counter:1,message:'Đã nạp'}});});
 await approveTopUp(page);await expect(page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true})).toBeEnabled();
});
test('missing bridge reports JavaFX connection without pretending a write happened',async({page})=>{await open(page);await page.route('http://127.0.0.1:18768/bridge/status',r=>r.abort());await page.getByText('Đầu đọc',{exact:true}).click();await page.getByRole('button',{name:'Tìm lại đầu đọc',exact:true}).click();await expect(page.getByRole('alert').filter({hasText:'Mở DesktopLauncher'})).toBeVisible();await expect(page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true})).toBeDisabled();});
