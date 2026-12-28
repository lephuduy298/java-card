// Live acceptance of normal backend + JavaFX + native JCIDE, without starting embedded servers.
const fs=require('node:fs');const path=require('node:path');const assert=require('node:assert/strict');
const root=path.resolve(__dirname,'..'),dir=path.join(root,'.local/normal-run');
const configuration=fs.readFileSync(path.join(root,'backend/src/main/resources/application.yml'),'utf8');
const username=configuration.match(/BOOTSTRAP_ADMIN_USERNAME:([^}]+)/)[1];
const password=configuration.match(/BOOTSTRAP_ADMIN_PASSWORD:([^}]+)/)[1];
const old=JSON.parse(fs.readFileSync(path.join(root,'.local/admin-encrypted-demo/state.json'),'utf8'));
const handle='ca0a2f4cd063c422f4a41e0855a6b622',reader='JCIDE transport_admin (isolated TCP)',terminal='LOCAL-COUNTER-01';
const output=path.join(dir,'acceptance.json');if(fs.existsSync(output))throw Error('Acceptance already recorded; do not repeat financial operations.');
const steps=[];function passed(value){steps.push(value);console.log('PASS '+value);fs.writeFileSync(path.join(dir,'acceptance-progress.json'),JSON.stringify({steps},null,2));}
class Actor{
 constructor(){this.cookies=new Map();this.csrf='';}
 async call(method,url,body,expected=200){
  const headers={'Content-Type':'application/json','Cookie':[...this.cookies].map(([k,v])=>k+'='+v).join('; ')};if(method!=='GET')headers['X-CSRF-TOKEN']=this.csrf;
  const response=await fetch('http://127.0.0.1:8080'+url,{method,headers,body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(65000)});
  for(const cookie of response.headers.getSetCookie()){const pair=cookie.split(';')[0],at=pair.indexOf('=');this.cookies.set(pair.slice(0,at),pair.slice(at+1));}
  const raw=await response.text();assert.equal(response.status,expected,method+' '+url+' '+raw);return raw?JSON.parse(raw):null;
 }
 async login(user,pass){this.csrf=(await this.call('GET','/api/v1/auth/csrf')).token;await this.call('POST','/api/v1/auth/login',{username:user,password:pass});this.csrf=(await this.call('GET','/api/v1/auth/csrf')).token;return this;}
}
async function action(admin,id,kind,pin,newPin){
 const grant=await admin.call('POST','/api/v1/bridge/action-grants',{requestId:id,terminalId:terminal,cardHandle:handle,action:{kind}});
 const response=await fetch('http://127.0.0.1:18768/bridge/card-action',{method:'POST',headers:{Origin:'http://127.0.0.1:4200','Content-Type':'application/json'},body:JSON.stringify({requestId:id,grant:grant.token,reader,cardHandle:handle,mode:kind==='READ_PASS'?'PREVIEW':'SUBMIT',pin,newPin}),signal:AbortSignal.timeout(65000)});
 const raw=await response.text();assert.equal(response.status,200,kind+': '+raw);return JSON.parse(raw);
}
(async()=>{
 const admin=await new Actor().login(username,password);assert.equal((await admin.call('GET','/api/v1/me')).username,'admin');passed('original admin username/password work on ordinary backend');
 const cards=await admin.call('GET','/api/v1/cards?q=TC2026000001');const card=cards.items.find(c=>c.cardHandle===handle);assert.ok(card);const report=await admin.call('GET','/api/v1/reports/summary');
 const issuance=await admin.call('POST','/api/v1/issuance-requests',{clientRequestId:crypto.randomUUID(),fullName:'Normal-run issuance permission check',birthDate:'2000-01-01',priorityCode:0,createAccount:false});
 await admin.call('POST','/api/v1/issuance-requests/'+issuance.clientRequestId+'/discard',{});passed('original admin can prepare and discard an unwritten issuance without overwriting the current card');
 const customer=await new Actor().login('demo_user',old.demoPassword);const other=await new Actor().login('demo_other',old.demoPassword);
 assert.equal((await customer.call('GET','/api/v1/customer/shop')).balance,140000);
 const credit={id:crypto.randomUUID(),amount:215000};assert.equal((await customer.call('POST','/api/v1/customer/top-ups',credit)).balanceAfter,355000);
 assert.equal((await customer.call('POST','/api/v1/customer/top-ups',credit)).balanceAfter,355000);
 await customer.call('POST','/api/v1/customer/top-ups',{...credit,amount:1},409);await other.call('POST','/api/v1/customer/top-ups',credit,409);
 const shop=await customer.call('GET','/api/v1/customer/shop'),product=shop.products[0];assert.equal(product.fee,200000);
 const purchase={id:crypto.randomUUID(),previewId:shop.previewId,scope:1,start:product.start,expectedFee:product.fee};assert.equal((await customer.call('POST','/api/v1/customer/pass-purchases',purchase)).balanceAfter,155000);
 await customer.call('GET','/api/v1/admin/users',undefined,403);passed('USER real native credit/pass; UUID replay/conflict, ownership and ADMIN denial; balance155000');
 let snapshot=(await admin.call('GET','/api/v1/cards/by-handle/'+handle+'/maintenance')).snapshot;
 const profile=crypto.randomUUID();await admin.call('POST','/api/v1/card-operations/counter',{id:profile,cardHandle:handle,kind:'PROFILE',expectedRevision:snapshot.revision,fullName:'Hồ sơ mã hóa đã sửa',birthDate:'2001-02-03',priorityCode:0});await action(admin,profile,'PROFILE');
 snapshot=(await admin.call('GET','/api/v1/cards/by-handle/'+handle+'/maintenance')).snapshot;assert.equal(snapshot.fullName,'Hồ sơ mã hóa đã sửa');assert.equal(snapshot.phoneNumber,'0912345678');
 const photo=crypto.randomUUID();await admin.call('POST','/api/v1/card-photo-requests/counter',{id:photo,cardHandle:handle,expectedRevision:snapshot.revision,photoBase64:'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII='});await action(admin,photo,'PHOTO');passed('original admin profile/photo writes through normal JavaFX bridge');
 await action(admin,crypto.randomUUID(),'PIN','654321','234567');await action(admin,crypto.randomUUID(),'RESET_PIN');await action(admin,crypto.randomUUID(),'PIN','111111','654321');
 const actual=await action(admin,crypto.randomUUID(),'READ_PASS');assert.equal(actual.balance,155000);passed('PIN change/reset/mandatory change and native wallet/pass readback; final PIN654321');
 const after=await admin.call('GET','/api/v1/reports/summary');assert.equal(after.topUpTotal,report.topUpTotal+215000);assert.equal(after.passFeeTotal,report.passFeeTotal+200000);assert.equal(after.tripFareTotal,report.tripFareTotal);passed('reports decode encrypted money and exactly match native operations');
 fs.writeFileSync(output,JSON.stringify({status:'PASS',time:new Date().toISOString(),backend:'http://127.0.0.1:8080',web:'http://127.0.0.1:4200',database:'transport_admin',mysqlPort:3306,dbUser:'root',username:'admin',bridge:'http://127.0.0.1:18768',nativePort:19225,handle,cardId:card.id,cardCode:card.cardCode,balance:155000,report:after,steps},null,2));
 console.log('PASS NORMAL RUN ACCEPTANCE: ordinary backend/JavaFX/web + original DB credentials/admin + encrypted existing native card.');
})().catch(error=>{console.error(error);process.exitCode=1;});
