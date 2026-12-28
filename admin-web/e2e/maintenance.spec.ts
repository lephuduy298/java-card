import {test,expect,Page} from '@playwright/test';
const id='10000000-0000-4000-8000-000000000001',handle='a'.repeat(32);
const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=','base64');
const instant='2026-12-22T03:00:00Z';
async function setup(page:Page){
 let snapshot={revision:2,fullName:'Tên đã xác nhận',birthDate:'2000-01-01',priorityCode:0,photoLength:0,observedAt:instant};
 const operations:any[]=[];const prepared:any[]=[];const grants:any[]=[];
 await page.route('**/api/v1/**',route=>{
  const r=route.request(),path=new URL(r.url()).pathname;
  if(path.endsWith('/me'))return route.fulfill({json:{id:1,username:'admin',displayName:'Admin',roles:['ADMIN'],enabled:true}});
  if(path.endsWith('/csrf'))return route.fulfill({json:{token:'csrf',headerName:'X-CSRF-TOKEN'}});
  if(path.endsWith('/photo'))return route.fulfill({contentType:'image/png',body:png});
  if(path==='/api/v1/cards/'+id)return route.fulfill({json:{id,cardCode:'TEST-001',cardHandle:handle,fullName:'Tên phát hành',birthDate:'2000-01-01',priorityCode:0,status:'CONFIRMED',createdBy:'admin',createdAt:instant,confirmedAt:instant}});
  if(path.startsWith('/api/v1/card-attempts/by-card/'))return route.fulfill({json:operations.filter(o=>o.status==='PENDING').map(o=>({id:o.id,type:'card-operations',terminalId:o.terminalId,kind:o.kind,writeStarted:!!o.writeStarted}))});
  if(path.startsWith('/api/v1/card-attempts/')&&path.endsWith('/discard')){const key=path.split('/')[5],o=operations.find(o=>o.id===key);if(o?.writeStarted)return route.fulfill({status:409,json:{code:'WRITE_OUTCOME_PENDING'}});if(o)o.status='FAILED';return route.fulfill({json:{id:key,status:'DISCARDED'}});}  if(path.endsWith('/maintenance'))return route.fulfill({json:{snapshot,operations}});
  if(path.endsWith('/management'))return route.fulfill({json:{status:'ACTIVE',version:1,reason:''}});
  if(path.endsWith('/action-grants')){const body=r.postDataJSON();expect(body.pin).toBeUndefined();grants.push(body);return route.fulfill({json:{token:'f'.repeat(64)}});}
  if(path==='/api/v1/card-operations/counter'||path==='/api/v1/card-photo-requests/counter'){
   const body=r.postDataJSON();expect(body.pin).toBeUndefined();expect(r.headers()['x-csrf-token']).toBe('csrf');prepared.push(body);
   const operation={...body,kind:path.endsWith('/card-photo-requests/counter')?'PHOTO':'PROFILE',status:'PENDING',createdBy:'admin',terminalId:null};
   operations.push(operation);return route.fulfill({json:operation});
  }
  return route.fulfill({json:{snapshot:null,transactions:[]}});
 });
 await page.route('http://127.0.0.1:18768/bridge/status',route=>route.fulfill({json:{terminalId:'COUNTER',busy:false,readers:['Reader']}}));
 await page.goto('/cards/'+id);const connected=page.waitForResponse(r=>r.url()==='http://127.0.0.1:18768/bridge/status');await page.getByRole('button',{name:'Chỉnh sửa thông tin',exact:true}).click();await connected;
 const panel=page.locator('app-card-maintenance');await expect(panel.getByLabel('Họ tên',{exact:true})).toBeEnabled();
 function confirm(requestId:string){const o=operations.find(o=>o.id===requestId);if(!o)throw new Error('Unknown operation');o.status='CONFIRMED';snapshot={...snapshot,revision:snapshot.revision+1,...(o.kind==='PROFILE'?{fullName:o.fullName,birthDate:o.birthDate,priorityCode:o.priorityCode}:{photoLength:123})};}
 return {panel,prepared,grants,operations,confirm};
}

