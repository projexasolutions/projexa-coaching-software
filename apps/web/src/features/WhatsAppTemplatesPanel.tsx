import {useEffect,useRef,useState} from 'react';
import {Accordion,AccordionDetails,AccordionSummary,Alert,Button,Card,CardContent,Chip,CircularProgress,Divider,MenuItem,Stack,TextField,Typography} from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import {api} from '../services';
import {useAuth} from './auth/authStore';
import {parseMapping,slotsFor,previewText} from './whatsappTemplateSlots.js';
import {createTenantRequestFence} from './tenantRequestFence.js';

const parseComponents=(raw:any):any[]=>{
 try{const value=typeof raw==='string'?JSON.parse(raw):raw;return Array.isArray(value)?value:[]}catch{return []}
};

export default function WhatsAppTemplatesPanel(){
 const session=useAuth(x=>x.session);
 const tenantId=session?.tenantId??null;
 const access=Boolean(session?.permissions?.includes('whatsapp.templates.manage'));
 const tenantFence=useRef(createTenantRequestFence());
 const loadSequence=useRef(0);
 const [rows,setRows]=useState<any[]>([]);
 const [viewTenantId,setViewTenantId]=useState<string|null>(null);
 const [loading,setLoading]=useState(false);
 const [busy,setBusy]=useState(false);
 const [error,setError]=useState('');
 const [message,setMessage]=useState('');
 const [mappingDrafts,setMappingDrafts]=useState<Record<string,Record<string,string>>>({});
 const [form,setForm]=useState<any>({templateName:'',language:'en',category:'UTILITY',expectedVariableCount:0});

 const load=async(token=tenantFence.current.capture())=>{
  const requestId=++loadSequence.current;
  setLoading(true);setError('');
  try{
   const r=await api.get('/whatsapp/templates');
   const data=r?.data?.data??r?.data;
   const list=Array.isArray(data)?data:[];
   if(tenantFence.current.isCurrent(token)&&requestId===loadSequence.current){
    setRows(list);
    setMappingDrafts(Object.fromEntries(list.filter((row:any)=>row.id)
      .map((row:any)=>[String(row.id),parseMapping(row.variable_mapping_json)])));
   }
  }catch(x:any){
   if(tenantFence.current.isCurrent(token)&&requestId===loadSequence.current)
    setError(x?.response?.data?.message||'Unable to load templates');
  }finally{
   if(tenantFence.current.isCurrent(token)&&requestId===loadSequence.current)setLoading(false);
  }
 };

 useEffect(()=>{
  const token=tenantFence.current.setTenant(tenantId);
  setViewTenantId(tenantId);
  loadSequence.current+=1;
  setRows([]);setMappingDrafts({});setError('');setMessage('');setBusy(false);
  setLoading(Boolean(access&&tenantId));
  if(access&&tenantId)void load(token);
  else setLoading(false);
  return ()=>{tenantFence.current.invalidate();loadSequence.current+=1;};
 },[access,tenantId]);

 if(!access)return null;
 if(viewTenantId!==tenantId)return <Card variant="outlined"><CardContent><CircularProgress size={24}/></CardContent></Card>;

 const sync=async()=>{
  const token=tenantFence.current.capture();
  setBusy(true);setError('');setMessage('');
  try{
   const r=await api.post('/whatsapp/templates/sync');
   const data=r?.data?.data??r?.data;
   if(!tenantFence.current.isCurrent(token))return;
   setMessage('Provider sync finished: '+(data?.synced??0)+' synchronized, '+(data?.skipped??0)+' skipped.');
   await load(token);
  }catch(x:any){
   if(tenantFence.current.isCurrent(token))setError(x?.response?.data?.message||'Unable to synchronize Meta templates');
  }finally{
   if(tenantFence.current.isCurrent(token))setBusy(false);
  }
 };

 const register=async()=>{
  const token=tenantFence.current.capture();
  setBusy(true);setError('');setMessage('');
  try{
   await api.post('/whatsapp/templates',{
    templateName:form.templateName,language:form.language,category:form.category,
    expectedVariableCount:Number(form.expectedVariableCount)
   });
   if(!tenantFence.current.isCurrent(token))return;
   setMessage('Local template metadata registered. Provider approval remains pending until synchronized.');
   setForm({templateName:'',language:'en',category:'UTILITY',expectedVariableCount:0});
   await load(token);
  }catch(x:any){
   if(tenantFence.current.isCurrent(token))setError(x?.response?.data?.message||'Unable to register template');
  }finally{
   if(tenantFence.current.isCurrent(token))setBusy(false);
  }
 };

 const saveMapping=async(id:string,slots:string[])=>{
  const token=tenantFence.current.capture();
  const draft=mappingDrafts[id]||{};
  const mapping=Object.fromEntries(slots.filter((slot:string)=>draft[slot]?.trim())
    .map((slot:string)=>[slot,draft[slot].trim()]));
  setBusy(true);setError('');setMessage('');
  try{
   const r=await api.put('/whatsapp/templates/'+id+'/mapping',{variableMapping:mapping});
   const data=r?.data?.data??r?.data;
   if(!tenantFence.current.isCurrent(token))return;
   setMessage('Mapping saved: '+(data?.mappedCount??0)+' of '+slots.length+' slots. Sending remains disabled.');
   await load(token);
  }catch(x:any){
   if(tenantFence.current.isCurrent(token))setError(x?.response?.data?.message||'Unable to save component mapping');
  }finally{
   if(tenantFence.current.isCurrent(token))setBusy(false);
  }
 };

 return <Card variant="outlined"><CardContent><Stack spacing={2}>
  <Typography sx={{fontWeight:900,fontSize:20}}>WhatsApp Templates</Typography>
  <Alert severity="info">Provider synchronization is read-only. Logical variable mapping is saved per tenant template; this panel does not send messages.</Alert>
  {error&&<Alert severity="error">{error}<Button size="small" onClick={()=>void load()}>Retry</Button></Alert>}
  {message&&<Alert severity="success">{message}</Alert>}
  <Stack direction={{xs:'column',sm:'row'}} spacing={1}>
   <Button variant="contained" disabled={busy||loading} onClick={sync}>{busy?'Syncing…':'Sync from Meta'}</Button>
   <Button variant="outlined" disabled={busy||loading} onClick={()=>void load()}>Reload</Button>
  </Stack>
  {loading?<CircularProgress size={24}/>:rows.length===0?<Alert severity="info">No template metadata is registered yet.</Alert>:<Stack spacing={1}>{rows.map((r:any)=>{
   const components=parseComponents(r.components_json);
   const slots=slotsFor(components);
   const id=String(r.id||'');
   const draft=mappingDrafts[id]||parseMapping(r.variable_mapping_json);
   const mapped=slots.filter((slot:string)=>Boolean(draft[slot]?.trim())).length;
   return <Card key={r.id||r.template_name+'-'+r.template_language} variant="outlined"><CardContent><Stack spacing={1}>
    <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap"><Typography fontWeight={800}>{r.template_name}</Typography><Chip size="small" label={r.provider_status||'PENDING_SYNC'}/></Stack>
    <Typography variant="body2">{r.template_language} · {r.category} · {r.expected_variable_count} variable slots</Typography>
    <Stack direction="row" spacing={1} flexWrap="wrap">
     {r.provider_quality_score&&<Chip size="small" variant="outlined" label={"Quality "+r.provider_quality_score}/>} 
     {r.pending_category&&<Chip size="small" color="warning" variant="outlined" label={"Category change to "+r.pending_category+" scheduled"}/>} 
    </Stack>
    <Typography variant="caption" color="text.secondary">Provider ID: {r.provider_template_id||'not synced'} · checked: {r.provider_status_checked_at||'not checked'} · provider event: {r.provider_status_event_at||'not supplied'}</Typography>
    {r.provider_status_reason&&<Typography variant="caption" color="text.secondary">{r.provider_status_reason}</Typography>}
    {components.length>0&&<Accordion disableGutters><AccordionSummary expandIcon={<ExpandMoreIcon/>}><Typography fontWeight={700}>Preview and variable slots</Typography></AccordionSummary><AccordionDetails><Stack spacing={1}>
      <Alert severity="warning">Preview only. Mapping is not a dispatch configuration and sending remains disabled.</Alert>
      {slots.length===0&&<Typography variant="body2">This template has no supported dynamic slots.</Typography>}
      {slots.map((slot:string)=><TextField key={slot} size="small" label={slot+' logical key'} value={draft[slot]||''} placeholder="student_name" onChange={e=>setMappingDrafts((state:any)=>({...state,[id]:{...state[id], [slot]:e.target.value}}))}/>)}
      {slots.length>0&&<Stack direction="row" alignItems="center" justifyContent="space-between"><Typography variant="caption">{mapped} / {slots.length} mapped</Typography><Button size="small" variant="contained" disabled={busy||loading} onClick={()=>void saveMapping(id,slots)}>Save mapping</Button></Stack>}
      <Divider/>
      {components.map((component:any,index:number)=><Stack key={index} spacing={0.5}>
       <Typography fontWeight={700}>{String(component.type||'COMPONENT').toUpperCase()}</Typography>
       {typeof component.text==='string'&&<Typography variant="body2">{previewText(component.text,String(component.type||'').toUpperCase(),draft)}</Typography>}
       {Array.isArray(component.buttons)&&component.buttons.map((button:any,bindex:number)=><Stack key={bindex} spacing={0.25}><Typography variant="body2">{button.text||button.type||'Button'}</Typography>{button.url&&<Typography variant="caption" sx={{overflowWrap:'anywhere'}}>{previewText(button.url,'BUTTON_'+bindex+'_URL',draft)}</Typography>}</Stack>)}
      </Stack>)}
     </Stack></AccordionDetails></Accordion>}
   </Stack></CardContent></Card>;
  })}</Stack>}
  <Typography fontWeight={800}>Register metadata (optional)</Typography>
  <Stack direction={{xs:'column',md:'row'}} spacing={1}>
   <TextField label="Template name" value={form.templateName} onChange={e=>setForm((x:any)=>({...x,templateName:e.target.value}))} fullWidth/>
   <TextField label="Language" value={form.language} onChange={e=>setForm((x:any)=>({...x,language:e.target.value}))} fullWidth/>
   <TextField select label="Category" value={form.category} onChange={e=>setForm((x:any)=>({...x,category:e.target.value}))} fullWidth><MenuItem value="UTILITY">UTILITY</MenuItem><MenuItem value="MARKETING">MARKETING</MenuItem><MenuItem value="AUTHENTICATION">AUTHENTICATION</MenuItem></TextField>
   <TextField type="number" label="Variable slots" value={form.expectedVariableCount} onChange={e=>setForm((x:any)=>({...x,expectedVariableCount:e.target.value}))} inputProps={{min:0,max:20}} fullWidth/>
  </Stack>
  <Button variant="outlined" disabled={busy||loading} onClick={register}>Register pending template</Button>
 </Stack></CardContent></Card>;
}
