import {test,expect} from '@playwright/test';
import {readFileSync} from 'node:fs';import {resolve} from 'node:path';
test('travel history and W2 API agree with the actual card journey',async({page})=>{
 test.skip(process.env['TRAVEL_E2E']!=='true','Requires isolated travel source/HTTP/MySQL harness.');
 const result=JSON.parse(readFileSync(resolve('../integration-tests/target/travel-e2e/result.json'),'utf8'));
 await page.goto('/login');await page.getByLabel('Tên đăng nhập',{exact:true}).fill('admin');await page.getByLabel('Mật khẩu',{exact:true}).fill('Test-only-password-2026');await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await expect(page).toHaveURL(/overview/);
 await page.goto('/cards/'+result.cardId);await expect(page.getByText('2027-01-30',{exact:false}).first()).toHaveCount(0);
 const history=await page.request.get('/api/v1/cards/by-handle/'+result.handle+'/travel');expect(history.ok()).toBeTruthy();const body=await history.json();expect(body.snapshot.passScope).toBe(1);expect(body.snapshot.passEnd).toBe('2027-01-30');expect(body.transactions).toHaveLength(11);
 const tx=await page.request.get('/api/v1/transactions?q='+result.handle+'&size=100');expect(tx.ok()).toBeTruthy();const rows=(await tx.json()).items;expect(rows).toHaveLength(13);expect(rows.filter((r:{kind:string,status:string})=>r.kind==='RENEW'&&r.status==='SUCCESS')).toHaveLength(2);
 await page.goto('/transactions');await page.getByLabel('Mã thẻ hoặc mã giao dịch',{exact:true}).fill(result.handle);await page.getByRole('button',{name:'Lọc',exact:true}).click();await expect(page.getByRole('cell',{name:result.lastTravel,exact:true})).toBeVisible();
 await page.goto('/reports');await expect(page.getByTestId('report-passFeeTotal')).toBeVisible();await page.screenshot({path:'test-results/travel-w2-live.png',fullPage:true});
});
