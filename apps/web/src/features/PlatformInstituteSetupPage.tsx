import {useEffect,useMemo,useRef,useState} from 'react';
import {Alert,Button,Card,CardContent,Chip,Divider,LinearProgress,MenuItem,Stack,TextField,Typography} from '@mui/material';
import {ArrowBackRounded,SaveRounded,PlayArrowRounded} from '@mui/icons-material';
import {useNavigate,useParams} from 'react-router-dom';
import {api} from '../services';
import {useAuth} from './auth/authStore';
import {createTenantRequestFence} from './tenantRequestFence.js';

const STEPS=[
 ['INSTITUTE_PROFILE','Institute Profile'],['ACADEMIC_STRUCTURE','Academic Structure'],
 ['PROGRAMS_EXAMS','Programs & Exams'],['SUBJECTS','Subjects'],['BATCHES','Batches'],
 ['FACULTY','Faculty'],['FEE_PLANS','Fee Plans'],['DATA_IMPORT','Data Import'],
 ['REVIEW_GO_LIVE','Review & Go Live']
] as const;
const STEP_KEYS=new Set<string>(STEPS.map(([key])=>key));
const emptyForm={instituteName:'',slug:'',instituteType:'OTHER',timezone:'Asia/Kolkata',logoUrl:'',primaryColor:'',secondaryColor:'',contactEmail:'',contactPhone:'',address:'',notes:''};

function completedList(value:any):string[]{
 let parsed=value;
 if(typeof value==='string'){try{parsed=JSON.parse(value)}catch{return []}}
 if(!Array.isArray(parsed))return [];
 return [...new Set(parsed.filter((item):item is string=>typeof item==='string'&&STEP_KEYS.has(item)))];
}