test('one click updates the profile on the connected card and refreshes the current profile',async({page})=>{
 const s=await setup(page);let local:any;
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{local=route.request().postDataJSON();s.confirm(local.requestId);return route.fulfill({json:{id:local.requestId,status:'CONFIRMED',message:'Đã cập nhật thông tin lên thẻ.'}});});
 await expect(s.panel.getByRole('table')).toHaveCount(0);await expect(s.panel.getByRole('button',{name:/Tạo phiếu/})).toHaveCount(0);
 await s.panel.getByLabel('Họ tên',{exact:true}).fill('Nguyễn Minh Mới');await s.panel.getByLabel('Ngày sinh',{exact:true}).fill('2001-02-03');await s.panel.getByRole('combobox',{name:'Đối tượng',exact:true}).selectOption({label:'Sinh viên'});
 await s.panel.getByRole('button',{name:'Cập nhật thông tin',exact:true}).click();
 await expect(s.panel.getByRole('status')).toContainText('Đã cập nhật thông tin');await expect(page.getByRole('heading',{name:'Nguyễn Minh Mới',exact:true})).toBeVisible();
 expect(s.prepared).toHaveLength(1);expect(s.prepared[0]).toMatchObject({fullName:'Nguyễn Minh Mới',birthDate:'2001-02-03',priorityCode:2,expectedRevision:2});expect(local.pin).toBeUndefined();expect(local.newPin).toBeUndefined();expect(local.requestId).toBe(s.prepared[0].id);expect(s.grants[0].action.kind).toBe('PROFILE');
 await expect(s.panel.locator('input[type=password]')).toHaveCount(0);expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toContain('234567');
 await page.screenshot({path:'test-results/direct-maintenance-profile.png',fullPage:true});
});

test('photo update sends photo only for preparation and no customer PIN, then refreshes portrait',async({page})=>{
 const s=await setup(page);let local:any;let photoReads=0;page.on('request',r=>{if(new URL(r.url()).pathname.endsWith('/photo'))photoReads++;});
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{local=route.request().postDataJSON();s.confirm(local.requestId);return route.fulfill({json:{id:local.requestId,status:'CONFIRMED',message:'Đã cập nhật ảnh lên thẻ.'}});});
 await s.panel.getByLabel('Ảnh mới JPEG/PNG').setInputFiles({name:'photo.png',mimeType:'image/png',buffer:png});
 await expect(s.panel.getByAltText('Ảnh đề nghị ghi vào thẻ')).toBeVisible();await s.panel.getByRole('button',{name:'Cập nhật ảnh',exact:true}).click();
 await expect(s.panel.getByRole('status')).toContainText('Đã cập nhật ảnh');expect(s.prepared).toHaveLength(1);expect(s.prepared[0].photoBase64).toBe(png.toString('base64'));expect(local.photoBase64).toBeUndefined();expect(local.pin).toBeUndefined();expect(local.newPin).toBeUndefined();expect(s.grants[0].action.kind).toBe('PHOTO');await expect.poll(()=>photoReads).toBeGreaterThan(0);await expect(s.panel.getByAltText('Ảnh đề nghị ghi vào thẻ')).toHaveCount(0);
 expect(await page.evaluate(()=>Object.values(sessionStorage).join(' '))).not.toContain(png.toString('base64'));
});

test('lost local acknowledgement is reconciled automatically without preparing another update',async({page})=>{
 const s=await setup(page);const local:any[]=[];
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{const r=route.request().postDataJSON();local.push(r);if(local.length===1){const operation=s.operations.find(o=>o.id===r.requestId);operation.writeStarted=true;operation.terminalId='COUNTER';return route.fulfill({status:503,json:{message:'Mất phản hồi'}});}s.confirm(r.requestId);return route.fulfill({json:{id:r.requestId,status:'CONFIRMED',message:'Đã cập nhật thông tin lên thẻ.'}});});
 await s.panel.getByLabel('Họ tên',{exact:true}).fill('Tên cập nhật chưa xác nhận');await s.panel.getByRole('button',{name:'Cập nhật thông tin',exact:true}).click();await expect(page.getByRole('heading',{name:'Tên cập nhật chưa xác nhận',exact:true})).toBeVisible();await expect(s.panel.getByLabel('Họ tên',{exact:true})).toBeEnabled();await expect(s.panel.getByRole('button',{name:'Đối chiếu cập nhật',exact:true})).toHaveCount(0);
 expect(local).toHaveLength(2);expect(local[1].requestId).toBe(local[0].requestId);expect(local[1].mode).toBe('RECOVER');expect(local[1].pin).toBeUndefined();expect(s.prepared).toHaveLength(1);expect(await page.evaluate(()=>Object.keys(sessionStorage).filter(k=>k.startsWith('transport-maintenance:')))).toEqual([]);
});

