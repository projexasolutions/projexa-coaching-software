import {expect,test,type Page} from '@playwright/test';
const CORS_HEADERS={'access-control-allow-origin':'http://127.0.0.1:4173','access-control-allow-methods':'GET,POST,PUT,DELETE,OPTIONS','access-control-allow-headers':'authorization,content-type','access-control-max-age':'600'};
function platformSession(permissions:string[]=['platform.institutes.read','platform.institutes.manage']){
 return {accessToken:'platform-access',refreshToken:'platform-refresh',userId:'platform-user',tenantId:'platform',tenantName:'Projexa Platform',firstName:'Platform',lastName:'Admin',roles:['PLATFORM_ADMIN'],permissions};
}
async function seedPlatformAdmin(page:Page,permissions?:string[]){
 await page.goto('/login');const session=platformSession(permissions);
 await page.evaluate(value=>{
  localStorage.setItem('projexa-auth',JSON.stringify({state:{session:value},version:2}));
  localStorage.setItem('projexa_access_token',value.accessToken);localStorage.setItem('projexa_refresh_token',value.refreshToken);
 },session);
}
function setupPayload(id:string,status='CONFIGURING',completedSteps:string[]=[]){
 return {data:{profile:{tenant_id:id,institute_name:'Institute '+id,slug:id,institute_type:'SCHOOL_COACHING',setup_status:status,current_step:'INSTITUTE_PROFILE',completed_steps:JSON.stringify(completedSteps),timezone:'Asia/Kolkata',contact_email:'admin@'+id+'.test'},counts:{academicYears:1,classes:2,streams:0,subjects:4,programs:1,batches:2,teachers:3,classrooms:1,students:25}}};
}
test('platform read-only administrators can inspect setup but cannot edit or activate it',async({page})=>{
 const writes:string[]=[];
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  if(path==='/platform/institutes/tenant-readonly/setup'&&request.method()==='GET'){await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify(setupPayload('tenant-readonly'))});return;}
  if(request.method()!=='GET')writes.push(request.method()+' '+path);
  await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:null})});
 });
 await seedPlatformAdmin(page,['platform.institutes.read']);await page.goto('/admin/institutes/tenant-readonly');
 await expect(page.getByText('Institute tenant-readonly',{exact:true})).toBeVisible();
 await expect(page.getByText(/Read-only platform setup view/)).toBeVisible();
 await expect(page.getByLabel('Institute name')).toBeDisabled();
 await expect(page.getByRole('button',{name:'Save profile'})).toHaveCount(0);
 await expect(page.getByRole('button',{name:'Go Live',exact:true})).toHaveCount(0);
 expect(writes).toEqual([]);
});
test('failed platform setup load offers retry and never exposes premature write controls',async({page})=>{
 let failures=2;
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  if(path==='/platform/institutes/tenant-retry/setup'&&request.method()==='GET'){
   if(failures-->0){await route.fulfill({status:503,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({message:'Temporary platform setup outage'})});return;}
   await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify(setupPayload('tenant-retry'))});return;
  }
  await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:null})});
 });
 await seedPlatformAdmin(page);await page.goto('/admin/institutes/tenant-retry');
 await expect(page.getByText('Temporary platform setup outage')).toBeVisible();
 await expect(page.getByRole('button',{name:'Save profile'})).toHaveCount(0);
 await page.getByRole('button',{name:'Retry'}).click();
 await expect(page.getByText('Institute tenant-retry',{exact:true})).toBeVisible();
 await expect(page.getByRole('button',{name:'Save profile'})).toBeEnabled();
});
test('a late response from the previous institute cannot overwrite the newly selected institute',async({page})=>{
 let releaseFirst=()=>{},markFirstStarted=()=>{};
 const firstStarted=new Promise<void>(resolve=>{markFirstStarted=resolve});
 const firstRelease=new Promise<void>(resolve=>{releaseFirst=resolve});
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  if(path==='/platform/institutes/tenant-a/setup'&&request.method()==='GET'){
   markFirstStarted();await firstRelease;await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify(setupPayload('tenant-a'))});return;
  }
  if(path==='/platform/institutes/tenant-b/setup'&&request.method()==='GET'){await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify(setupPayload('tenant-b'))});return;}
  await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:null})});
 });
 await seedPlatformAdmin(page);await page.goto('/admin/institutes/tenant-a');await firstStarted;
 await page.evaluate(()=>{window.history.pushState({},'', '/admin/institutes/tenant-b');window.dispatchEvent(new PopStateEvent('popstate'))});
 await expect(page.getByText('Institute tenant-b',{exact:true})).toBeVisible();
 releaseFirst();await expect(page.getByText('Institute tenant-a',{exact:true})).toHaveCount(0);
 await expect(page.getByLabel('Slug')).toHaveValue('tenant-b');
});
test('platform institute list shows an empty state and hides management controls for read-only admins',async({page})=>{
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  if(path==='/platform/institutes'&&request.method()==='GET'){await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:[]})});return;}
  await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:null})});
 });
 await seedPlatformAdmin(page,['platform.institutes.read']);await page.goto('/admin/institutes');
 await expect(page.getByText(/No institutes found/)).toBeVisible();
 await expect(page.getByRole('button',{name:'Add Institute'})).toHaveCount(0);
});
test('platform administrators without institute read permission do not request platform institute data',async({page})=>{
 const requests:string[]=[];
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  requests.push(request.method()+' '+path);
  await route.fulfill({status:403,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({message:'Forbidden'})});
 });
 await seedPlatformAdmin(page,[]);
 await page.goto('/admin/institutes');
 await expect(page.getByText(/You do not have permission to view platform institutes/)).toBeVisible();
 await page.goto('/admin/institutes/tenant-no-read');
 await expect(page.getByText(/You do not have permission to view platform institute setup/)).toBeVisible();
 expect(requests).toEqual([]);
});



