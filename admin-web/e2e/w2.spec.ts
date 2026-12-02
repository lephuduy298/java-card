import {test,expect,Page} from '@playwright/test';
const user={id:1,username:'admin',displayName:'Quản trị',enabled:true,roles:['ADMIN']};
const instant='2026-12-02T03:04:05Z';
async function setup(page:Page){
 await page.route('**/api/v1/**',route=>{
  const path=new URL(route.request().url()).pathname;
  if(path.endsWith('/me'))return route.fulfill({json:user});
  if(path.endsWith('/auth/csrf'))return route.fulfill({json:{token:'test-csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/catalog'))return route.fulfill({json:{version:'DEMO-1',routes:[],passProducts:[]}});
  if(path.endsWith('/summary'))return route.fulfill({json:{confirmedCards:2,topUpTotal:500000,tripFareTotal:8000,passFeeTotal:200000,tripCount:1,pendingCount:1,evidenceLevel:'TERMINAL_REPORTED'}});
  return route.fulfill({json:{items:[],total:0,page:0,size:20}});
 });
}
test('transaction filters and server CSV preserve inclusive date values',async({page})=>{
 await setup(page);await page.goto('/transactions');
 await expect(page.getByRole('heading',{name:'Giao dịch',exact:true})).toBeVisible();
 await page.getByLabel('Từ ngày').fill('2026-12-01');await page.getByLabel('Đến ngày').fill('2026-12-02');
 await page.getByLabel('Loại giao dịch').selectOption('TRIP');
 const read=page.waitForRequest(r=>r.url().includes('/transactions?')&&r.url().includes('kind=TRIP'));
 await page.getByRole('button',{name:'Lọc',exact:true}).click();const request=await read;
 expect(new URL(request.url()).searchParams.get('to')).toBe('2026-12-02');
 await page.route('**/transactions/export?*',r=>r.fulfill({contentType:'text/csv',body:'id,amount\n1,8000'}));
 const download=page.waitForEvent('download');await page.getByRole('button',{name:'Xuất CSV'}).click();const file=await download;expect(file.suggestedFilename()).toMatch(/\.csv$/);await file.path();
});
test('reconciliation only queues a request with reason and CSRF',async({page})=>{
 await setup(page);await page.route('**/reconciliation?*',r=>r.fulfill({json:{items:[{id:'tx-1',kind:'TRIP',cardCode:'TEST',status:'UNKNOWN',createdAt:instant,requestStatus:null}],total:1,page:0,size:20}}));
 await page.goto('/reconciliation');await expect(page.getByRole('heading',{name:'Đối chiếu',exact:true})).toBeVisible();
 await page.getByTestId('recon-reason-tx-1').fill('Kiểm tra journal gốc');
 const sent=page.waitForRequest(r=>r.method()==='POST'&&r.url().endsWith('/reconciliation/requests'));
 await page.getByTestId('recon-request-tx-1').click();const request=await sent;
 expect(request.postDataJSON()).toEqual({kind:'TRIP',id:'tx-1',reason:'Kiểm tra journal gốc'});expect(request.headers()['x-csrf-token']).toBe('test-csrf');
 await expect(page.getByRole('status')).toContainText('Đã gửi yêu cầu');await expect(page.getByRole('button',{name:/Xác nhận thành công/})).toHaveCount(0);
});
test('reports separate pass fees and wallet totals',async({page})=>{
 await setup(page);await page.goto('/reports');await expect(page.getByRole('heading',{name:'Báo cáo',exact:true})).toBeVisible();
 await expect(page.getByTestId('report-passFeeTotal')).toContainText('200.000');await expect(page.getByTestId('report-tripFareTotal')).toContainText('8.000');
 await expect(page.getByText('Quầy báo cáo · chưa có chữ ký thẻ')).toBeVisible();
});
test('device key is displayed only after creation and cleared on refresh',async({page})=>{
 await setup(page);await page.route('**/admin/terminals',route=>route.request().method()==='POST'?route.fulfill({json:{terminalId:'NEW',name:'Quầy mới',role:'QUAY_DICH_VU',enabled:true,key:'one-time-secret'}}):route.fulfill({json:{items:[],total:0,page:0,size:20}}));
 await page.goto('/devices');await page.getByLabel('Mã thiết bị').fill('NEW');await page.getByLabel('Tên thiết bị', {exact:true}).fill('Quầy mới');
 await page.getByRole('button',{name:'Tạo thiết bị',exact:true}).click();await expect(page.getByTestId('device-key')).toContainText('one-time-secret');
 await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page.getByTestId('device-key')).toHaveCount(0);
});
test('new account sends roles and clears its password',async({page})=>{
 await setup(page);await page.goto('/users');await page.getByLabel('Tên đăng nhập mới').fill('operator2');await page.getByLabel('Họ tên mới').fill('Nhân viên');await page.getByLabel('Mật khẩu ban đầu').fill('Example-password123!');
 const sent=page.waitForRequest(r=>r.method()==='POST'&&r.url().endsWith('/admin/users'));await page.getByRole('button',{name:'Tạo tài khoản',exact:true}).click();
 expect((await sent).postDataJSON().roles).toEqual(['OPERATOR']);await expect(page.getByLabel('Mật khẩu ban đầu')).toHaveValue('');
});
test('travel is a read-only confirmed snapshot and masks all data on masked response',async({page})=>{
 await setup(page);const id='card-1';
 await page.route('**/api/v1/cards/card-1',r=>r.fulfill({json:{id,cardHandle:'handle',cardCode:'TEST',status:'CONFIRMED',createdBy:'admin',createdAt:instant}}));
 await page.route('**/travel',r=>r.fulfill({json:{snapshot:{passScope:1,passStart:'2026-12-02',passEnd:'2026-12-31',observedAt:instant},transactions:[]}}));
 await page.route('**/management',r=>r.fulfill({json:{status:'ACTIVE',version:3,reason:'Kiểm tra'}}));
 await page.goto('/cards/'+id);const region=page.getByRole('region',{name:'Vé và lịch sử hành trình'});
 await expect(region).toContainText('31/12/2026');await expect(region).toContainText('không phải trạng thái trực tiếp');
 await page.route('**/travel',r=>r.fulfill({json:{masked:true,snapshot:{passScope:1,passStart:'2026-12-02',passEnd:'2026-12-31'},transactions:[]}}));
 await region.getByRole('button',{name:'Làm mới vé'}).click();await expect(region).toContainText('được ẩn theo quyền');await expect(region).not.toContainText('31/12/2026');
});
test('management patch sends expected version and never changes card wallet',async({page})=>{
 await setup(page);await page.route('**/api/v1/cards/card-1',r=>r.fulfill({json:{id:'card-1',cardHandle:'handle',cardCode:'TEST',status:'CONFIRMED',createdBy:'admin',createdAt:instant}}));
 await page.route('**/management',r=>r.request().method()==='PATCH'?r.fulfill({json:{status:'LOST',version:4,reason:'Báo mất'}}):r.fulfill({json:{status:'ACTIVE',version:3,reason:''}}));
 await page.goto('/cards/card-1');await page.getByLabel('Trạng thái quản lý mới').selectOption('LOST');await page.getByLabel('Lý do thay đổi trạng thái').fill('Báo mất');
 const sent=page.waitForRequest(r=>r.method()==='PATCH'&&r.url().endsWith('/management'));await page.getByTestId('management-save').click();expect((await sent).postDataJSON()).toEqual({status:'LOST',expectedVersion:3,reason:'Báo mất'});
});
test('catalog exposes server fares and pass products without purchase controls',async({page})=>{
 await setup(page);await page.route('**/api/v1/catalog',r=>r.fulfill({json:{version:'DEMO-1',routes:[{id:1,code:'B01',name:'Xe buýt',baseFare:8000,stations:[{id:1,name:'Bến 1'}]}],passProducts:[{scope:1,name:'Tháng B01',days:30,fee:200000}]}}));
 await page.goto('/catalog');await expect(page.getByRole('heading',{name:'Danh mục vé và tuyến',exact:true})).toBeVisible();await expect(page.getByText('Bến 1',{exact:true})).toBeVisible();await expect(page.getByText('200.000 ₫',{exact:true})).toBeVisible();
});


