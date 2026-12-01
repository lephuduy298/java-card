import { test, expect, Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

function credentials(): {username:string; password:string} {
  if(process.env['E2E_USERNAME'] && process.env['E2E_PASSWORD'])
    return {username:process.env['E2E_USERNAME'], password:process.env['E2E_PASSWORD']};
  const state=JSON.parse(readFileSync(resolve('../.local/local-stack.json'),'utf8').replace(/^\uFEFF/,''));
  return {username:state.adminUsername,password:state.adminPassword};
}
async function login(page:Page) {
  const user=credentials();
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập', {exact:true}).fill(user.username);
  await page.getByLabel('Mật khẩu', {exact:true}).fill(user.password);
  await page.getByRole('button', {name:'Đăng nhập',exact:true}).click();
  await expect(page.getByRole('heading',{name:'Tổng quan hệ thống',exact:true})).toBeVisible();
}
test('guard, login, MySQL status, account list, reload and logout',async({page})=>{
  await page.goto('/users'); await expect(page).toHaveURL(/\/login$/);
  await page.screenshot({path:'test-results/login.png',fullPage:true});
  await login(page);
  const cookie=(await page.context().cookies()).find(c=>c.name==='TRANSPORT_SESSION');
  expect(cookie?.httpOnly).toBe(true); expect(cookie?.sameSite).toBe('Lax');
  await expect(page.getByText('Sẵn sàng',{exact:true}).first()).toBeVisible();
  await expect(page.getByText('MySQL · Schema 4',{exact:true})).toBeVisible();
  await page.screenshot({path:'test-results/overview.png',fullPage:true});
  await page.getByRole('link',{name:'Tài khoản',exact:false}).click();
  await expect(page.getByRole('heading',{name:'Tài khoản hệ thống'})).toBeVisible();
  await expect(page.getByRole('cell',{name:credentials().username,exact:true})).toBeVisible();
  await page.reload(); await expect(page.getByRole('heading',{name:'Tài khoản hệ thống'})).toBeVisible();
  await page.getByRole('button',{name:'Đăng xuất',exact:true}).click();
  await expect(page).toHaveURL(/\/login$/);
  const me=await page.request.get('/api/v1/me'); expect(me.status()).toBe(401);
});
test('wrong password has an error and clears the password field',async({page})=>{
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập',{exact:true}).fill(credentials().username);
  await page.getByLabel('Mật khẩu',{exact:true}).fill('incorrect-test-password');
  await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();
  await expect(page.getByRole('alert')).toContainText('Tên đăng nhập hoặc mật khẩu không đúng');
  await expect(page.getByLabel('Mật khẩu',{exact:true})).toHaveValue('');
});
test('backend failure has an explicit empty state; no invented metrics',async({page})=>{
  await page.route('**/api/v1/system/status', route=>route.abort());
  await login(page);
  await expect(page.getByRole('alert')).toContainText('Chưa kết nối được máy chủ');
  await expect(page.getByText('Chưa xác nhận',{exact:true})).toBeVisible();
});
test('mobile login and overview fit the viewport',async({page})=>{
  await page.setViewportSize({width:390,height:844});
  await login(page);
  await expect(page.getByRole('heading',{name:'Tổng quan hệ thống'})).toBeVisible();
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBe(true);
  await page.screenshot({path:'test-results/mobile.png',fullPage:true});
});
