import {test,expect,Page} from '@playwright/test';
const initial={version:1,passPrices:[200000,300000,450000],tripPrices:[8000,15000],passDiscounts:[0,60,40,80],tripDiscounts:[0,60,40,80]};
async function setup(page:Page,role='ADMIN',conflict=false){
 let policy=structuredClone(initial);let writes=0;
 await page.route('**/api/v1/**',async route=>{
  const request=route.request(),path=new URL(request.url()).pathname;
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:role.toLowerCase(),displayName:'Pricing',enabled:true,roles:[role]}});
  if(path.endsWith('/auth/csrf'))return route.fulfill({json:{token:'pricing-csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/catalog'))return route.fulfill({json:{version:String(policy.version),pricing:policy,routes:[{id:1,code:'B01',name:'Xe buýt',baseFare:policy.tripPrices[0],stations:[]},{id:2,code:'M01',name:'Tàu điện',baseFare:policy.tripPrices[1],stations:[]}],passProducts:['Xe buýt','Tàu điện','Liên tuyến'].map((name,i)=>({scope:i+1,code:['BUS30','MET30','ALL30'][i],name,days:30,fee:policy.passPrices[i]}))}});
  if(path.endsWith('/admin/pricing')&&request.method()==='PUT'){
   writes++;expect(request.headers()['x-csrf-token']).toBe('pricing-csrf');const body=request.postDataJSON();
   if(conflict)return route.fulfill({status:409,json:{message:'Bảng giá đã được thay đổi. Làm mới và kiểm tra lại trước khi lưu.'}});
   expect(body.version).toBe(policy.version);policy={...body,version:policy.version+1};return route.fulfill({json:policy});
  }
  return route.fulfill({json:{items:[],total:0,page:0,size:20}});
 });
 return {writes:()=>writes,policy:()=>policy};
}
test('admin changes base prices and per-category discounts, saved version survives reload',async({page})=>{
 const fixture=await setup(page);await page.goto('/catalog');await expect(page.getByRole('heading',{name:'Ưu đãi hiện tại'})).toBeVisible();
 const student=page.getByRole('row').filter({has:page.getByRole('cell',{name:'Học sinh',exact:true})});await expect(student).toContainText('60%');
 await page.getByRole('button',{name:'Chỉnh sửa bảng giá'}).click();await page.getByLabel('Giá gốc BUS30',{exact:true}).fill('250000');await page.getByLabel('Giảm vé 30 ngày Học sinh',{exact:true}).fill('70');await page.getByLabel('Giảm vé lượt Sinh viên',{exact:true}).fill('25');
 await page.getByRole('button',{name:'Lưu bảng giá'}).click();await expect(page.getByRole('status').filter({hasText:'Đã lưu bảng giá'})).toContainText('phiên bản 2');expect(fixture.writes()).toBe(1);expect(fixture.policy().passPrices[0]).toBe(250000);expect(fixture.policy().passDiscounts[1]).toBe(70);expect(fixture.policy().tripDiscounts[2]).toBe(25);
 await page.reload();await expect(page.getByText('Bảng giá phiên bản 2',{exact:true})).toBeVisible();await page.getByRole('button',{name:'Chỉnh sửa bảng giá'}).click();await expect(page.getByLabel('Giá gốc BUS30',{exact:true})).toHaveValue('250000');await expect(page.getByLabel('Giảm vé 30 ngày Học sinh',{exact:true})).toHaveValue('70');await page.screenshot({path:'../integration-tests/target/pricing-admin.png',fullPage:true});
});
test('USER cannot open the removed catalog screen',async({page})=>{const f=await setup(page,'USER');await page.goto('/catalog');await expect(page).toHaveURL(/\/overview$/);await expect(page.getByRole('link',{name:'Danh mục vé và tuyến',exact:true})).toHaveCount(0);await expect(page.getByRole('button',{name:'Chỉnh sửa bảng giá'})).toHaveCount(0);expect(f.writes()).toBe(0);});

test('invalid fields never write and a stale version keeps the draft for review',async({page})=>{
 const f=await setup(page,'ADMIN',true);await page.goto('/catalog');await page.getByRole('button',{name:'Chỉnh sửa bảng giá'}).click();
 await page.getByLabel('Giảm vé 30 ngày Học sinh',{exact:true}).fill('101');await expect(page.getByRole('button',{name:'Lưu bảng giá'})).toBeDisabled();expect(f.writes()).toBe(0);
 await page.getByLabel('Giảm vé 30 ngày Học sinh',{exact:true}).fill('65');await page.getByRole('button',{name:'Lưu bảng giá'}).click();await expect(page.getByRole('alert')).toContainText('Bảng giá đã được thay đổi');await expect(page.getByLabel('Giảm vé 30 ngày Học sinh',{exact:true})).toHaveValue('65');expect(f.writes()).toBe(1);
});
