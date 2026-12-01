import {test,expect} from '@playwright/test';
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve} from 'node:path';
async function login(page:import('@playwright/test').Page){await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill('admin');await page.getByLabel('Mật khẩu',{exact:true}).fill('Test-only-password-2026');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await expect(page).toHaveURL(/overview/);}
test('prepare issuance with photo on web, no PIN, counter still pending',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires isolated test stack.');await login(page);await page.goto('/cards');await page.getByRole('link',{name:'Chuẩn bị phát hành',exact:true}).click();
 await page.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Web Trình Duyệt');await page.getByLabel('Ngày sinh',{exact:true}).fill('2001-02-03');await page.getByRole('combobox',{name:'Đối tượng',exact:true}).selectOption({label:'Sinh viên'});
 await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));
 await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toBeVisible();
 await expect(page.getByRole('button',{name:'Tạo phiếu phát hành',exact:true})).toBeEnabled();await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toBeVisible();
 const response=page.waitForResponse(r=>r.url().endsWith('/api/v1/issuance-requests')&&r.request().method()==='POST');await page.getByRole('button',{name:'Tạo phiếu phát hành',exact:true}).click();const reply=await response;expect(reply.status()).toBe(200);const body=await reply.json();const request=reply.request().postDataJSON();expect(request.photoBase64).toBeTruthy();expect(request.pin).toBeUndefined();
 await expect(page.getByRole('heading',{name:'Đã tạo phiếu phát hành',exact:true})).toBeVisible();await expect(page.getByText(body.id,{exact:true})).toBeVisible();
 writeFileSync(resolve('../integration-tests/target/web-browser-request.json'),JSON.stringify({id:body.id,cardCode:body.cardCode}));
 await page.screenshot({path:'test-results/web-issuance-request.png',fullPage:true});await page.getByRole('link',{name:'Xem chi tiết phiếu',exact:true}).click();await expect(page.getByText('Chưa nhận tại quầy',{exact:true})).toBeVisible();
 await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});
test('replacement photo is a pending web request and does not change card snapshot',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires WebWorkEndToEnd result.');const result=JSON.parse(readFileSync(resolve('../integration-tests/target/web-work-e2e/result.json'),'utf8'));await login(page);await page.goto('/cards/'+result.cardId);const panel=page.locator('app-card-maintenance');
 await expect(panel.locator('dd').filter({hasText:'Hồ Sơ Từ Web Mới'})).toBeVisible();await panel.getByLabel('Ảnh mới JPEG/PNG').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));await expect(panel.getByAltText('Ảnh đề nghị ghi vào thẻ')).toBeVisible();
 const response=page.waitForResponse(r=>r.url().endsWith('/api/v1/card-photo-requests')&&r.request().method()==='POST');await panel.getByRole('button',{name:'Tạo phiếu thay ảnh',exact:true}).click();const reply=await response;expect(reply.status()).toBe(200);const body=await reply.json();await expect(panel.getByRole('cell',{name:body.id,exact:true})).toBeVisible();await expect(panel.locator('dd').filter({hasText:'Hồ Sơ Từ Web Mới'})).toBeVisible();
 await page.screenshot({path:'test-results/web-photo-request.png',fullPage:true});await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});

test('lost issuance acknowledgement retries the same frozen request',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires isolated stack.');await login(page);await page.goto('/issuance-requests/new');const sent:unknown[]=[];let first=true;
 await page.route('**/api/v1/issuance-requests',async route=>{sent.push(route.request().postDataJSON());const response=await route.fetch();if(first){first=false;await route.fulfill({status:503,contentType:'application/json',body:'{"message":"ACK test lost"}'});}else await route.fulfill({response});});
 await page.getByLabel('Họ tên',{exact:true}).fill('Phiếu Không Nhân Đôi');await page.getByRole('button',{name:'Tạo phiếu phát hành',exact:true}).click();await expect(page.getByRole('button',{name:'Gửi lại cùng phiếu',exact:true})).toBeVisible();await expect(page.getByLabel('Họ tên',{exact:true})).toBeDisabled();
 await page.getByRole('button',{name:'Gửi lại cùng phiếu',exact:true}).click();await expect(page.getByRole('heading',{name:'Đã tạo phiếu phát hành',exact:true})).toBeVisible();expect(sent).toHaveLength(2);expect(sent[0]).toEqual(sent[1]);
});
