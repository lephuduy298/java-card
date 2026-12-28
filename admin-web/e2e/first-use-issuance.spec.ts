import {test,expect,Page} from '@playwright/test';

const id='00000000-0000-4000-8000-000000000001';
async function setup(page:Page,legacy=false){
 const backendBodies:Record<string,unknown>[]=[];
 const card={id,cardCode:'TC2026000001',fullName:'Nguyễn Văn An',photoDigest:null,pinChangeRequired:!legacy,requestSource:'WEB',status:'ISSUING'};
 await page.route('**/api/v1/**',async route=>{
  const request=route.request(),path=new URL(request.url()).pathname;
  if(request.method()==='POST'){const body=request.postDataJSON();backendBodies.push(body);expect(body.pin).toBeUndefined();expect(body.repeatPin).toBeUndefined();}
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:'admin',displayName:'Admin',enabled:true,roles:['ADMIN']}});
  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/bridge/grants'))return route.fulfill({json:{token:'f'.repeat(64)}});
  if(path.endsWith('/issuance-requests')||path==='/api/v1/cards/'+id)return route.fulfill({json:card});
  return route.fulfill({status:404,json:{message:'Unexpected fixture endpoint'}});
 });
 await page.route('http://127.0.0.1:18768/bridge/status',route=>route.fulfill({json:{terminalId:'TEST-QUAY',backend:'http://127.0.0.1:8081',busy:false,readers:['Demo reader']}}));
 return {backendBodies,card};
}

test('new website issuance needs no PIN inputs and sends no PIN to backend',async({page})=>{
 const {backendBodies}=await setup(page);let writes=0;
 await page.route('http://127.0.0.1:18768/bridge/issue',route=>{writes++;const body=route.request().postDataJSON();expect(body.pin).toBe('');expect(body.mode).toBe('ISSUE');return route.fulfill({json:{id,cardCode:'TC2026000001',status:'CONFIRMED',message:'Đã phát hành thẻ. PIN mặc định: 111111. Chủ thẻ cần đổi PIN tại quầy trong lần sử dụng đầu tiên.'}});});
 await page.goto('/issuance-requests/new');
 await expect(page.getByText('111111',{exact:true})).toBeVisible();await expect(page.locator('input[type=password]')).toHaveCount(0);
 const accountOption=page.getByRole('checkbox',{name:'Cấp tài khoản ứng dụng',exact:true});const bounds=await accountOption.boundingBox();expect(bounds?.width).toBe(18);expect(bounds?.height).toBe(18);
 await accountOption.focus();await accountOption.press('Space');await expect(accountOption).toBeChecked();await accountOption.press('Space');await expect(accountOption).not.toBeChecked();
 await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles({name:'portrait.png',mimeType:'image/png',buffer:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aD1cAAAAASUVORK5CYII=','base64')});await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toBeVisible();await page.getByRole('button',{name:'Bỏ ảnh',exact:true}).click();await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toHaveCount(0);
 await page.getByLabel('Số điện thoại',{exact:true}).fill('0912345678');await page.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Văn An');await page.getByText('Đầu đọc',{exact:true}).click();await expect(page.getByRole('combobox',{name:'Đầu đọc thẻ',exact:true})).toHaveValue('Demo reader');await page.getByText('Đầu đọc',{exact:true}).click();
 await page.screenshot({path:'test-results/first-use-web-issuance.png',fullPage:true});
 await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();await page.screenshot({path:'test-results/first-use-web-issuance-mobile.png',fullPage:true});
 await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();await expect(page.getByRole('status')).toContainText('111111');await expect(page.getByRole('status')).toContainText('đổi PIN');
 expect(writes).toBe(1);expect(backendBodies.some(body=>'fullName' in body)).toBe(true);
});

test('failed issuance returns to an editable form and the next click creates a fresh attempt',async({page})=>{
 const {backendBodies}=await setup(page);let writes=0;
 await page.route('**/api/v1/issuance-requests/*/discard',r=>r.fulfill({json:null}));
 await page.route('http://127.0.0.1:18768/bridge/issue',route=>{writes++;return writes===1?route.fulfill({status:409,json:{message:'Không tìm thấy applet (SW=6A82)'}}):route.fulfill({json:{id,status:'CONFIRMED',message:'Đã phát hành thẻ. PIN ban đầu 111111.'}});});
 await page.goto('/issuance-requests/new');await page.getByLabel('Số điện thoại',{exact:true}).fill('0912345678');await page.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Văn An');
 await expect(page.getByText('Lưu để phát hành sau',{exact:true})).toHaveCount(0);await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 await expect(page.getByRole('alert')).toContainText('SW=6A82');await expect(page.getByLabel('Họ tên',{exact:true})).toBeEnabled();
 await expect(page.getByRole('button',{name:'Tiếp tục phát hành',exact:true})).toHaveCount(0);await expect(page.getByRole('button',{name:'Đối chiếu kết quả',exact:true})).toHaveCount(0);await expect(page).toHaveURL(/\/issuance-requests\/new$/);
 await page.getByLabel('Số điện thoại',{exact:true}).fill('0912345678');await page.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Văn Bình');await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();
 const sent=backendBodies.filter(b=>'clientRequestId' in b);expect(sent).toHaveLength(2);expect(sent[0]['clientRequestId']).not.toBe(sent[1]['clientRequestId']);expect(sent[1]['fullName']).toBe('Nguyễn Văn Bình');
});

test('old pending issuance URLs open a fresh form without fetching or replaying the request',async({page})=>{
 await setup(page,true);let restored=0;page.on('request',r=>{if(new URL(r.url()).pathname==='/api/v1/cards/'+id)restored++;});
 await page.goto('/issuance-requests/new?request='+id);await expect(page).toHaveURL(/\/issuance-requests\/new$/);
 await expect(page.getByLabel('Họ tên',{exact:true})).toHaveValue('');await expect(page.locator('input[type=password]')).toHaveCount(0);expect(restored).toBe(0);
 await expect(page.getByRole('button',{name:'Tiếp tục phát hành',exact:true})).toHaveCount(0);
});

test('lost bridge response checks the confirmed backend result without a second card write',async({page})=>{
 const {card}=await setup(page);let writes=0;
 await page.route('**/api/v1/issuance-requests/*/discard',r=>r.fulfill({json:{...card,status:'CONFIRMED'}}));
 await page.route('http://127.0.0.1:18768/bridge/issue',r=>{writes++;return r.fulfill({status:503,json:{message:'Mất phản hồi'}});});
 await page.goto('/issuance-requests/new');await page.getByLabel('Số điện thoại',{exact:true}).fill('0912345678');await page.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Văn An');await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();
 await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();expect(writes).toBe(1);await expect(page.getByRole('button',{name:'Đối chiếu kết quả',exact:true})).toHaveCount(0);
});
