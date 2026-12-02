import {useEffect,useRef,useState} from 'react';
import {Alert,Box,Button,Card,CardContent,Chip,CircularProgress,Dialog,DialogActions,DialogContent,DialogTitle,Grid,LinearProgress,MenuItem,Stack,TextField,Typography} from '@mui/material';
import {AddRounded,SettingsRounded} from '@mui/icons-material';
import {api} from '../services';
import {useAuth} from './auth/authStore';

const emptyForm={name:'',slug:'',instituteType:'OTHER',timezone:'Asia/Kolkata',contactEmail:'',contactPhone:''};

export default function PlatformInstitutesPage(){
 const canRead=Boolean(useAuth(s=>s.session?.permissions?.includes('platform.institutes.read')));
 const canManage=Boolean(useAuth(s=>s.session?.permissions?.includes('platform.institutes.manage')));
 const[rows,setRows]=useState<any[]>([]),[open,setOpen]=useState(false),[form,setForm]=useState<any>(emptyForm);
 const[error,setError]=useState(''),[loading,setLoading]=useState(true),[mutating,setMutating]=useState(false);
 const requestSequence=useRef(0),[busyInstituteId,setBusyInstituteId]=useState<string|null>(null);

 async function load(){
  const sequence=++requestSequence.current;
  setLoading(true);setError('');
  try{
   const response=await api.get('/platform/institutes');
   if(sequence!==requestSequence.current)return;
   setRows(response?.data?.data??response?.data??[]);
  }catch(e:any){
   if(sequence===requestSequence.current)setError(e?.response?.data?.message||'Unable to load platform institutes.');
  }finally{if(sequence===requestSequence.current)setLoading(false)}
 }
 useEffect(()=>{
  if(canRead)void load();else setLoading(false);
  return ()=>{requestSequence.current+=1};
 },[canRead]);

 const validName=Boolean(String(form.name||'').trim())&&String(form.name).trim().length<=150;
 const validSlug=/^[a-z0-9-]{2,100}$/.test(String(form.slug||'').trim().toLowerCase());

 async function create(){
  if(!canManage||!validName||!validSlug||mutating)return;
  setMutating(true);setError('');
  try{
   await api.post('/platform/institutes',{...form,name:String(form.name).trim(),slug:String(form.slug).trim().toLowerCase()});
   setOpen(false);setForm(emptyForm);await load();
  }catch(e:any){setError(e?.response?.data?.message||'Unable to create institute.')}
  finally{setMutating(false)}
 }
 async function setStatus(id:string,status:string){
  if(!canManage||mutating)return;
  setMutating(true);setBusyInstituteId(id);setError('');
  try{await api.put('/platform/institutes/'+id+'/status',{status});await load()}
  catch(e:any){setError(e?.response?.data?.message||'Unable to update institute.')}
  finally{setBusyInstituteId(null);setMutating(false)}
 }

 if(!canRead)return <Alert severity="error">You do not have permission to view platform institutes.</Alert>;

 return <Stack spacing={2.5}>
  {error&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={()=>void load()}>Retry</Button>}>{error}</Alert>}
  <Stack direction={{xs:'column',sm:'row'}} justifyContent="space-between" alignItems={{sm:'center'}}>
   <Box/>
   {canManage&&<Button variant="contained" startIcon={<AddRounded/>} onClick={()=>setOpen(true)}>Add Institute</Button>}
  </Stack>
  {loading&&<LinearProgress aria-label="Loading platform institutes"/>}
  {!loading&&rows.length===0&&!error&&<Alert severity="info">No institutes found. Create an institute to begin platform onboarding.</Alert>}
  <Grid container spacing={2}>
   {rows.map(row=><Grid item xs={12} md={6} lg={4} key={row.id}>
    <Card variant="outlined" sx={{height:'100%',borderRadius:3}}><CardContent>
     <Stack direction="row" justifyContent="space-between" alignItems="flex-start">
      <div><Typography sx={{fontWeight:900,fontSize:18}}>{row.name}</Typography><Typography sx={{fontSize:12,color:'#64748b'}}>{row.slug}</Typography></div>
      <Chip size="small" label={(row.setup_status||'DRAFT').replaceAll('_',' ')}/>
     </Stack>
     <Stack direction="row" spacing={2} sx={{mt:2}}>
      <Typography sx={{fontSize:12}}><b>{row.programs}</b> programs</Typography><Typography sx={{fontSize:12}}><b>{row.batches}</b> batches</Typography><Typography sx={{fontSize:12}}><b>{row.students}</b> students</Typography>
     </Stack>
     <Stack direction="row" spacing={1} sx={{mt:2}}>
      <Button size="small" variant="outlined" startIcon={<SettingsRounded/>} href={'/admin/institutes/'+row.id}>Open setup</Button>
      {canManage&&<Button size="small" disabled={mutating} onClick={()=>void setStatus(row.id,row.status==='ACTIVE'?'SUSPENDED':'ACTIVE')}>
       {mutating&&busyInstituteId===row.id?<CircularProgress size={14}/>:row.status==='ACTIVE'?'Suspend':'Activate'}
      </Button>}
     </Stack>
    </CardContent></Card>
   </Grid>)}
  </Grid>
  {canManage&&<Dialog open={open} onClose={()=>!mutating&&setOpen(false)} fullWidth maxWidth="sm">
   <DialogTitle sx={{fontWeight:900}}>Create institute</DialogTitle>
   <DialogContent><Stack spacing={2} sx={{pt:1}}>
    <TextField label="Institute name" fullWidth value={form.name} disabled={mutating} onChange={e=>setForm((current:any)=>({...current,name:e.target.value}))}/>
    <TextField label="Slug" fullWidth value={form.slug} disabled={mutating} onChange={e=>setForm((current:any)=>({...current,slug:e.target.value.toLowerCase()}))} helperText="2–100 lowercase letters, numbers and hyphens"/>
    <TextField select fullWidth label="Institute type" value={form.instituteType} disabled={mutating} onChange={e=>setForm((current:any)=>({...current,instituteType:e.target.value}))}>
     <MenuItem value="SCHOOL_COACHING">School Coaching</MenuItem><MenuItem value="COMPETITIVE_COACHING">Competitive Coaching</MenuItem><MenuItem value="MULTI_EXAM">Multi Exam</MenuItem><MenuItem value="HYBRID">Hybrid</MenuItem><MenuItem value="OTHER">Other</MenuItem>
    </TextField>
    <TextField label="Contact email" fullWidth value={form.contactEmail} disabled={mutating} onChange={e=>setForm((current:any)=>({...current,contactEmail:e.target.value}))}/>
    <TextField label="Contact phone" fullWidth value={form.contactPhone} disabled={mutating} onChange={e=>setForm((current:any)=>({...current,contactPhone:e.target.value}))}/>
   </Stack></DialogContent>
   <DialogActions><Button disabled={mutating} onClick={()=>setOpen(false)}>Cancel</Button><Button variant="contained" disabled={mutating||!validName||!validSlug} onClick={()=>void create()}>Create Institute</Button></DialogActions>
  </Dialog>}
 </Stack>;
}
