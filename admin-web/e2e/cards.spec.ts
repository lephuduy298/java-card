import {test,expect,Page} from '@playwright/test';
const states=['ACTIVE','LOCKED','LOST','SUSPENDED','RETIRED'];
const names=['Hoạt động','Bị khóa','Báo mất','Tạm ngưng','Ngừng sử dụng'];
async function setup(page:Page,missingStatus=false){
 const requests:URL[]=[];
 await page.route('**/api/v1/**',r=>{
  const url=new URL(r.request().url());
  if(url.pathname.endsWith('/me'))return r.fulfill({json:{id:1,username:'admin',displayName:'Quản trị',roles:['ADMIN'],enabled:true}});
  if(url.pathname==='/api/v1/cards'){
   requests.push(url);const selected=url.searchParams.get('managementStatus');
   const items=states.filter(s=>!selected||s===selected).map((s,i)=>({id:'card-'+s,cardCode:'TC202600000'+i,cardHandle:s,fullName:'Hành khách '+s,priorityCode:0,status:'CONFIRMED',managementStatus:missingStatus?null:s,createdAt:'2026-12-27T06:00:00Z',confirmedAt:'2026-12-27T06:00:00Z'}));
   return r.fulfill({json:{items,total:items.length,page:0,size:20}});
  }
  return r.fulfill({json:{}});
 });
 await page.goto('/cards');return requests;
}
test('registry shows actual card states and filters by them while retaining the confirmed-card scope',async({page})=>{
 const requests=await setup(page);
 await expect(page.locator('tbody .badge')).toHaveText(names);await expect(page.getByRole('cell',{name:'Đã phát hành',exact:true})).toHaveCount(0);
 await expect(page.locator('tbody .badge-ready')).toHaveCount(1);
 const filter=page.getByLabel('Trạng thái',{exact:true});await expect(filter.locator('option')).toHaveText(['Tất cả',...names]);
 for(const state of ['LOCKED','LOST']){
  await filter.selectOption(state);await page.getByRole('button',{name:'Tìm kiếm',exact:true}).click();
  await expect(page.locator('tbody .badge')).toHaveText([names[states.indexOf(state)]]);
  expect(requests.at(-1)?.searchParams.get('status')).toBe('CONFIRMED');expect(requests.at(-1)?.searchParams.get('managementStatus')).toBe(state);
 }
});
test('missing usage status is displayed as unknown rather than inferred from issuance',async({page})=>{
 await setup(page,true);await expect(page.locator('tbody .badge')).toHaveText(states.map(()=>'Chưa xác định'));await expect(page.locator('tbody .badge-ready')).toHaveCount(0);
});
