import {test,expect,Page} from '@playwright/test';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
async function start(page:Page,name:string,reader:string){
 await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill('admin');await page.getByLabel('Mật khẩu',{exact:true}).fill('Test-only-password-2026');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await expect(page).toHaveURL(/overview/);
 await page.goto('/issuance-requests/new');await page.getByText('Đầu đọc',{exact:true}).click();await page.getByRole('button',{name:'Tìm lại đầu đọc',exact:true}).click();await page.getByRole('combobox',{name:'Đầu đọc thẻ',exact:true}).selectOption(reader);await page.getByLabel('Họ tên',{exact:true}).fill(name);await page.getByLabel('Ngày sinh',{exact:true}).fill('2000-01-01');
 await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toBeVisible();await expect(page.locator('input[type=password]')).toHaveCount(0);await expect(page.getByText('111111',{exact:true})).toBeVisible();
 await page.getByRole('combobox',{name:'Đầu đọc thẻ',exact:true}).selectOption(reader);await expect(page.getByRole('combobox',{name:'Đầu đọc thẻ',exact:true})).toHaveValue(reader);
}
function counters(reader:string){return JSON.parse(readFileSync(resolve('../integration-tests/target/bridge-counters.json'),'utf8'))[reader];}
test('web-issued card must change its initial PIN before top-up',async({page})=>{
 test.skip(process.env['LOCAL_BRIDGE_E2E']!=='true','Requires source-card bridge fixture.');await start(page,'Nạp Web Trọn Luồng','Source reader C');await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();await page.getByRole('link',{name:'Xem chi tiết thẻ',exact:true}).click();
 await page.getByRole('button',{name:'Nạp tiền',exact:true}).click();await expect(page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true})).toBeEnabled();await page.getByText('Đầu đọc',{exact:true}).click();await page.getByRole('combobox',{name:'Đầu đọc nạp tiền',exact:true}).selectOption('Source reader C');
 await page.getByLabel('PIN nạp tiền',{exact:true}).fill('111111');await page.getByRole('button',{name:'Xác nhận nạp tiền',exact:true}).click();await page.getByRole('dialog',{name:'Xác nhận nạp tiền',exact:true}).getByRole('button',{name:'Đã chuyển tiền',exact:true}).click();await expect(page.getByRole('alert').filter({hasText:'đổi PIN mặc định'})).toBeVisible();expect(counters('Source reader C').topUps).toBe(0);
});
test('web PIN goes only to loopback, card and photo are actually written',async({page})=>{
 test.skip(process.env['LOCAL_BRIDGE_E2E']!=='true','Requires source-card bridge fixture.');const backendBodies:Record<string,unknown>[]=[];page.on('request',r=>{if(r.url().includes('/api/')&&r.method()==='POST'){try{backendBodies.push(r.postDataJSON());}catch{}}});
 await start(page,'Phát Hành Web Trực Tiếp','Source reader A');await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();await expect(page.getByRole('status')).toContainText('Đã phát hành');
 for(const body of backendBodies){expect(body['pin']).toBeUndefined();expect(body['cardPin']).toBeUndefined();expect(body['repeatPin']).toBeUndefined();}
 expect(counters('Source reader A').initializations).toBe(1);expect(counters('Source reader A').photoCommits).toBe(1);expect(await page.evaluate(()=>Object.keys(localStorage).concat(Object.keys(sessionStorage)).filter(k=>/pin|bridge|grant/i.test(k)))).toEqual([]);
 await page.screenshot({path:'test-results/local-web-issued.png',fullPage:true});
});
test('lost bridge response recovers from completed state without initialize or PIN probe',async({page})=>{
 test.skip(process.env['LOCAL_BRIDGE_E2E']!=='true','Requires source-card bridge fixture.');await start(page,'Mất Phản Hồi Cầu Nối','Source reader B');let first=true;
 await page.route('http://127.0.0.1:18768/bridge/issue',async route=>{const response=await route.fetch();if(first){first=false;expect(response.status()).toBe(200);await route.fulfill({status:503,contentType:'application/json',body:'{"message":"Mất phản hồi thử nghiệm"}'});}else await route.fulfill({response});});
 await page.getByRole('button',{name:'Phát hành thẻ',exact:true}).click();await expect(page.getByRole('alert')).toContainText('Mất phản hồi thử nghiệm');await expect(page.locator('input[type=password]')).toHaveCount(0);await expect(page.getByRole('button',{name:'Tiếp tục phát hành',exact:true})).toBeDisabled();const before=counters('Source reader B');
 await page.getByRole('button',{name:'Đối chiếu kết quả',exact:true}).click();await expect(page.getByRole('heading',{name:'Đã phát hành thẻ',exact:true})).toBeVisible();expect(counters('Source reader B')).toEqual(before);
 await page.reload();await expect(page.getByLabel('Mã kết nối dịch vụ cục bộ',{exact:true})).toHaveCount(0);await expect(page.locator('input[type=password]')).toHaveCount(0);await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});
