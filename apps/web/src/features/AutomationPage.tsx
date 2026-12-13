import {useEffect,useRef,useState} from 'react';
import {Alert,Box,Button,Card,CardContent,Chip,CircularProgress,Dialog,DialogActions,DialogContent,DialogTitle,MenuItem,Stack,TextField,Typography} from '@mui/material';
import {api} from '../services';
import {useAuth} from './auth/authStore';
import {createTenantRequestFence} from './tenantRequestFence.js';
const unwrap=(r:any)=>r?.data?.data??r?.data??[];

export default function AutomationPage(){
 const tenantId=useAuth(x=>x.session?.tenantId??null);
 const tenantFence=useRef(createTenantRequestFence());
 const loadSequence=useRef(0);
 const mutationSequence=useRef(0);
 const [viewTenantId,setViewTenantId]=useState<string|null>(null);
 const [rules,setRules]=useState<any[]>([]);
 const [open,setOpen]=useState(false),[name,setName]=useState(''),[event,setEvent]=useState('attendance.absent');
 const [recipientMode,setRecipientMode]=useState('PRIMARY_GUARDIAN_PHONE'),[recipientPath,setRecipientPath]=useState('contact.phone'),[studentIdPath,setStudentIdPath]=useState('studentId'),[templateName,setTemplateName]=useState('attendance_absent'),[language,setLanguage]=useState('en'),[parameterMappings,setParameterMappings]=useState('{"student_name":"student.name","session_date":"sessionDate"}');
 const [error,setError]=useState(''),[loading,setLoading]=useState(true),[creating,setCreating]=useState(false),[updatingId,setUpdatingId]=useState<string|null>(null);
 async function load(token=tenantFence.current.capture()){
  const requestId=++loadSequence.current;
  setLoading(true);setError('');
  try{
   const r=await api.get('/automations');
   if(tenantFence.current.isCurrent(token)&&requestId===loadSequence.current)setRules(unwrap(r));
  }catch(e:any){
   if(tenantFence.current.isCurrent(token)&&requestId===loadSequence.current){setRules([]);setError(e?.response?.data?.message||'Unable to load automations');}
  }finally{
   if(tenantFence.current.isCurrent(token)&&requestId===loadSequence.current)setLoading(false);
  }
 }
 useEffect(()=>{
  const token=tenantFence.current.setTenant(tenantId);
  setViewTenantId(tenantId);
  loadSequence.current+=1;mutationSequence.current+=1;
  setRules([]);setError('');setOpen(false);setCreating(false);setUpdatingId(null);
  setLoading(Boolean(tenantId));
  if(tenantId)void load(token);else setLoading(false);
  return ()=>{tenantFence.current.invalidate();loadSequence.current+=1;mutationSequence.current+=1;};
 },[tenantId]);
 async function create(){
  if(creating||!name.trim()||!event.trim())return;
  const token=tenantFence.current.capture(),mutationId=++mutationSequence.current;
  setCreating(true);setError('');
  try{
   const parameters=JSON.parse(parameterMappings);
   if(!parameters||Array.isArray(parameters)||typeof parameters!=='object')throw new Error('Parameter mappings must be a JSON object.');
   const config={recipientMode,recipientPath,studentIdPath,templateName,language,parameters};
   await api.post('/automations',{name:name.trim(),triggerEvent:event.trim(),cooldownSeconds:300,maxDepth:3,conditions:[],actions:[{type:'SEND_WHATSAPP_TEMPLATE',config:JSON.stringify(config)}]});
   if(!tenantFence.current.isCurrent(token)||mutationId!==mutationSequence.current)return;
   setOpen(false);setName('');await load(token);
  }
  catch(e:any){if(tenantFence.current.isCurrent(token)&&mutationId===mutationSequence.current)setError(e?.response?.data?.message||e?.message||'Unable to create automation');}
  finally{if(tenantFence.current.isCurrent(token)&&mutationId===mutationSequence.current)setCreating(false);}
 }
 async function toggle(x:any){
  if(updatingId)return;
  const token=tenantFence.current.capture(),mutationId=++mutationSequence.current;
  setUpdatingId(String(x.id));setError('');
  try{await api.post('/automations/'+x.id+'/activate',{},{params:{active:!x.active}});
   if(!tenantFence.current.isCurrent(token)||mutationId!==mutationSequence.current)return;
   await load(token);
  }catch(e:any){if(tenantFence.current.isCurrent(token)&&mutationId===mutationSequence.current)setError(e?.response?.data?.message||'Unable to update automation');}
  finally{if(tenantFence.current.isCurrent(token)&&mutationId===mutationSequence.current)setUpdatingId(null);}
 }
 if(viewTenantId!==tenantId)return <Stack spacing={2}><CircularProgress size={20}/></Stack>;
 return <Stack spacing={2}>
  {error&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={()=>void load()}>Retry</Button>}>{error}</Alert>}
  <Stack direction="row" sx={{justifyContent:'space-between',alignItems:'center',gap:2}}><Typography sx={{fontSize:20,fontWeight:900}}>Automation Center</Typography><Button variant="contained" onClick={()=>setOpen(true)} disabled={loading}>Create Rule</Button></Stack>
  {loading&&<Stack direction="row" alignItems="center" spacing={1}><CircularProgress size={20}/><Typography color="text.secondary">Loading automation rules…</Typography></Stack>}
  {!loading&&!error&&!rules.length&&<Card variant="outlined"><CardContent><Typography color="text.secondary">No automation rules yet. Create a rule to begin configuring automated workflows.</Typography></CardContent></Card>}
  {!loading&&!error&&rules.map(x=><Card variant="outlined" key={x.id}><CardContent><Stack direction="row" sx={{justifyContent:'space-between',alignItems:'center',gap:2}}><Box><Typography sx={{fontWeight:900}}>{x.name}</Typography><Typography sx={{fontSize:12,color:'#64748b'}}>{x.trigger_event}</Typography></Box><Button size="small" onClick={()=>void toggle(x)} disabled={!!updatingId}><Chip size="small" label={updatingId===String(x.id)?'UPDATING':x.active?'ACTIVE':'DRAFT'}/></Button></Stack></CardContent></Card>)}
  <Dialog open={open} onClose={()=>!creating&&setOpen(false)} fullWidth maxWidth="sm"><DialogTitle>Create WhatsApp automation rule</DialogTitle><DialogContent><Stack spacing={2} sx={{pt:1}}>
   <TextField label="Rule name" value={name} onChange={e=>setName(e.target.value)} fullWidth inputProps={{maxLength:100}} helperText={name.length+'/100'}/>
   <TextField label="Trigger event" value={event} onChange={e=>setEvent(e.target.value)} fullWidth inputProps={{maxLength:100}} helperText="Examples: attendance.absent, attendance.late, attendance.session.closed, finance.payment.confirmed, homework.assignment.assigned, homework.assignment.due_soon, results.published"/>
   <Alert severity="info">This rule queues an approved WhatsApp template. Sending is still controlled by the API worker gate and dispatch-time consent/template checks.</Alert>
   <TextField label="Recipient source" value={recipientMode} onChange={e=>setRecipientMode(e.target.value)} select fullWidth helperText="Student/guardian phone values must be E.164 (+country code). No country-code inference is applied.">
    <MenuItem value="PRIMARY_GUARDIAN_PHONE">Primary guardian phone (student events)</MenuItem>
    <MenuItem value="STUDENT_PHONE">Student phone</MenuItem>
    <MenuItem value="PAYLOAD_PATH">Phone from event payload</MenuItem>
   </TextField>
   {recipientMode==='PAYLOAD_PATH'
    ? <TextField label="Recipient payload path" value={recipientPath} onChange={e=>setRecipientPath(e.target.value)} fullWidth helperText="Example: contact.phone"/>
    : <TextField label="Student ID payload path" value={studentIdPath} onChange={e=>setStudentIdPath(e.target.value)} fullWidth helperText="Attendance, finance, homework and results events include studentId. Student must be active."/>}
   <TextField label="Template name" value={templateName} onChange={e=>setTemplateName(e.target.value)} fullWidth/>
   <TextField label="Template language" value={language} onChange={e=>setLanguage(e.target.value)} fullWidth/>
   <TextField label="Logical variable mapping (JSON)" value={parameterMappings} onChange={e=>setParameterMappings(e.target.value)} fullWidth multiline minRows={3} helperText='Attendance: {"student_name":"student.name","session_date":"sessionDate"}; homework.assignment.due_soon: {"student_name":"student.name","due_at":"dueAt"}; results.published: {"student_name":"student.name","exam_id":"examId"}'/>
  </Stack></DialogContent><DialogActions><Button onClick={()=>setOpen(false)} disabled={creating}>Cancel</Button><Button variant="contained" onClick={()=>void create()} disabled={creating||!name.trim()||!event.trim()}>{creating?'Creating…':'Create'}</Button></DialogActions></Dialog>
 </Stack>;
}
