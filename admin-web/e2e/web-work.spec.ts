import {test,expect} from '@playwright/test';
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve} from 'node:path';
async function login(page:import('@playwright/test').Page){await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill('admin');await page.getByLabel('Mật khẩu',{exact:true}).fill('Test-only-password-2026');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await expect(page).toHaveURL(/overview/);}
test('prepare issuance with photo on web, no PIN, counter still pending',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires isolated test stack.');await login(page);await page.goto('/cards');await page.getByRole('link',{name:'Chuẩn bị phát hành',exact:true}).click();
 await page.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Web Trình Duyệt');await page.getByLabel('Ngày sinh',{exact:true}).fill('2001-02-03');await page.getByRole('combobox',{name:'Đối tượng',exact:true}).selectOption({label:'Sinh viên'});
 await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));
 await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toBeVisible();
 await page.getByText('Lưu để phát hành sau',{exact:true}).click();await expect(page.getByRole('button',{name:'Lưu hồ sơ',exact:true})).toBeEnabled();await page.getByLabel('Ảnh chân dung (không bắt buộc)').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));await expect(page.getByAltText('Ảnh đã chọn cho phiếu phát hành')).toBeVisible();
 const response=page.waitForResponse(r=>r.url().endsWith('/api/v1/issuance-requests')&&r.request().method()==='POST');await page.getByRole('button',{name:'Lưu hồ sơ',exact:true}).click();const reply=await response;expect(reply.status()).toBe(200);const body=await reply.json();const request=reply.request().postDataJSON();expect(request.photoBase64).toBeTruthy();expect(request.pin).toBeUndefined();
 await expect(page.getByRole('heading',{name:'Hồ sơ đã lưu',exact:true})).toBeVisible();await expect(page.getByText(body.cardCode,{exact:true})).toBeVisible();
 writeFileSync(resolve('../integration-tests/target/web-browser-request.json'),JSON.stringify({id:body.id,cardCode:body.cardCode}));
 await page.screenshot({path:'test-results/web-issuance-request.png',fullPage:true});await page.getByRole('link',{name:'Xem chi tiết thẻ',exact:true}).click();await expect(page.locator('.detail-fields dt')).toHaveText(['Số điện thoại','Ngày sinh','Ngày phát hành']);await expect(page.getByText('Chưa phát hành',{exact:true})).toBeVisible();
 await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});
test('direct photo update preserves confirmed snapshot when the local device refuses before writing',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires WebWorkEndToEnd result.');const result=JSON.parse(readFileSync(resolve('../integration-tests/target/web-work-e2e/result.json'),'utf8'));
 const terminal=readFileSync(resolve('../integration-tests/target/issuance-e2e/terminal.properties'),'utf8').match(/^terminal\.id=(.*)$/m)?.[1].trim();expect(terminal).toBeTruthy();
 await page.route('http://127.0.0.1:18768/bridge/status',r=>r.fulfill({json:{terminalId:terminal,busy:false,readers:['Fixture reader']}}));
 await page.route('http://127.0.0.1:18768/bridge/card-action',r=>r.fulfill({status:409,json:{message:'Đầu đọc thử nghiệm chưa ghi thẻ.',safeToSubmit:true}}));
 await login(page);await page.goto('/cards/'+result.cardId);await page.getByRole('button',{name:'Chỉnh sửa thông tin',exact:true}).click();const panel=page.locator('app-card-maintenance');
 await expect(panel.getByLabel('Họ tên',{exact:true})).toHaveValue('Hồ Sơ Từ Web Mới');await panel.getByLabel('Ảnh mới JPEG/PNG').setInputFiles(resolve('../integration-tests/target/maintenance-e2e/photo.png'));await expect(panel.getByAltText('Ảnh đề nghị ghi vào thẻ')).toBeVisible();
 const response=page.waitForResponse(r=>r.url().endsWith('/api/v1/card-photo-requests/counter')&&r.request().method()==='POST');await panel.getByRole('button',{name:'Cập nhật ảnh',exact:true}).click();const reply=await response;expect(reply.status()).toBe(200);const body=await reply.json();expect(reply.request().postDataJSON().pin).toBeUndefined();
 await expect(panel.getByRole('button',{name:'Tiếp tục cập nhật',exact:true})).toBeVisible();const current=await page.request.get('/api/v1/cards/by-handle/'+result.handle+'/maintenance');const data=await current.json();expect(data.snapshot.fullName).toBe('Hồ Sơ Từ Web Mới');expect(data.operations.some((o:{id:string;status:string})=>o.id===body.id&&o.status==='PENDING')).toBeTruthy();
 await page.screenshot({path:'test-results/web-photo-request.png',fullPage:true});await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});

test('lost issuance acknowledgement retries the same frozen request',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires isolated stack.');await login(page);await page.goto('/issuance-requests/new');const sent:unknown[]=[];let first=true;
 await page.route('**/api/v1/issuance-requests',async route=>{sent.push(route.request().postDataJSON());const response=await route.fetch();if(first){first=false;await route.fulfill({status:503,contentType:'application/json',body:'{"message":"ACK test lost"}'});}else await route.fulfill({response});});
 await page.getByLabel('Họ tên',{exact:true}).fill('Phiếu Không Nhân Đôi');await page.getByText('Lưu để phát hành sau',{exact:true}).click();await page.getByRole('button',{name:'Lưu hồ sơ',exact:true}).click();await expect(page.getByRole('button',{name:'Thử lưu lại',exact:true})).toBeVisible();await expect(page.getByLabel('Họ tên',{exact:true})).toBeDisabled();
 await page.getByRole('button',{name:'Thử lưu lại',exact:true}).click();await expect(page.getByRole('heading',{name:'Hồ sơ đã lưu',exact:true})).toBeVisible();expect(sent).toHaveLength(2);expect(sent[0]).toEqual(sent[1]);
});
