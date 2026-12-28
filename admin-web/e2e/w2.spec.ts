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
test('retired administration pages return to the product overview',async({page})=>{
 await setup(page);
 const retiredRequests:string[]=[];
 page.on('request',request=>{if(/\/api\/v1\/(reconciliation|audit-logs|admin\/terminals|system\/status)/.test(request.url()))retiredRequests.push(request.url());});
 for(const path of ['/reconciliation','/audit-logs','/roadmap','/devices']){
  await page.goto(path);await expect(page).toHaveURL(/\/overview$/);
  await expect(page.getByRole('heading',{name:'Thẻ giao thông thông minh',exact:true})).toBeVisible();
 }
 await expect(page.getByRole('navigation').getByRole('link',{name:/Đối chiếu|Nhật ký kiểm toán|Lộ trình triển khai|Thiết bị/})).toHaveCount(0);
 await expect(page.locator('aside')).not.toContainText('Môi trường cục bộ');
 await expect(page.locator('aside')).not.toContainText('Thẻ quyết định số dư và vé.');
 await expect(page.locator('footer')).not.toContainText('W2');
 expect(retiredRequests).toEqual([]);
});
test('reports separate pass fees and wallet totals',async({page})=>{
 await setup(page);await page.goto('/reports');await expect(page.getByRole('heading',{name:'Báo cáo',exact:true})).toBeVisible();
 await expect(page.getByTestId('report-passFeeTotal')).toContainText('200.000');await expect(page.getByTestId('report-tripFareTotal')).toContainText('8.000');
 await expect(page.getByText('Quầy báo cáo · chưa có chữ ký thẻ')).toBeVisible();
});
test('new account sends roles and clears its password',async({page})=>{
 await setup(page);await page.goto('/users');await page.getByLabel('Tên đăng nhập mới').fill('operator2');await page.getByLabel('Họ tên mới').fill('Nhân viên');await page.getByLabel('Mật khẩu ban đầu').fill('Example-password123!');
 const sent=page.waitForRequest(r=>r.method()==='POST'&&r.url().endsWith('/admin/users'));await page.getByRole('button',{name:'Tạo tài khoản',exact:true}).click();
 expect((await sent).postDataJSON().roles).toEqual(['USER']);await expect(page.getByLabel('Mật khẩu ban đầu')).toHaveValue('');
});
test('travel is a read-only confirmed snapshot and masks all data on masked response',async({page})=>{
 await setup(page);const id='card-1';
 await page.route('**/api/v1/cards/card-1',r=>r.fulfill({json:{id,cardHandle:'handle',cardCode:'TEST',status:'CONFIRMED',createdBy:'admin',createdAt:instant}}));
 await page.route('**/travel',r=>r.fulfill({json:{snapshot:{passScope:1,passStart:'2026-12-02',passEnd:'2026-12-31',observedAt:instant},transactions:[]}}));
 await page.route('**/management',r=>r.fulfill({json:{status:'ACTIVE',version:3,reason:'Kiểm tra'}}));
 await page.goto('/cards/'+id);await expect(page.getByText('02/12/2026 – 31/12/2026',{exact:true})).toBeVisible();await page.getByRole('tab',{name:'Lịch sử giao dịch',exact:true}).click();const region=page.getByRole('region',{name:'Vé và lịch sử hành trình'});
 await expect(region).toContainText('không phải trạng thái trực tiếp');
 await page.route('**/travel',r=>r.fulfill({json:{masked:true,snapshot:{passScope:1,passStart:'2026-12-02',passEnd:'2026-12-31'},transactions:[]}}));
 await region.getByRole('button',{name:'Làm mới vé'}).click();await expect(region).toContainText('được ẩn theo quyền');await expect(region).not.toContainText('31/12/2026');
});
test('management patch sends expected version and never changes card wallet',async({page})=>{
 await setup(page);await page.route('**/api/v1/cards/card-1',r=>r.fulfill({json:{id:'card-1',cardHandle:'handle',cardCode:'TEST',status:'CONFIRMED',createdBy:'admin',createdAt:instant}}));
 await page.route('**/management',r=>r.request().method()==='PATCH'?r.fulfill({json:{status:'LOST',version:4,reason:'Báo mất'}}):r.fulfill({json:{status:'ACTIVE',version:3,reason:''}}));
 await page.goto('/cards/card-1');await page.getByRole('button',{name:'Đổi trạng thái',exact:true}).click();await page.getByLabel('Trạng thái quản lý mới').selectOption('LOST');await page.getByLabel('Lý do thay đổi trạng thái').fill('Báo mất');
 let patches=0;page.on('request',r=>{if(r.method()==='PATCH'&&r.url().endsWith('/management'))patches++;});
 await page.getByTestId('management-save').click();const dialog=page.getByRole('dialog',{name:'Xác nhận đổi trạng thái'});await expect(dialog).toContainText('Báo mất');expect(patches).toBe(0);await dialog.getByRole('button',{name:'Hủy',exact:true}).click();expect(patches).toBe(0);
 await page.getByTestId('management-save').click();const sent=page.waitForRequest(r=>r.method()==='PATCH'&&r.url().endsWith('/management'));await dialog.getByRole('button',{name:'Đồng ý đổi trạng thái'}).click();expect((await sent).postDataJSON()).toEqual({status:'LOST',expectedVersion:3,reason:'Báo mất'});
});
test('catalog exposes server fares and pass products without purchase controls',async({page})=>{
 await setup(page);await page.route('**/api/v1/catalog',r=>r.fulfill({json:{version:'DEMO-1',routes:[{id:1,code:'B01',name:'Xe buýt',baseFare:8000,stations:[{id:1,name:'Bến 1'}]}],passProducts:[{scope:1,name:'Tháng B01',days:30,fee:200000}]}}));
 await page.goto('/catalog');await expect(page.getByRole('heading',{name:'Danh mục vé và tuyến',exact:true})).toBeVisible();await expect(page.getByText('Bến 1',{exact:true})).toBeVisible();await expect(page.getByText('200.000 ₫',{exact:true})).toBeVisible();
});