test('prewrite failure closes the old update and allows changed details in a new request',async({page})=>{
 const s=await setup(page);const requests:any[]=[];
 await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{const r=route.request().postDataJSON();requests.push(r);if(requests.length===1)return route.fulfill({status:409,json:{message:'Chưa ghi thẻ',safeToSubmit:true}});s.confirm(r.requestId);return route.fulfill({json:{id:r.requestId,status:'CONFIRMED',message:'Đã cập nhật thông tin lên thẻ.'}});});
 await s.panel.getByLabel('Họ tên',{exact:true}).fill('Tên lần đầu');await s.panel.getByRole('button',{name:'Cập nhật thông tin',exact:true}).click();await expect(s.panel.getByRole('alert')).toContainText('Chưa ghi thẻ');await expect(s.panel.getByLabel('Họ tên',{exact:true})).toBeEnabled();expect(s.operations[0].status).toBe('FAILED');
 await s.panel.getByLabel('Họ tên',{exact:true}).fill('Tên đã sửa');await s.panel.getByRole('button',{name:'Cập nhật thông tin',exact:true}).click();await expect(s.panel.getByRole('status')).toContainText('Đã cập nhật');expect(requests[1].requestId).not.toBe(requests[0].requestId);expect(s.prepared).toHaveLength(2);expect(s.prepared[1].fullName).toBe('Tên đã sửa');
});

test('lost preparation response is discarded without writing and the form remains editable',async({page})=>{
 const s=await setup(page);let writes=0;page.on('request',r=>{if(r.url().endsWith('/bridge/card-action'))writes++;});
 await page.route('**/api/v1/card-operations/counter',route=>{const r=route.request().postDataJSON();s.prepared.push(r);s.operations.push({...r,status:'PENDING',createdBy:'admin',writeStarted:false});return route.fulfill({status:503,json:{message:'Mất phản hồi máy chủ'}});});
 await s.panel.getByLabel('Họ tên',{exact:true}).fill('Tên sau gián đoạn');await s.panel.getByRole('button',{name:'Cập nhật thông tin',exact:true}).click();await expect(s.panel.getByLabel('Họ tên',{exact:true})).toBeEnabled();await expect(s.panel.getByRole('button',{name:'Tiếp tục cập nhật',exact:true})).toHaveCount(0);await expect.poll(()=>s.operations[0]?.status).toBe('FAILED');expect(writes).toBe(0);
 await page.unroute('**/api/v1/card-operations/counter');await page.route('http://127.0.0.1:18768/bridge/card-action',route=>{const r=route.request().postDataJSON();s.confirm(r.requestId);return route.fulfill({json:{id:r.requestId,status:'CONFIRMED',message:'Đã cập nhật'}});});await s.panel.getByLabel('Họ tên',{exact:true}).fill('Tên mới');await s.panel.getByRole('button',{name:'Cập nhật thông tin',exact:true}).click();await expect(s.panel.getByRole('status')).toContainText('Đã cập nhật');expect(s.prepared[1].id).not.toBe(s.prepared[0].id);
});
test('direct update form stays compact on mobile',async({page})=>{
 const s=await setup(page);await page.setViewportSize({width:390,height:844});await expect(s.panel.getByLabel('Họ tên',{exact:true})).toBeVisible();expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();await page.screenshot({path:'test-results/direct-maintenance-mobile.png',fullPage:true});
});
