import {test,expect} from '@playwright/test';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
test('current snapshot stays separate from proposed web profile update',async({page})=>{
 test.skip(process.env['MAINTENANCE_E2E']!=='true','Requires isolated maintenance harness.');
 const result=JSON.parse(readFileSync(resolve('../integration-tests/target/maintenance-e2e/result.json'),'utf8'));
 await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill('admin');await page.getByLabel('Mật khẩu',{exact:true}).fill('Test-only-password-2026');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();
 await expect(page).toHaveURL(/overview/);await page.goto('/cards/'+result.cardId);
 const panel=page.locator('app-card-maintenance');await expect(panel.getByRole('heading',{name:'Hồ sơ hiện tại đã xác nhận'})).toBeVisible();
 await expect(panel.locator('dd').filter({hasText:'Hồ Sơ Qua Web'})).toBeVisible();
 if(await panel.getByRole('button',{name:'Tạo phiếu cập nhật',exact:true}).isEnabled()) {
  await panel.getByLabel('Họ tên',{exact:true}).fill('Đề Nghị Từ Website');await panel.getByLabel('Ngày sinh',{exact:true}).fill('1998-01-02');
  await panel.getByRole('button',{name:'Tạo phiếu cập nhật',exact:true}).click();
 }
 await expect(panel.getByRole('cell',{name:'Đề Nghị Từ Website',exact:true})).toBeVisible();
 await expect(panel.locator('dd').filter({hasText:'Hồ Sơ Qua Web'})).toBeVisible();
 await expect(panel.getByRole('button',{name:'Tạo phiếu cập nhật',exact:true})).toBeDisabled();
 await page.screenshot({path:'test-results/maintenance-detail.png',fullPage:true});
 await page.setViewportSize({width:390,height:844});await expect(panel.getByRole('heading',{name:'Hồ sơ hiện tại đã xác nhận'})).toBeVisible();
 expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
});
