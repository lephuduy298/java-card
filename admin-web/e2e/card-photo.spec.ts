import {test,expect} from '@playwright/test';
const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=','base64');
const id='00000000-0000-0000-0000-000000000001';

test.beforeEach(async({page})=>{
 await page.route('**/api/v1/**',async route=>{
  const path=new URL(route.request().url()).pathname;
  if(path.endsWith('/photo'))return route.fulfill({contentType:'image/png',body:png});
  let body:unknown={};
  if(path.endsWith('/me'))body={id:1,username:'admin',displayName:'Admin',enabled:true,roles:['ADMIN']};
  if(path==='/api/v1/cards/'+id)body={id,cardCode:'TEST-001',cardHandle:'a'.repeat(32),clientRequestId:id,terminalId:'TEST',createdBy:'admin',fullName:'Nguyễn Văn Test',birthDate:'2000-01-01',priorityCode:0,status:'CONFIRMED',evidenceLevel:'TERMINAL_REPORTED',createdAt:'2026-12-02T00:00:00Z',confirmedAt:'2026-12-02T00:00:00Z',requestSource:'WEB',photoDigest:'b'.repeat(64)};
  if(path.endsWith('/maintenance'))body={snapshot:{revision:2,fullName:'Nguyễn Văn Test',birthDate:'2000-01-01',priorityCode:0,photoLength:png.length,observedAt:'2026-12-02T00:00:00Z'},operations:[]};
  return route.fulfill({json:body});
 });
});

test('retired issuance request URLs cannot restore old request photos',async({page})=>{
 let requested=false;page.on('request',r=>{if(new URL(r.url()).pathname.endsWith('/photo'))requested=true;});
 await page.goto('/issuance-requests/new?request='+id);
 await expect(page).toHaveURL(/\/issuance-requests\/new$/);
 await expect(page.getByAltText('Ảnh đính kèm phiếu phát hành')).toHaveCount(0);
 expect(requested).toBe(false);
});

test('missing photo shows a placeholder and refresh can load a new photo',async({page})=>{
 await page.route('**/api/v1/cards/*/photo?*',route=>route.fulfill({status:204}));
 await page.goto('/cards/'+id);
 await expect(page.getByText('Chưa có ảnh để hiển thị.',{exact:true})).toBeVisible();
 await expect(page.getByAltText('Ảnh chân dung chủ thẻ')).toHaveCount(0);
 await page.unroute('**/api/v1/cards/*/photo?*');
 await page.getByRole('button',{name:'Làm mới',exact:true}).click();
 const image=page.getByAltText('Ảnh chân dung chủ thẻ');
 await expect(image).toBeVisible();
 await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
});

test('replacement photo is decoded in preview',async({page})=>{
 await page.goto('/cards/'+id);
 await page.getByRole('button',{name:'Chỉnh sửa thông tin',exact:true}).click();
 await page.getByLabel('Ảnh mới JPEG/PNG').setInputFiles({name:'photo.png',mimeType:'image/png',buffer:png});
 const image=page.getByAltText('Ảnh đề nghị ghi vào thẻ');
 await expect(image).toBeVisible();
 await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
});

test('USER cannot request a photo when the scoped card lookup denies access',async({page})=>{
 await page.route('**/api/v1/me',route=>route.fulfill({json:{id:2,username:'passenger',displayName:'Passenger',enabled:true,roles:['USER']}}));
 await page.route('**/api/v1/customer/workspace/cards/'+id,route=>route.fulfill({status:404,json:{message:'Không tìm thấy thẻ trong tài khoản của bạn.'}}));
 let requested=false;page.on('request',r=>{if(new URL(r.url()).pathname.endsWith('/photo'))requested=true;});
 await page.goto('/cards/'+id);await expect(page.getByRole('alert')).toContainText('Không tìm thấy thẻ');await expect(page.getByAltText('Ảnh chân dung chủ thẻ')).toHaveCount(0);expect(requested).toBe(false);
});

test('selected photo is decoded in issuance preview',async({page})=>{
 await page.goto('/issuance-requests/new');
 await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles({name:'photo.png',mimeType:'image/png',buffer:png});
 const image=page.getByAltText('Ảnh đã chọn cho phiếu phát hành');
 await expect(image).toBeVisible();
 await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
});

test('card photo is decoded after reopening details',async({page})=>{
 await page.goto('/cards/'+id);
 const image=page.getByAltText('Ảnh chân dung chủ thẻ');
 await expect(image).toBeVisible();
 await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
 await page.reload();
 await expect(image).toBeVisible();
 await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
 await page.screenshot({path:'test-results/card-photo-details.png',fullPage:true});
});
