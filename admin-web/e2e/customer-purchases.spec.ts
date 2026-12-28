import {test,expect,Page} from '@playwright/test';
const handle='a'.repeat(32),cardCode='TC2026000042',at='2026-12-24T07:00:00Z';
interface Period {scope:number;start:string;end:string;}
async function setup(page:Page,balance=500000,passes:Period[]=[]){
 const requests:{path:string;body:any;csrf?:string}[]=[];let items:any[]=[];
 await page.route('**/api/v1/**',async route=>{
  const r=route.request(),path=new URL(r.url()).pathname,body=r.postData()?r.postDataJSON():null;
  if(body)requests.push({path,body,csrf:r.headers()['x-csrf-token']});
  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'customer-csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/me'))return route.fulfill({json:{id:42,username:'0912345678',displayName:'Nguyễn An',roles:['USER'],enabled:true}});
  const view=path.replace('/api/v1/customer/workspace/','/api/v1/');
  if(view==='/api/v1/cards/own-card')return route.fulfill({json:{id:'own-card',cardHandle:handle,cardCode,status:'CONFIRMED',fullName:'Nguyễn An',birthDate:'2000-01-01',priorityCode:0,createdAt:at,confirmedAt:at}});
  if(view.endsWith('/photo'))return route.fulfill({status:204});
  if(view.endsWith('/management'))return route.fulfill({json:{status:'ACTIVE',version:0}});
  if(view.endsWith('/maintenance'))return route.fulfill({json:{snapshot:{fullName:'Nguyễn An',birthDate:'2000-01-01',priorityCode:0}}});
  if(view.endsWith('/wallet'))return route.fulfill({json:{snapshot:{balance,counter:items.length,observedAt:at},transactions:items.filter(t=>t.kind==='TOP_UP')}});
  if(view.endsWith('/travel'))return route.fulfill({json:{snapshot:{passes:[]},transactions:items.filter(t=>t.kind!=='TOP_UP')}});
  if(path.endsWith('/customer/card'))return route.fulfill({json:{card:{id:'own-card',cardHandle:handle,cardCode,status:'CONFIRMED',managementStatus:'ACTIVE',fullName:'Nguyễn An'},wallet:{balance,counter:2,observedAt:at},travel:{passes:[]}}});
  if(path.endsWith('/customer/shop'))return route.fulfill({json:{previewId:'10000000-0000-4000-8000-000000000001',cardCode,balance,bookingDate:'2026-12-24',passes,products:[{scope:1,name:'Xe buýt',fee:200000,basePrice:200000,start:'2026-12-24',end:'2027-01-22'}]}});
  if(path.endsWith('/customer/top-ups')||path.endsWith('/customer/pass-purchases')){
   const topUp=path.endsWith('/top-ups');balance+=topUp?body.amount:-body.expectedFee;
   const transaction={id:body.id,kind:topUp?'TOP_UP':'RENEW',status:'SUCCESS',amount:topUp?body.amount:body.expectedFee,balanceBefore:balance-(topUp?body.amount:-body.expectedFee),balanceAfter:balance,createdAt:at,confirmedAt:at,paymentMethod:topUp?'SIMULATED':'WALLET'};items.unshift(transaction);
   return route.fulfill({json:{id:body.id,status:'SUCCESS',message:topUp?'Đã nạp tiền mô phỏng vào thẻ.':'Đã mua vé và trừ tiền trong ví.'}});
  }
  if(path.endsWith('/transactions'))return route.fulfill({json:{items,total:items.length,page:0,size:10}});
  if(path.includes('/transactions/'))return route.fulfill({json:items[0]});
  return route.fulfill({json:{}});
 });
 return {requests,setPasses:(value:Period[])=>{passes=value;}};
}
test('USER confirms simulated top-up, sees immediate balance and own transaction detail',async({page})=>{
 const f=await setup(page);await page.goto('/cards/own-card');await page.getByRole('button',{name:'Nạp tiền',exact:true}).click();await page.getByLabel('Số tiền nạp',{exact:true}).fill('100000');
 await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();const dialog=page.getByRole('dialog',{name:'Xác nhận nạp tiền',exact:true});await expect(dialog).toContainText('mô phỏng');
 await dialog.getByRole('button',{name:'Hủy',exact:true}).click();expect(f.requests).toHaveLength(0);
 await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await dialog.getByRole('button',{name:'Xác nhận giao dịch',exact:true}).click();await expect(page.getByRole('status')).toContainText('Đã nạp tiền');
 const sent=f.requests.find(r=>r.path.endsWith('/top-ups'))!;expect(sent.csrf).toBe('customer-csrf');expect(Object.keys(sent.body).sort()).toEqual(['amount','id']);
 await page.getByRole('button',{name:'Đóng thao tác thẻ',exact:true}).click();await expect(page.getByText('600.000 ₫',{exact:true})).toBeVisible();
 await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).click();await page.getByText('Xem thêm',{exact:true}).click();await expect(page.getByText(sent.body.id,{exact:true})).toBeVisible();await expect(page.getByRole('cell',{name:'600.000 ₫',exact:true})).toBeVisible();
});
test('USER buys only through wallet with the displayed fee scope and automatic start',async({page})=>{
 const f=await setup(page);await page.goto('/cards/own-card');await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();await expect(page.getByText('Tiền mặt',{exact:false})).toHaveCount(0);
 await page.getByRole('button',{name:'Đăng ký',exact:true}).click();const dialog=page.getByRole('dialog');await expect(dialog).toContainText('Thanh toán bằng số dư ví');await dialog.getByRole('button',{name:'Xác nhận thanh toán',exact:true}).click();await expect(page.getByRole('status').filter({hasText:'Đã mua vé'})).toBeVisible();
 const request=f.requests.find(r=>r.path.endsWith('/pass-purchases'))!;expect(request.body).toMatchObject({scope:1,start:'2026-12-24',expectedFee:200000});for(const field of ['feeConfirmed','allowWallet','cardHandle','terminalId','pin','grant'])expect(request.body[field]).toBeUndefined();
});
test('insufficient balance offers top-up and keeps purchase disabled on narrow screens',async({page})=>{
 const f=await setup(page,50000);await page.setViewportSize({width:390,height:844});await page.goto('/cards/own-card');await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();await expect(page.getByRole('button',{name:'Đăng ký',exact:true})).toBeDisabled();await expect(page.getByText('Số dư không đủ.',{exact:true})).toBeVisible();
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);await page.screenshot({path:'test-results/customer-wallet-purchase-mobile.png',fullPage:true});
 await page.getByRole('button',{name:'Nạp tiền',exact:true}).last().click();await expect(page.getByLabel('Số tiền nạp',{exact:true})).toBeVisible();expect(f.requests).toHaveLength(0);
});
test('lost response survives reload and retries the same payload without a new purchase',async({page})=>{
 await setup(page);let first=true;const bodies:any[]=[];
 await page.route('**/api/v1/customer/top-ups',async route=>{bodies.push(route.request().postDataJSON());if(first){first=false;return route.abort('failed');}return route.fallback();});
 await page.goto('/cards/own-card');await page.getByRole('button',{name:'Nạp tiền',exact:true}).click();await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await page.getByRole('dialog').getByRole('button',{name:'Xác nhận giao dịch',exact:true}).click();await expect(page.getByRole('alert')).toBeVisible();
 await page.reload();await page.getByRole('button',{name:'Thử lại giao dịch',exact:true}).click();await expect(page.getByRole('status')).toContainText('Đã nạp tiền');expect(bodies).toHaveLength(2);expect(bodies[1]).toEqual(bodies[0]);
});