export default function PlatformInstituteSetupPage(){
 const{id}=useParams(),nav=useNavigate();
 const canRead=Boolean(useAuth(s=>s.session?.permissions?.includes('platform.institutes.read')));
 const canManage=Boolean(useAuth(s=>s.session?.permissions?.includes('platform.institutes.manage')));
 const requestFence=useRef(createTenantRequestFence()),loadSequence=useRef(0),saveSequence=useRef(0);
 const[data,setData]=useState<any>(null),[loadedTenantId,setLoadedTenantId]=useState<string|null>(null);
 const[form,setForm]=useState<any>(emptyForm);
 const[status,setStatus]=useState('DRAFT'),[step,setStep]=useState('INSTITUTE_PROFILE'),[completed,setCompleted]=useState<string[]>([]);
 const[error,setError]=useState(''),[errorTenantId,setErrorTenantId]=useState<string|null>(null);
 const[loadingTenantId,setLoadingTenantId]=useState<string|null>(id??null),[saving,setSaving]=useState(false);

 async function load(targetId:string,token=requestFence.current.capture()){
  const sequence=++loadSequence.current;
  setLoadingTenantId(targetId);setError('');setErrorTenantId(null);
  try{
   const response=await api.get('/platform/institutes/'+targetId+'/setup');
   const payload=response?.data?.data??response?.data;
   if(!requestFence.current.isCurrent(token)||token.tenantId!==targetId||sequence!==loadSequence.current)return;
   if(!payload||typeof payload!=='object'||!payload.profile)throw new Error('Invalid institute setup response.');
   const profile=payload.profile;
   setData(payload);
   setForm({
    instituteName:profile.institute_name??'',slug:profile.slug??'',instituteType:profile.institute_type??'OTHER',
    timezone:profile.timezone??'Asia/Kolkata',logoUrl:profile.logo_url??'',primaryColor:profile.primary_color??'',
    secondaryColor:profile.secondary_color??'',contactEmail:profile.contact_email??'',
    contactPhone:profile.contact_phone??'',address:profile.address??'',notes:profile.notes??''
   });
   setStatus(profile.setup_status??'DRAFT');
   setStep(STEP_KEYS.has(profile.current_step)?profile.current_step:'INSTITUTE_PROFILE');
   setCompleted(completedList(profile.completed_steps));
   setLoadedTenantId(targetId);
  }catch(e:any){
   if(requestFence.current.isCurrent(token)&&token.tenantId===targetId&&sequence===loadSequence.current){
    setError(e?.response?.data?.message||e?.message||'Unable to load institute setup.');setErrorTenantId(targetId);
   }
  }finally{
   if(requestFence.current.isCurrent(token)&&token.tenantId===targetId&&sequence===loadSequence.current)setLoadingTenantId(null);
  }
 }

 useEffect(()=>{
  const token=requestFence.current.setTenant(id??null);
  loadSequence.current+=1;saveSequence.current+=1;
  setData(null);setLoadedTenantId(null);setForm(emptyForm);setStatus('DRAFT');setStep('INSTITUTE_PROFILE');setCompleted([]);
  setError('');setErrorTenantId(null);setSaving(false);setLoadingTenantId(id??null);
  if(id&&canRead)void load(id,token);else setLoadingTenantId(null);
  return ()=>{requestFence.current.invalidate();loadSequence.current+=1;saveSequence.current+=1};
 },[id,canRead]);

 const currentData=loadedTenantId===id?data:null;
 const currentError=errorTenantId===id?error:'';
 const currentLoading=loadingTenantId===id;
 const canEdit=Boolean(id&&currentData&&canManage&&!currentLoading&&!currentError&&!saving);
 const counts=currentData?.counts||{};
 const progress=useMemo(()=>Math.min(100,Math.round((completed.length/STEPS.length)*100)),[completed]);
 function update(key:string,value:string){setForm((current:any)=>({...current,[key]:value}))}

 async function saveProfile(){
  const targetId=id,token=requestFence.current.capture();
  if(!targetId||!canEdit||!requestFence.current.isCurrent(token)||token.tenantId!==targetId)return;
  const operation=++saveSequence.current;
  try{
   setSaving(true);setError('');setErrorTenantId(null);
   await api.put('/platform/institutes/'+targetId+'/setup/profile',form);
   if(!requestFence.current.isCurrent(token)||operation!==saveSequence.current)return;
   await load(targetId,token);
  }catch(e:any){
   if(requestFence.current.isCurrent(token)&&operation===saveSequence.current){
    setError(e?.response?.data?.message||'Unable to save institute profile.');setErrorTenantId(targetId);
   }
  }finally{if(requestFence.current.isCurrent(token)&&operation===saveSequence.current)setSaving(false)}
 }

 async function saveProgress(nextStatus=status,nextStep=step,nextCompleted=completed){
  const targetId=id,token=requestFence.current.capture();
  if(!targetId||!canEdit||!requestFence.current.isCurrent(token)||token.tenantId!==targetId)return;
  const operation=++saveSequence.current;
  try{
   setSaving(true);setError('');setErrorTenantId(null);
   await api.put('/platform/institutes/'+targetId+'/setup/progress',{currentStep:nextStep,status:nextStatus,completedSteps:JSON.stringify(nextCompleted),notes:form.notes||null});
   if(!requestFence.current.isCurrent(token)||operation!==saveSequence.current)return;
   await load(targetId,token);
  }catch(e:any){
   if(requestFence.current.isCurrent(token)&&operation===saveSequence.current){
    setError(e?.response?.data?.message||'Unable to update setup progress.');setErrorTenantId(targetId);
   }
  }finally{if(requestFence.current.isCurrent(token)&&operation===saveSequence.current)setSaving(false)}
 }

 async function saveAndComplete(){
  const nextCompleted=completed.includes(step)?completed:[...completed,step];
  const currentIndex=Math.max(0,STEPS.findIndex(item=>item[0]===step));
  const nextStep=STEPS[Math.min(currentIndex+1,STEPS.length-1)][0];
  await saveProgress(nextCompleted.length===STEPS.length?'READY_FOR_REVIEW':'CONFIGURING',nextStep,nextCompleted);
 }
 async function goLive(){
  const nextCompleted=completed.includes('REVIEW_GO_LIVE')?completed:[...completed,'REVIEW_GO_LIVE'];
  await saveProgress('GO_LIVE','REVIEW_GO_LIVE',nextCompleted);
 }

 if(!id)return <Alert severity="error">Institute id is missing.</Alert>;
 if(!canRead)return <Alert severity="error">You do not have permission to view platform institute setup.</Alert>;
 if(!currentData){
  if(!currentError)return <LinearProgress aria-label="Loading institute setup"/>;
  return <Stack spacing={2}>
   <Alert severity="error">{currentError}</Alert>
   <Button variant="outlined" onClick={()=>void load(id)}>Retry</Button>
   <Button onClick={()=>nav('/admin/institutes')} sx={{alignSelf:'flex-start'}}>Back to institutes</Button>
  </Stack>;
 }

 return <Stack spacing={2.5}>
  <Button startIcon={<ArrowBackRounded/>} onClick={()=>nav('/admin/institutes')} sx={{alignSelf:'flex-start'}}>Back to institutes</Button>
  {currentLoading&&<LinearProgress aria-label="Refreshing institute setup"/>}
  {currentError&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={()=>void load(id)}>Retry</Button>}>{currentError}</Alert>}
  {!canManage&&<Alert severity="info">Read-only platform setup view. You have permission to inspect this institute but not to change its setup.</Alert>}
  <Card variant="outlined" sx={{borderRadius:3}}><CardContent>
   <Stack direction={{xs:'column',md:'row'}} justifyContent="space-between" spacing={2}>
    <div><Typography sx={{fontSize:24,fontWeight:950}}>{form.instituteName||'Institute Setup'}</Typography><Typography sx={{color:'#64748b',fontSize:13}}>Platform onboarding workspace • {form.slug||'no-slug'}</Typography></div>
    <Stack direction="row" spacing={1} alignItems="center">
     <Chip label={status.replaceAll('_',' ')} color={status==='GO_LIVE'?'success':status==='READY_FOR_REVIEW'?'warning':'default'}/>
     <Chip label={progress+'% complete'} variant="outlined"/>
    </Stack>
   </Stack>
   <LinearProgress variant="determinate" value={progress} sx={{mt:2,height:8,borderRadius:4}}/>
  </CardContent></Card>
  <Card variant="outlined" sx={{borderRadius:3}}><CardContent>
   <Typography sx={{fontWeight:900,fontSize:17}}>Onboarding steps</Typography>
   <Stack direction="row" flexWrap="wrap" gap={1} sx={{mt:1.5}}>
    {STEPS.map(([key,label],index)=>{
     const done=completed.includes(key),active=step===key;
     return <Button key={key} size="small" variant={active?'contained':'outlined'} color={done?'success':'primary'} disabled={currentLoading} onClick={()=>setStep(key)} sx={{textTransform:'none'}}>{index+1}. {label}{done?' ✓':''}</Button>;
    })}
   </Stack>
  </CardContent></Card>
  {step==='INSTITUTE_PROFILE'?<Card variant="outlined" sx={{borderRadius:3}}><CardContent>
   <Typography sx={{fontWeight:900,fontSize:18}}>Institute profile</Typography>
   <Typography sx={{color:'#64748b',fontSize:13,mb:2}}>Configure the institute identity and contact information from the Projexa platform.</Typography>
   <Stack spacing={2}>
    <Stack direction={{xs:'column',md:'row'}} spacing={2}>
     <TextField label="Institute name" fullWidth disabled={!canEdit} value={form.instituteName} onChange={e=>update('instituteName',e.target.value)}/>
     <TextField label="Slug" fullWidth disabled={!canEdit} value={form.slug} onChange={e=>update('slug',e.target.value.toLowerCase())}/>
    </Stack>
    <Stack direction={{xs:'column',md:'row'}} spacing={2}>
     <TextField select label="Institute type" fullWidth disabled={!canEdit} value={form.instituteType} onChange={e=>update('instituteType',e.target.value)}>
      <MenuItem value="SCHOOL_COACHING">School Coaching</MenuItem><MenuItem value="COMPETITIVE_COACHING">Competitive Coaching</MenuItem><MenuItem value="MULTI_EXAM">Multi Exam</MenuItem><MenuItem value="HYBRID">Hybrid</MenuItem><MenuItem value="OTHER">Other</MenuItem>
     </TextField>
     <TextField label="Timezone" fullWidth disabled={!canEdit} value={form.timezone} onChange={e=>update('timezone',e.target.value)}/>
    </Stack>
    <Stack direction={{xs:'column',md:'row'}} spacing={2}>
     <TextField label="Contact email" fullWidth disabled={!canEdit} value={form.contactEmail} onChange={e=>update('contactEmail',e.target.value)}/>
     <TextField label="Contact phone" fullWidth disabled={!canEdit} value={form.contactPhone} onChange={e=>update('contactPhone',e.target.value)}/>
    </Stack>
    <TextField label="Address" fullWidth multiline minRows={2} disabled={!canEdit} value={form.address} onChange={e=>update('address',e.target.value)}/>
    <Stack direction={{xs:'column',md:'row'}} spacing={2}>
     <TextField label="Logo URL" fullWidth disabled={!canEdit} value={form.logoUrl} onChange={e=>update('logoUrl',e.target.value)}/>
     <TextField label="Primary color" fullWidth disabled={!canEdit} value={form.primaryColor} onChange={e=>update('primaryColor',e.target.value)}/>
     <TextField label="Secondary color" fullWidth disabled={!canEdit} value={form.secondaryColor} onChange={e=>update('secondaryColor',e.target.value)}/>
    </Stack>
    <TextField label="Internal setup notes" fullWidth multiline minRows={3} disabled={!canEdit} value={form.notes} onChange={e=>update('notes',e.target.value)}/>
    {canManage&&<Stack direction="row" spacing={1}>
     <Button variant="contained" startIcon={<SaveRounded/>} disabled={!canEdit} onClick={saveProfile}>Save profile</Button>
     <Button variant="outlined" disabled={!canEdit} onClick={saveAndComplete}>Save & complete step</Button>
    </Stack>}
   </Stack>
  </CardContent></Card>:<Card variant="outlined" sx={{borderRadius:3}}><CardContent>
   <Typography sx={{fontWeight:900,fontSize:18}}>{STEPS.find(item=>item[0]===step)?.[1]}</Typography>
   <Typography sx={{color:'#64748b',fontSize:13,mt:.5}}>This platform step is tracked centrally. The institute's operational configuration remains tenant-scoped and is completed through its corresponding module.</Typography>
   <Divider sx={{my:2}}/>
   <Stack direction="row" flexWrap="wrap" gap={1}>{Object.entries(counts).map(([key,value])=><Chip key={key} variant="outlined" label={key+' · '+value}/>)}</Stack>
   {canManage&&<Stack direction={{xs:'column',sm:'row'}} spacing={1} sx={{mt:2}}>
    <Button variant="contained" disabled={!canEdit} onClick={saveAndComplete}>Mark step complete & continue</Button>
    {step==='REVIEW_GO_LIVE'&&<Button variant="contained" color="success" startIcon={<PlayArrowRounded/>} disabled={!canEdit||status!=='READY_FOR_REVIEW'||completed.length<STEPS.length-1} onClick={goLive}>Go Live</Button>}
   </Stack>}
  </CardContent></Card>}
 </Stack>;
}