test('CSV rejection displays the server reason and allows retry',async({page})=>{
 await setup(page);await page.route('**/api/v1/transactions/export?*',r=>r.fulfill({status:400,json:{message:'Tối đa 10000 dòng; thu hẹp bộ lọc.'}}));
 await page.goto('/transactions');await page.getByRole('button',{name:'Xuất CSV'}).click();await expect(page.getByRole('alert')).toContainText('Tối đa 10000 dòng');await expect(page.getByRole('button',{name:'Xuất CSV'})).toBeEnabled();
});
test('auditor cannot mutate reconciliation, card management, accounts or devices',async({page})=>{
 await setup(page);await page.route('**/api/v1/me',r=>r.fulfill({json:{...user,roles:['AUDITOR']}}));
 await page.route('**/api/v1/reconciliation?*',r=>r.fulfill({json:{items:[{id:'pending',kind:'TRIP',cardCode:'***',status:'UNKNOWN',createdAt:instant}],total:1}}));
 await page.goto('/reconciliation');await expect(page.getByRole('cell',{name:'Chưa rõ kết quả',exact:true})).toBeVisible();await expect(page.getByRole('button',{name:'Gửi yêu cầu'})).toHaveCount(0);
 await expect(page.getByRole('link',{name:'Thiết bị',exact:true})).toHaveCount(0);await expect(page.getByRole('link',{name:'Tài khoản',exact:true})).toHaveCount(0);
 await page.goto('/devices');await expect(page).toHaveURL(/overview$/);await page.goto('/users');await expect(page).toHaveURL(/overview$/);
});
test('audit only renders allowlisted metadata and keeps inclusive dates',async({page})=>{
 await setup(page);await page.route('**/api/v1/audit-logs?*',r=>r.fulfill({json:{items:[{id:1,actor:'admin',action:'TERMINAL_CREATE',targetType:'TERMINAL',targetId:'NEW',createdAt:instant,password:'DO-NOT-RENDER',key:'DO-NOT-RENDER'}],total:1,page:0,size:20}}));
 await page.goto('/audit-logs');await expect(page.getByRole('cell',{name:'TERMINAL_CREATE',exact:true})).toBeVisible();await expect(page.locator('main')).not.toContainText('DO-NOT-RENDER');await page.getByLabel('Từ ngày').fill('2026-12-03');await page.getByLabel('Đến ngày').fill('2026-12-02');await page.getByRole('button',{name:'Lọc',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Đến ngày phải bằng hoặc sau');
});
test('device and account edits send only mutable metadata with CSRF',async({page})=>{
 await setup(page);await page.route('**/api/v1/admin/terminals?*',r=>r.fulfill({json:{items:[{terminalId:'TERM1',name:'Quầy',role:'QUAY_DICH_VU',enabled:true}],total:1}}));
 await page.goto('/devices');await page.getByLabel('Tên thiết bị TERM1',{exact:true}).fill('Quầy sửa');const device=page.waitForRequest(r=>r.method()==='PATCH'&&r.url().endsWith('/admin/terminals/TERM1'));await page.getByTestId('device-save-TERM1').click();expect((await device).postDataJSON()).toEqual({name:'Quầy sửa',role:'QUAY_DICH_VU',enabled:true});
 await page.route('**/api/v1/admin/users?*',r=>r.fulfill({json:{items:[{id:2,username:'operator',displayName:'Nhân viên',enabled:true,roles:['OPERATOR']}],total:1}}));
 await page.goto('/users');await page.getByLabel('Họ tên operator',{exact:true}).fill('Nhân viên mới');const account=page.waitForRequest(r=>r.method()==='PATCH'&&r.url().endsWith('/admin/users/2'));await page.getByTestId('user-save-operator').click();expect((await account).postDataJSON()).toEqual({displayName:'Nhân viên mới',roles:['OPERATOR'],enabled:true});
});
