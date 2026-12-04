import {test,expect,Page} from '@playwright/test';
const id='00000000-0000-0000-0000-000000000001',handle='a'.repeat(32);
async function open(page:Page,role='ADMIN'){
 await page.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname;
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:'admin',displayName:'Admin',enabled:true,roles:[role]}});
  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/top-up-grants')){expect(route.request().postDataJSON().pin).toBeUndefined();return route.fulfill({json:{token:'f'.repeat(64)}});}
  if(path.endsWith('/wallet'))return route.fulfill({json:{snapshot:{balance:0,counter:0,observedAt:'2026-12-04T00:00:00Z'},transactions:[]}});
  if(path==='/api/v1/cards/'+id)return route.fulfill({json:{id,cardCode:'TEST-001',cardHandle:handle,createdBy:'admin',status:'CONFIRMED',fullName:'Demo',birthDate:'2000-01-01',priorityCode:0}});
  if(path.endsWith('/photo'))return route.fulfill({status:204});
  return route.fulfill({json:{snapshot:null,operations:[]}});
 });
 await page.route('http://127.0.0.1:8765/bridge/status',route=>{expect(route.request().headers()['authorization']).toBeUndefined();return route.fulfill({json:{terminalId:'TEST-QUAY',backend:'http://127.0.0.1:8081',busy:false,readers:['Demo reader']}});});
 await page.goto('/cards/'+id);
}
test('web topup keeps request ID after lost response and reload, PIN stays on loopback',async({page})=>{
 const requests:any[]=[];await page.route('http://127.0.0.1:8765/bridge/top-up',async route=>{const r=route.request().postDataJSON();requests.push(r);if(requests.length===1)return route.fulfill({status:503,json:{message:'Mất phản hồi thử nghiệm'}});return route.fulfill({json:{id:r.requestId,status:'SUCCESS',amount:r.amount,balanceAfter:100000,counter:1,message:'Đã nạp tiền'}});});
 await open(page);await expect(page.getByText('Đã kết nối quầy TEST-QUAY')).toBeVisible();await expect(page.getByLabel('Mã kết nối dịch vụ cục bộ',{exact:true})).toHaveCount(0);
 await page.getByLabel('PIN nạp tiền',{exact:true}).fill('123456');await page.getByRole('button',{name:'Nạp tiền từ web',exact:true}).click();
 await expect(page.getByRole('alert').filter({hasText:'Mất phản hồi thử nghiệm'})).toBeVisible();await expect(page.getByLabel('PIN nạp tiền',{exact:true})).toHaveValue('');await expect(page.getByRole('button',{name:'Nạp tiền từ web',exact:true})).toBeDisabled();
 expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toContain('123456');expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toContain('f'.repeat(64));
 await page.reload();await expect(page.getByRole('button',{name:'Đối chiếu nạp tiền web',exact:true})).toBeEnabled();await page.getByRole('button',{name:'Đối chiếu nạp tiền web',exact:true}).click();
 await expect(page.getByRole('button',{name:'Nạp tiền từ web',exact:true})).toBeEnabled();expect(requests).toHaveLength(2);expect(requests[1].requestId).toBe(requests[0].requestId);expect(requests[1].pin).toBe('');expect(requests[0].pin).toBe('123456');
 expect(await page.evaluate(()=>Object.keys(sessionStorage).filter(k=>k.startsWith('transport-topup:')))).toEqual([]);
});
test('auditor has no web write controls',async({page})=>{await open(page,'AUDITOR');await expect(page.getByRole('button',{name:'Nạp tiền từ web',exact:true})).toHaveCount(0);});
test('definite prewrite refusal retries same UUID and final rejection remains visible after snapshot reload',async({page})=>{
 let requestId='',calls=0;await page.route('http://127.0.0.1:8765/bridge/top-up',route=>{const r=route.request().postDataJSON();calls++;if(calls===1){requestId=r.requestId;return route.fulfill({status:409,json:{message:'PIN sai; chưa ghi',safeToSubmit:true}});}expect(r.requestId).toBe(requestId);expect(r.mode).toBe('SUBMIT');return route.fulfill({json:{id:r.requestId,status:'REJECTED',amount:r.amount,balanceAfter:10000000,counter:1,message:'Vượt trần ví; không cộng tiền.'}});});
 await open(page);await page.getByLabel('PIN nạp tiền',{exact:true}).fill('000000');await page.getByRole('button',{name:'Nạp tiền từ web',exact:true}).click();await expect(page.getByRole('button',{name:'Tiếp tục yêu cầu chưa gửi',exact:true})).toBeVisible();
 await page.getByLabel('PIN nạp tiền',{exact:true}).fill('123456');await page.getByRole('button',{name:'Tiếp tục yêu cầu chưa gửi',exact:true}).click();await expect(page.getByRole('status').filter({hasText:'Vượt trần ví; không cộng tiền.'})).toBeVisible();await expect(page.getByRole('button',{name:'Nạp tiền từ web',exact:true})).toBeEnabled();
});
test('stored receipt recovery remains enabled when PCSC has no readers',async({page})=>{
 await open(page);const pending={requestId:'11111111-1111-4111-8111-111111111111',cardHandle:handle,amount:100000,terminalId:'TEST-QUAY',dispatched:true};
 await page.evaluate(({pending,handle})=>sessionStorage.setItem('transport-topup:admin:'+handle,JSON.stringify(pending)),{pending,handle});
 await page.route('http://127.0.0.1:8765/bridge/status',r=>r.fulfill({json:{terminalId:'TEST-QUAY',backend:'http://127.0.0.1:8081',busy:false,readers:[],readerError:'PC/SC chưa sẵn sàng'}}));
 await page.route('http://127.0.0.1:8765/bridge/top-up',route=>{const r=route.request().postDataJSON();expect(r.pin).toBe('');expect(r.reader).toBe('');expect(r.mode).toBe('RECOVER');return route.fulfill({json:{id:r.requestId,status:'SUCCESS',amount:r.amount,balanceAfter:100000,counter:1,message:'Đã gửi kết quả'}});});
 await page.reload();await expect(page.getByRole('button',{name:'Đối chiếu nạp tiền web',exact:true})).toBeEnabled();await page.getByRole('button',{name:'Đối chiếu nạp tiền web',exact:true}).click();await expect(page.getByRole('status').filter({hasText:'Đã gửi kết quả'})).toBeVisible();
});
test('grant failure before dispatch permits continuing the same unsent request',async({page})=>{
 await open(page);let failedId='';await page.route('**/api/v1/bridge/top-up-grants',route=>{failedId=route.request().postDataJSON().requestId;return route.fulfill({status:503,json:{message:'Máy chủ tạm ngưng'}});});
 await page.getByLabel('PIN nạp tiền',{exact:true}).fill('123456');await page.getByRole('button',{name:'Nạp tiền từ web',exact:true}).click();await expect(page.getByRole('button',{name:'Tiếp tục yêu cầu chưa gửi',exact:true})).toBeVisible();
 await page.unroute('**/api/v1/bridge/top-up-grants');await page.route('http://127.0.0.1:8765/bridge/top-up',route=>{const r=route.request().postDataJSON();expect(r.requestId).toBe(failedId);expect(r.mode).toBe('SUBMIT');return route.fulfill({json:{id:r.requestId,status:'SUCCESS',amount:r.amount,balanceAfter:100000,counter:1,message:'Đã nạp'}});});
 await page.getByLabel('PIN nạp tiền',{exact:true}).fill('123456');await page.getByRole('button',{name:'Tiếp tục yêu cầu chưa gửi',exact:true}).click();await expect(page.getByRole('button',{name:'Nạp tiền từ web',exact:true})).toBeEnabled();
});
test('missing bridge reports JavaFX connection without pretending a write happened',async({page})=>{await open(page);await page.route('http://127.0.0.1:8765/bridge/status',r=>r.abort());await page.getByRole('button',{name:'Tìm đầu đọc cục bộ',exact:true}).click();await expect(page.getByRole('alert').filter({hasText:'Mở DesktopLauncher'})).toBeVisible();await expect(page.getByRole('button',{name:'Nạp tiền từ web',exact:true})).toBeDisabled();});
