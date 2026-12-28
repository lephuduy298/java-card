import {test,expect,Page} from '@playwright/test';
const instant='2026-12-23T10:00:00Z';
const linked={id:'card-alice',cardHandle:'a'.repeat(32),cardCode:'TC2026000001'};
const passenger={id:2,username:'alice',displayName:'Nguyễn An',enabled:true,roles:['USER'],card:null as typeof linked|null};
const ownCard={card:{...linked,status:'CONFIRMED',fullName:'Nguyễn An',birthDate:'2000-01-01',priorityCode:0,managementStatus:'ACTIVE',createdAt:instant,confirmedAt:instant},wallet:{balance:125000,counter:1,observedAt:instant},travel:{passScope:1,passStart:'2026-12-01',passEnd:'2026-12-30'}};
async function setup(page:Page,role='USER',logged=true){
 let authenticated=logged;let cardData:any=structuredClone(ownCard);let members=[structuredClone(passenger)];const requests:{method:string;path:string;body:any;csrf?:string}[]=[];
 await page.route('**/api/v1/**',async route=>{
  const r=route.request(),path=new URL(r.url()).pathname;
  requests.push({method:r.method(),path,body:r.postData()?r.postDataJSON():null,csrf:r.headers()['x-csrf-token']});
  const me=role==='ADMIN'?{id:1,username:'admin',displayName:'Quản trị',enabled:true,roles:['ADMIN']}:passenger;
  if(path.endsWith('/auth/csrf'))return route.fulfill({json:{token:'account-csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/auth/login')){authenticated=true;return route.fulfill({json:me});}
  if(path.endsWith('/auth/logout')){authenticated=false;return route.fulfill({status:204});}
  if(path.endsWith('/me'))return authenticated?route.fulfill({json:me}):route.fulfill({status:401,json:{message:'Đăng nhập lại.'}});
  if(path==='/api/v1/customer/card')return route.fulfill({json:cardData});
  if(path==='/api/v1/customer/password')return route.fulfill({status:204});
  const view=path.replace('/api/v1/customer/workspace/','/api/v1/');
  if(view==='/api/v1/cards')return route.fulfill({json:{items:cardData.card?[cardData.card]:[],total:cardData.card?1:0}});
  if(view.startsWith('/api/v1/cards/')&&view.endsWith('/photo'))return route.fulfill({status:204});
  if(view==='/api/v1/cards/'+cardData.card?.id)return cardData.card?route.fulfill({json:cardData.card}):route.fulfill({status:404,json:{message:'Không tìm thấy thẻ trong tài khoản của bạn.'}});
  if(view.endsWith('/maintenance'))return route.fulfill({json:{snapshot:cardData.card}});
  if(view.endsWith('/management'))return route.fulfill({json:{status:'ACTIVE',version:0}});
  if(view.endsWith('/wallet'))return route.fulfill({json:{snapshot:cardData.wallet,transactions:[]}});
  if(view.endsWith('/travel'))return route.fulfill({json:{snapshot:cardData.travel,transactions:[]}});
  if(view.startsWith('/api/v1/cards/'))return route.fulfill({status:404,json:{message:'Không tìm thấy thẻ trong tài khoản của bạn.'}});
  if(view==='/api/v1/users')return route.fulfill({json:{items:[{...passenger,card:cardData.card?linked:null}],total:1}});
  if(view==='/api/v1/catalog')return route.fulfill({json:{version:'1',routes:[],passProducts:[]}});
  if(view==='/api/v1/reports/summary')return route.fulfill({json:{confirmedCards:1,topUpTotal:0,tripFareTotal:0,passFeeTotal:0,tripCount:0,pendingCount:0}});
  if(path==='/api/v1/admin/users'&&r.method()==='POST'){const body=r.postDataJSON();const next={...passenger,...body,id:3,card:null};members.push(next);return route.fulfill({json:next});}
  if(path==='/api/v1/admin/users')return route.fulfill({json:{items:members,total:members.length,page:0,size:20}});
  if(path==='/api/v1/admin/users/2/card'){members[0].card=r.method()==='DELETE'?null:linked;return route.fulfill({json:members[0]});}
  return route.fulfill({json:{items:[],total:0,page:0,size:20}});
 });
 return {requests,setCard:(data:unknown)=>{cardData=data;}};
}

test('USER login keeps the shared overview and only the three requested menu entries',async({page})=>{
 const f=await setup(page,'USER',false);await page.goto('/login');
 await page.getByLabel('Tên đăng nhập',{exact:true}).fill('alice');await page.getByLabel('Mật khẩu',{exact:true}).fill('Example-password-2026');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();
 await expect(page).toHaveURL(/\/overview$/);await expect(page.getByRole('heading',{name:'Thẻ giao thông thông minh',exact:true})).toBeVisible();
 await expect(page.getByRole('navigation').getByRole('link')).toHaveText(['Tổng quan','Chi tiết thẻ','Giao dịch']);
 await page.reload();await expect(page.getByRole('heading',{name:'Thẻ giao thông thông minh',exact:true})).toBeVisible();
 await page.getByRole('button',{name:'Đăng xuất',exact:true}).click();await expect(page).toHaveURL(/\/login$/);
 expect(f.requests.find(r=>r.path.endsWith('/auth/logout'))?.csrf).toBe('account-csrf');
});

test('USER opens its linked card directly and removed screens cannot be opened by URL',async({page})=>{
 const f=await setup(page);await page.goto('/overview');await page.getByRole('navigation').getByRole('link',{name:'Chi tiết thẻ',exact:true}).click();
 await expect(page).toHaveURL('/cards/'+linked.id);await expect(page.getByRole('heading',{name:'Chi tiết thẻ',exact:true})).toBeVisible();await expect(page.getByText(linked.cardCode,{exact:true})).toBeVisible();
 await expect(page.getByRole('navigation').getByRole('link',{name:'Chi tiết thẻ',exact:true})).toHaveClass(/active/);
 await expect(page.getByRole('link',{name:'← Danh sách thẻ',exact:true})).toHaveCount(0);await expect(page.getByLabel('Tìm mã thẻ hoặc họ tên')).toHaveCount(0);
 await page.getByRole('navigation').getByRole('link',{name:'Giao dịch',exact:true}).click();await expect(page.getByRole('heading',{name:'Giao dịch',exact:true})).toBeVisible();
 for(const url of ['/users','/account','/reports','/catalog','/issuance-requests/new']){await page.goto(url);await expect(page).toHaveURL(/\/overview$/);}
 await page.goto('/cards/another-card');await expect(page.getByRole('alert')).toContainText('Không tìm thấy thẻ');await expect(page.locator('.card-identity')).toHaveCount(0);
 expect(f.requests.filter(r=>/^\/api\/v1\/(admin\/|cards|transactions|reports|bridge|issuance-requests)/.test(r.path))).toEqual([]);
 expect(f.requests.filter(r=>/^\/api\/v1\/customer\/workspace\/(users|reports|catalog)/.test(r.path))).toEqual([]);
 expect(f.requests.filter(r=>r.path==='/api/v1/customer/workspace/cards')).toEqual([]);
});

test('direct card entry shows empty wallet and passes while failed refreshes stay unavailable',async({page})=>{
 const f=await setup(page);f.setCard({card:null});await page.goto('/cards');await expect(page.getByRole('heading',{name:'Chưa có thẻ liên kết',exact:true})).toBeVisible();await expect(page.getByRole('table')).toHaveCount(0);
 f.setCard({...ownCard,wallet:null,travel:null});await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page).toHaveURL('/cards/'+linked.id);await expect(page.getByText('0đ',{exact:true})).toBeVisible();await expect(page.getByText('Chưa có vé được đăng ký',{exact:true})).toBeVisible();
 f.setCard({...ownCard,wallet:{...ownCard.wallet,balance:0},travel:{passes:[]}});await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page.getByText('0đ',{exact:true})).toBeVisible();await expect(page.getByText('Chưa có vé được đăng ký',{exact:true})).toBeVisible();
 f.setCard(ownCard);await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page.getByText('125.000 ₫',{exact:true})).toBeVisible();
 await page.route('**/api/v1/customer/workspace/cards/by-handle/*/wallet',r=>r.fulfill({status:503,json:{}}));await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page.getByText('Chưa có dữ liệu',{exact:true})).toBeVisible();await expect(page.getByRole('alert')).toHaveCount(0);await expect(page.getByText('125.000 ₫',{exact:true})).toHaveCount(0);await expect(page.getByText('0đ',{exact:true})).toHaveCount(0);
});