test('CSV rejection displays the server reason and allows retry',async({page})=>{
 await setup(page);await page.route('**/api/v1/transactions/export?*',r=>r.fulfill({status:400,json:{message:'Tối đa 10000 dòng; thu hẹp bộ lọc.'}}));
 await page.goto('/transactions');await page.getByRole('button',{name:'Xuất CSV'}).click();await expect(page.getByRole('alert')).toContainText('Tối đa 10000 dòng');await expect(page.getByRole('button',{name:'Xuất CSV'})).toBeEnabled();
});
test('USER keeps the shared overview with a reduced menu and no account screen',async({page})=>{
 await setup(page);await page.route('**/api/v1/me',r=>r.fulfill({json:{...user,roles:['USER']}}));
 await page.goto('/overview');await expect(page.getByRole('heading',{name:'Thẻ giao thông thông minh',exact:true})).toBeVisible();
 await expect(page.getByRole('navigation').getByRole('link')).toHaveText(['Tổng quan','Chi tiết thẻ','Giao dịch']);
 await page.goto('/devices');await expect(page).toHaveURL(/overview$/);await page.goto('/users');await expect(page).toHaveURL(/overview$/);
});

test('product overview links to working pages and fits mobile screens',async({page})=>{
 await setup(page);await page.goto('/overview');
 await page.getByRole('link',{name:'Quản lý thẻ',exact:true}).click();await expect(page).toHaveURL(/\/cards$/);
 await page.goto('/overview');await page.getByRole('link',{name:'Khám phá vé và tuyến',exact:true}).click();await expect(page).toHaveURL(/\/catalog$/);
 await page.goto('/overview');await page.getByRole('link',{name:'Tra cứu giao dịch',exact:true}).click();await expect(page).toHaveURL(/\/transactions$/);
 await page.goto('/overview');await page.getByRole('link',{name:'Xem báo cáo hoạt động',exact:true}).click();await expect(page).toHaveURL(/\/reports$/);
 await page.goto('/overview');await page.screenshot({path:'test-results/product-overview-desktop.png',fullPage:true});
 await page.setViewportSize({width:390,height:844});
 await expect(page.getByRole('heading',{name:'Thẻ giao thông thông minh',exact:true})).toBeVisible();
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBe(true);
 await page.screenshot({path:'test-results/product-overview-mobile.png',fullPage:true});
});
test('account edits send only mutable metadata with CSRF',async({page})=>{
 await setup(page);
 await page.route('**/api/v1/admin/users?*',r=>r.fulfill({json:{items:[{id:2,username:'passenger',displayName:'Người dùng',enabled:true,roles:['USER']}],total:1}}));
 await page.goto('/users');await page.getByLabel('Họ tên passenger',{exact:true}).fill('Tên mới');const account=page.waitForRequest(r=>r.method()==='PATCH'&&r.url().endsWith('/admin/users/2'));await page.getByTestId('user-save-passenger').click();expect((await account).postDataJSON()).toEqual({displayName:'Tên mới',roles:['USER'],enabled:true});
});
