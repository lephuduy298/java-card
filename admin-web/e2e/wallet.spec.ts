import {test,expect,Page} from '@playwright/test';

const id='00000000-0000-0000-0000-000000000001';
const handle='a'.repeat(32);
const observedAt='2026-12-02T03:04:05Z';
const snapshot={counter:1,balance:1250000,observedAt};
const transactions=['SUCCESS','PENDING','UNKNOWN','REJECTED'].map((status,i)=>({
 id:'tx-'+i,cardHandle:handle,expectedCounter:i,balanceBefore:1000000,amount:250000,
 balanceAfter:status==='SUCCESS'?1250000:status==='REJECTED'?1000000:null,
 counter:status==='SUCCESS'||status==='REJECTED'?i+1:null,status,evidenceLevel:'TERMINAL_REPORTED',
 createdBy:'admin',terminalId:'TEST',createdAt:observedAt,confirmedAt:status==='SUCCESS'||status==='REJECTED'?observedAt:null
}));

async function open(page:Page,body:unknown,role='ADMIN',status=200){
 await page.route('**/api/v1/**',route=>{
  const path=new URL(route.request().url()).pathname.replace('/api/v1/customer/workspace/','/api/v1/');
  if(path.endsWith('/photo'))return route.fulfill({status:204});
  if(path.endsWith('/wallet'))return route.fulfill({status,json:body});
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:'admin',displayName:'Admin',enabled:true,roles:[role]}});
  if(path==='/api/v1/cards/'+id)return route.fulfill({json:{id,cardCode:'TEST-001',cardHandle:handle,clientRequestId:id,terminalId:'TEST',createdBy:'admin',fullName:'Nguyễn Văn Test',birthDate:'2000-01-01',priorityCode:0,status:'CONFIRMED',evidenceLevel:'TERMINAL_REPORTED',createdAt:observedAt,confirmedAt:observedAt}});
  return route.fulfill({json:{snapshot:null,operations:[]}});
 });
 await page.goto('/cards/'+id);
 await page.getByRole('tab',{name:'Lịch sử nạp tiền',exact:true}).click();
 return page.getByRole('region',{name:'Ví và lịch sử nạp tiền'});
}

test('snapshot remains the confirmed amount after repeated reads and retains every transaction status',async({page})=>{
 const wallet=await open(page,{snapshot,transactions});
 await expect(wallet.getByRole('definition').filter({hasText:'1.250.000 ₫'})).toBeVisible();
 await expect(wallet.getByText('02/12/2026 10:04:05',{exact:true}).first()).toBeVisible();
 await expect(wallet).toContainText('không phải số dư trực tiếp');
 await expect(wallet).toContainText('chưa có chữ ký thẻ');
 for(const label of ['Thành công','Đang chờ','Chưa rõ kết quả','Bị từ chối'])await expect(wallet.getByRole('cell',{name:label,exact:true})).toBeVisible();
 const unknown=wallet.getByRole('row').filter({has:page.getByRole('cell',{name:'Chưa rõ kết quả',exact:true})});
 await expect(unknown).not.toContainText('Thành công');
 await unknown.getByText('Xem thêm',{exact:true}).click();
 await expect(unknown.getByText('Chưa xác nhận',{exact:true})).toHaveCount(3);
 await expect(wallet.getByRole('cell',{name:'250.000 ₫',exact:true})).toHaveCount(4);
 for(let i=0;i<2;i++){
  await wallet.getByRole('button',{name:'Làm mới ví',exact:true}).click();
  await expect(wallet.getByRole('definition').filter({hasText:'1.250.000 ₫'})).toBeVisible();
 }
 await expect(wallet.getByRole('row')).toHaveCount(5);
 await expect(wallet.getByRole('button',{name:/^(Nạp tiền|SET_BALANCE)$/})).toHaveCount(0);
});

test('empty wallet does not invent a zero balance',async({page})=>{
 const wallet=await open(page,{snapshot:null,transactions:[]});
 await expect(wallet).toContainText('Chưa có snapshot ví đã xác nhận.');
 await expect(wallet).toContainText('Chưa có giao dịch nạp tiền.');
 await expect(wallet.getByText('0 ₫',{exact:true})).toHaveCount(0);
});

test('USER uses the shared history screen and respects masked wallet data',async({page})=>{
 const wallet=await open(page,{masked:true,snapshot,transactions},'USER');
 await expect(page).toHaveURL(new RegExp('/cards/'+id));
 await expect(wallet.getByRole('table')).toHaveCount(0);
 await expect(page.locator('main')).not.toContainText('1.250.000');
 await expect(page.locator('main')).not.toContainText('250.000');
});

test('failed refresh removes stale snapshot and allows retry',async({page})=>{
 const wallet=await open(page,{snapshot,transactions});
 await expect(wallet.getByRole('definition').filter({hasText:'1.250.000 ₫'})).toBeVisible();
 await page.route('**/api/v1/cards/by-handle/*/wallet',route=>route.fulfill({status:503,json:{}}));
 await wallet.getByRole('button',{name:'Làm mới ví',exact:true}).click();
 await expect(wallet.getByRole('alert')).toContainText('Chưa kết nối được máy chủ');
 await expect(wallet.getByRole('table')).toHaveCount(0);
 await expect(wallet).not.toContainText('1.250.000');
 await page.unroute('**/api/v1/cards/by-handle/*/wallet');
 await wallet.getByRole('button',{name:'Làm mới ví',exact:true}).click();
 await expect(wallet.getByRole('definition').filter({hasText:'1.250.000 ₫'})).toBeVisible();
});