test('admin can select only ADMIN or USER and newly created accounts default to USER',async({page})=>{
 const f=await setup(page,'ADMIN');await page.goto('/users');
 const role=page.getByLabel('Vai trò tài khoản mới',{exact:true});await expect(role).toHaveValue('USER');await expect(role.locator('option')).toHaveText(['Quản trị viên','Người dùng']);
 await page.getByLabel('Tên đăng nhập mới',{exact:true}).fill('new_customer');await page.getByLabel('Họ tên mới',{exact:true}).fill('Hành khách mới');await page.getByLabel('Mật khẩu ban đầu',{exact:true}).fill('Customer-password-2026');await page.getByRole('button',{name:'Tạo tài khoản',exact:true}).click();
 await expect(page.getByRole('status')).toContainText('Đã tạo tài khoản');await expect(page.getByLabel('Mật khẩu ban đầu',{exact:true})).toHaveValue('');
 const create=f.requests.find(r=>r.path==='/api/v1/admin/users'&&r.method==='POST');expect(create?.body.roles).toEqual(['USER']);expect(create?.csrf).toBe('account-csrf');
});

test('admin links an issued card and must confirm before unlinking it',async({page})=>{
 const f=await setup(page,'ADMIN');await page.goto('/users');await page.getByLabel('Mã thẻ liên kết alice',{exact:true}).fill(linked.cardCode);await page.getByRole('button',{name:'Liên kết',exact:true}).click();
 await expect(page.getByRole('link',{name:linked.cardCode,exact:true})).toBeVisible();await expect(page.getByLabel('Vai trò alice',{exact:true})).toBeDisabled();
 const link=f.requests.find(r=>r.path.endsWith('/2/card')&&r.method==='PUT');expect(link?.body).toEqual({cardCode:linked.cardCode});expect(link?.csrf).toBe('account-csrf');
 await page.getByRole('button',{name:'Hủy liên kết thẻ alice',exact:true}).click();const dialog=page.getByRole('dialog',{name:'Hủy liên kết thẻ',exact:true});await expect(dialog).toBeVisible();expect(f.requests.filter(r=>r.method==='DELETE')).toHaveLength(0);
 await dialog.getByRole('button',{name:'Giữ liên kết',exact:true}).click();expect(f.requests.filter(r=>r.method==='DELETE')).toHaveLength(0);
 await page.getByRole('button',{name:'Hủy liên kết thẻ alice',exact:true}).click();await dialog.getByRole('button',{name:'Hủy liên kết',exact:true}).click();await expect(page.getByRole('link',{name:linked.cardCode,exact:true})).toHaveCount(0);expect(f.requests.filter(r=>r.method==='DELETE')).toHaveLength(1);
});


