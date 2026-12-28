import {test,expect} from '@playwright/test';

test.skip(process.env['E2E_NATIVE_DEMO']!=='1','Owned native demo environment only.');
const adminDb=process.env['E2E_ADMIN_DB_DEMO']==='1';
const bridgeUrl=adminDb?'http://127.0.0.1:18768':'http://127.0.0.1:18767';
const backendUrl=adminDb?'http://127.0.0.1:8080':'http://127.0.0.1:18195';
test('isolated deployed web uses its own bridge and displays the native card',async({page})=>{
 await page.goto('/');
 const bridge=await page.evaluate(async(url)=>{const result=await fetch(url+'/bridge/status',{mode:'cors',credentials:'omit'});if(!result.ok)throw new Error('Demo bridge unavailable');return result.json();},bridgeUrl);
 expect(bridge.backend).toBe(backendUrl);expect(bridge.terminalId).toBe('CRYPTO-DEMO-COUNTER');expect(bridge.readers).toContain(adminDb?'JCIDE transport_admin (isolated TCP)':'JCIDE encrypted demo (isolated TCP)');
 const src=await page.locator('script[type="module"]').getAttribute('src');expect(src).toBeTruthy();const bundle=await (await page.request.get('/'+src)).text();expect(bundle).toContain(bridgeUrl);expect(bundle).not.toContain('http://127.0.0.1:8765');
 const wrongOrigin=await page.request.get(bridgeUrl+'/bridge/status',{headers:{Origin:'http://127.0.0.1:4200'}});expect(wrongOrigin.status()).toBe(403);
 await page.getByLabel('Tên đăng nhập',{exact:true}).fill(process.env['E2E_CRYPTO_ADMIN']!);await page.getByLabel('Mật khẩu',{exact:true}).fill(process.env['E2E_CRYPTO_PASSWORD']!);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();
 await page.getByRole('link',{name:'Danh sách thẻ',exact:true}).click();await page.getByRole('textbox',{name:'Tìm mã thẻ hoặc họ tên'}).fill(process.env['E2E_CRYPTO_CARD_CODE']!);await page.getByRole('button',{name:'Tìm kiếm',exact:true}).click();await expect(page.locator('tbody tr')).toHaveCount(1);await page.getByRole('link',{name:'Xem chi tiết',exact:true}).click();
 await expect(page.getByRole('heading',{name:'Hồ sơ mã hóa đã sửa',exact:true})).toBeVisible();await expect(page.getByRole('definition').filter({hasText:/^0912345678$/})).toBeVisible();await expect(page.getByRole('img',{name:'Ảnh chân dung chủ thẻ'})).toBeVisible();
 await page.screenshot({path:adminDb?'../.local/admin-encrypted-demo/admin-card.png':'../.local/encrypted-demo/admin-card.png',fullPage:true});
});
