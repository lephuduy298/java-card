import { test, expect, Page } from '@playwright/test';

// Created and cleaned by EncryptedCustomerEndToEnd on transport_crypto_test only.
test.skip(!process.env['E2E_CRYPTO_ADMIN'], 'Run tools/test-encrypted-end-to-end.ps1 with its isolated fixtures.');
const money=(value:string)=>new RegExp(value.replace(/\B(?=(\d{3})+(?!\d))/g,'[.,]'));
async function login(page: Page, variable: string) {
  await page.goto('/');
  await page.getByLabel('Tên đăng nhập', { exact: true }).fill(process.env[variable]!);
  const password=variable==='E2E_CRYPTO_USER'?(process.env['E2E_CRYPTO_USER_PASSWORD']??process.env['E2E_CRYPTO_PASSWORD']):process.env['E2E_CRYPTO_PASSWORD'];
  await page.getByLabel('Mật khẩu', { exact: true }).fill(password!);
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
}

test('encrypted ADMIN search, profile/photo and report render decoded values', async ({ page }) => {
  await login(page, 'E2E_CRYPTO_ADMIN');
  if(process.env['E2E_NORMAL_RUN']==='1'){
    const bridge=await page.evaluate(async()=>{const r=await fetch('http://127.0.0.1:18768/bridge/status',{credentials:'omit'});if(!r.ok)throw new Error('Normal bridge unavailable');return r.json();});
    expect(bridge.backend).toBe('http://127.0.0.1:8080');expect(bridge.terminalId).toBe('LOCAL-COUNTER-01');expect(bridge.readers).toEqual(['JCIDE transport_admin (isolated TCP)']);
  }
  await page.getByRole('link', { name: 'Danh sách thẻ', exact: true }).click();
  await page.getByRole('textbox', { name: 'Tìm mã thẻ hoặc họ tên' }).fill(process.env['E2E_CRYPTO_CARD_CODE']!);
  await page.getByRole('button', { name: 'Tìm kiếm', exact: true }).click();
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await page.getByRole('link', { name: 'Xem chi tiết', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Hồ sơ mã hóa đã sửa', exact: true })).toBeVisible();
  await expect(page.getByRole('img', { name: 'Ảnh chân dung chủ thẻ' })).toBeVisible();
  await page.getByRole('link', { name: 'Báo cáo', exact: true }).click();
  await expect(page.getByTestId('report-topUpTotal')).toHaveText(money(process.env['E2E_CRYPTO_TOPUP_TOTAL']??'600000'));
  await expect(page.getByTestId('report-passFeeTotal')).toHaveText(money(process.env['E2E_CRYPTO_PASS_TOTAL']??'400000'));
  await expect(page.getByTestId('report-tripFareTotal')).toHaveText(money(process.env['E2E_CRYPTO_TRIP_TOTAL']??'45000'));
  await expect(page.locator('body')).not.toContainText('tdb1:');
  await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click();
  await expect(page.getByLabel('Tên đăng nhập', { exact: true })).toBeVisible();
});

test('encrypted USER shares ADMIN card and transaction screens with owned decoded data', async ({ page }) => {
  await login(page, 'E2E_CRYPTO_USER');
  await expect(page.getByRole('heading', { name: 'Thẻ giao thông thông minh', exact: true })).toBeVisible();
  await page.getByRole('navigation').getByRole('link', { name: 'Chi tiết thẻ', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Hồ sơ mã hóa đã sửa', exact: true })).toBeVisible();
  await expect(page.locator('.card-summary-item').first()).toContainText(/155[.,]000/);
  await expect(page.getByRole('button', { name: 'Reset PIN thẻ', exact: true })).toHaveCount(0);
  const response=page.waitForResponse(r=>new URL(r.url()).pathname==='/api/v1/customer/workspace/transactions');
  await page.getByRole('navigation').getByRole('link', { name: 'Giao dịch', exact: true }).click();
  const body=await (await response).json();await expect(page.locator('tbody tr')).toHaveCount(body.items.length);
  expect((await page.request.get('/api/v1/admin/users')).status()).toBe(403);
  await expect(page.locator('body')).not.toContainText('tdb1:');
});