test('USER overview has no removed links and opens monthly passes directly',async({page})=>{
 const f=await setup(page);await page.route('**/api/v1/customer/shop',r=>r.fulfill({json:{previewId:'preview',cardCode:linked.cardCode,balance:125000,bookingDate:'2026-12-24',passes:[],products:[{scope:1,name:'Xe buýt',fee:100000,basePrice:100000,start:'2026-12-24',end:'2027-01-22'}]}}));
 await page.goto('/overview');await expect(page.locator('main a[href="/catalog"],main a[href="/reports"],main a[href="/users"]')).toHaveCount(0);
 await page.getByRole('link',{name:'Mở vé tháng',exact:true}).click();await expect(page).toHaveURL('/cards/'+linked.id+'?action=pass');await expect(page.locator('app-customer-card-action')).toBeVisible();await expect(page.getByRole('button',{name:'Đăng ký',exact:true})).toBeVisible();
 expect(f.requests.some(r=>r.path==='/api/v1/customer/workspace/cards')).toBe(false);
});

test('Chi tiết thẻ resolves the current link again instead of using cached identity data',async({page})=>{
 const f=await setup(page);await page.goto('/cards');await expect(page).toHaveURL('/cards/'+linked.id);
 f.setCard({...ownCard,card:{...ownCard.card,id:'replacement-card',cardHandle:'b'.repeat(32),cardCode:'REPLACEMENT'}});
 await page.getByRole('navigation').getByRole('link',{name:'Chi tiết thẻ',exact:true}).click();await expect(page).toHaveURL('/cards/replacement-card');await expect(page.getByText('REPLACEMENT',{exact:true})).toBeVisible();
});

test('direct card entry retries a connection error without showing a registry',async({page})=>{
 await setup(page);await page.route('**/api/v1/customer/card',r=>r.fulfill({status:503,json:{}}));await page.goto('/cards');await expect(page.getByRole('alert')).toContainText('Chưa kết nối được máy chủ');await expect(page.getByRole('table')).toHaveCount(0);
 await page.unroute('**/api/v1/customer/card');await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page).toHaveURL('/cards/'+linked.id);
});

test('shared USER card screens fit a phone and a revoked session returns to login',async({page})=>{
 await setup(page);await page.setViewportSize({width:390,height:844});await page.goto('/cards/'+linked.id);await expect(page.getByText('125.000 ₫',{exact:true})).toBeVisible();
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);await page.screenshot({path:'test-results/user-account-mobile.png',fullPage:true});
 await page.route('**/api/v1/customer/workspace/cards/'+linked.id,r=>r.fulfill({status:401,json:{message:'Quyền tài khoản đã thay đổi.'}}));await page.getByRole('button',{name:'Làm mới',exact:true}).click();await expect(page).toHaveURL(/\/login$/);
});