test('platform Go Live stays disabled until the persisted setup status is READY_FOR_REVIEW',async({page})=>{
 const reviewSteps=['INSTITUTE_PROFILE','ACADEMIC_STRUCTURE','PROGRAMS_EXAMS','SUBJECTS','BATCHES','FACULTY','FEE_PLANS','DATA_IMPORT'];
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  if(path==='/platform/institutes/tenant-draft/setup'&&request.method()==='GET'){
   await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify(setupPayload('tenant-draft','DRAFT',reviewSteps))});return;
  }
  await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:null})});
 });
 await seedPlatformAdmin(page);await page.goto('/admin/institutes/tenant-draft');
 await expect(page.getByText('Institute tenant-draft',{exact:true})).toBeVisible();
 await page.getByRole('button',{name:'9. Review & Go Live',exact:true}).click();
 await expect(page.getByRole('button',{name:'Go Live',exact:true})).toBeDisabled();
});

test('platform Go Live becomes available only after READY_FOR_REVIEW and all preceding steps are complete',async({page})=>{
 const reviewSteps=['INSTITUTE_PROFILE','ACADEMIC_STRUCTURE','PROGRAMS_EXAMS','SUBJECTS','BATCHES','FACULTY','FEE_PLANS','DATA_IMPORT'];
 await page.route('http://localhost:8080/api/v1/**',async route=>{
  const request=route.request(),url=new URL(request.url()),path=url.pathname.slice('/api/v1'.length);
  if(request.method()==='OPTIONS'){await route.fulfill({status:204,headers:CORS_HEADERS});return;}
  if(path==='/platform/institutes/tenant-review/setup'&&request.method()==='GET'){
   await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify(setupPayload('tenant-review','READY_FOR_REVIEW',reviewSteps))});return;
  }
  await route.fulfill({status:200,headers:CORS_HEADERS,contentType:'application/json',body:JSON.stringify({data:null})});
 });
 await seedPlatformAdmin(page);await page.goto('/admin/institutes/tenant-review');
 await expect(page.getByText('Institute tenant-review',{exact:true})).toBeVisible();
 await page.getByRole('button',{name:'9. Review & Go Live',exact:true}).click();
 await expect(page.getByRole('button',{name:'Go Live',exact:true})).toBeEnabled();
});
