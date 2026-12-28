import {test,expect} from '@playwright/test';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';

test('source-card top-ups appear once in the real MySQL-backed wallet history',async({page})=>{
 test.skip(process.env['TOPUP_E2E']!=='true','Requires isolated MySQL/backend and TopUpEndToEnd result.');
 const result=JSON.parse(readFileSync(resolve('../integration-tests/target/topup-e2e/result.json'),'utf8'));
 await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill(process.env['E2E_USERNAME']!);await page.getByLabel('Mật khẩu',{exact:true}).fill(process.env['E2E_PASSWORD']!);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await expect(page).toHaveURL(/overview/);
 await page.goto('/cards/'+result.cardId);await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).click();const wallet=page.getByRole('region',{name:'Ví và lịch sử nạp tiền'});
 await expect(wallet.getByText(new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND',maximumFractionDigits:0}).format(5053000),{exact:true}).first()).toBeVisible();
 await expect(wallet.getByRole('row')).toHaveCount(6);
 await expect(wallet.getByRole('cell',{name:'Thành công',exact:true})).toHaveCount(4);
 await expect(wallet.getByRole('cell',{name:'Bị từ chối',exact:true})).toHaveCount(1);
 await expect(wallet.getByRole('cell',{name:result.lastTransaction,exact:true})).toHaveCount(1);
 await page.reload();await expect(wallet.getByRole('row')).toHaveCount(6);
 await page.screenshot({path:'test-results/wallet-live.png',fullPage:true});
});

test('confirmed uploaded portrait is decoded after reopening the real card details',async({page})=>{
 test.skip(process.env['WEB_WORK_E2E']!=='true','Requires WebWorkEndToEnd result and isolated backend.');
 const result=JSON.parse(readFileSync(resolve('../integration-tests/target/web-work-e2e/result.json'),'utf8'));
 await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill(process.env['E2E_USERNAME']!);await page.getByLabel('Mật khẩu',{exact:true}).fill(process.env['E2E_PASSWORD']!);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await expect(page).toHaveURL(/overview/);
 await page.goto('/cards/'+result.cardId);const image=page.getByAltText('Ảnh chân dung chủ thẻ');await expect(image).toBeVisible();
 await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
 await page.reload();await expect.poll(()=>image.evaluate((img:HTMLImageElement)=>img.naturalWidth)).toBeGreaterThan(0);
});