test('USER renews an existing scope and registers the next period when scopes overlap',async({page})=>{
 const f=await setup(page,1000000,[{scope:1,start:'2026-12-01',end:'2026-12-30'}]);
 await page.route('**/api/v1/customer/shop',r=>r.fulfill({json:{previewId:'10000000-0000-4000-8000-000000000001',cardCode,balance:1000000,bookingDate:'2026-12-24',passes:[{scope:1,start:'2026-12-01',end:'2026-12-30'}],products:[
  {scope:1,name:'Xe buýt',fee:200000,basePrice:200000,start:'2026-12-31',end:'2027-01-29'},
  {scope:2,name:'Tàu điện',fee:300000,basePrice:300000,start:'2026-12-24',end:'2027-01-22'},
  {scope:3,name:'Liên tuyến',fee:450000,basePrice:450000,start:'2026-12-31',end:'2027-01-29'}
 ]}}));
 await page.goto('/cards');await expect(page).toHaveURL('/cards/own-card');await page.getByRole('button',{name:'Đăng ký vé tháng',exact:true}).click();
 await expect(page.getByRole('button',{name:'Gia hạn',exact:true})).toBeVisible();await expect(page.getByTestId('pass-period')).toContainText('31/12/2026');
 await page.getByRole('button',{name:'Tàu điện · MET30',exact:true}).click();await expect(page.getByRole('button',{name:'Đăng ký',exact:true})).toBeVisible();
 await page.getByRole('button',{name:'Liên tuyến · ALL30',exact:true}).click();await expect(page.getByRole('button',{name:'Đăng ký kỳ tiếp theo',exact:true})).toBeVisible();
 await page.getByRole('button',{name:'Đăng ký kỳ tiếp theo',exact:true}).click();const dialog=page.getByRole('dialog');await expect(dialog).toContainText('31/12/2026');await expect(dialog).toContainText('450.000');
 await dialog.getByRole('button',{name:'Xác nhận thanh toán',exact:true}).click();await expect(page.getByRole('status').filter({hasText:'Đã mua vé'})).toBeVisible();
 expect(f.requests.find(r=>r.path.endsWith('/pass-purchases'))?.body).toMatchObject({scope:3,start:'2026-12-31',expectedFee:450000});
});

for(const scenario of [
 {name:'a pass ending on the booking day',passes:[{scope:1,start:'2026-11-25',end:'2026-12-24'}],label:'Gia hạn'},
 {name:'an upcoming pass of the same scope',passes:[{scope:1,start:'2027-01-01',end:'2027-01-30'}],label:'Gia hạn'},
 {name:'an expired pass',passes:[{scope:1,start:'2026-11-24',end:'2026-12-23'}],label:'Đăng ký'}
])test('USER action label handles '+scenario.name,async({page})=>{
 await setup(page,500000,scenario.passes);await page.goto('/cards/own-card?action=pass');await expect(page.getByRole('button',{name:scenario.label,exact:true})).toBeVisible();
});

test('USER refreshes the action label from the new live pass preview',async({page})=>{
 const f=await setup(page);await page.goto('/cards/own-card?action=pass');await expect(page.getByRole('button',{name:'Đăng ký',exact:true})).toBeVisible();
 f.setPasses([{scope:1,start:'2026-12-24',end:'2027-01-22'}]);await page.getByRole('button',{name:'Đọc lại thẻ',exact:true}).click();await expect(page.getByRole('button',{name:'Gia hạn',exact:true})).toBeVisible();
});
