import {useEffect,useState} from 'react';
import {Accordion,AccordionDetails,AccordionSummary,Alert,Button,Card,CardContent,Chip,CircularProgress,Divider,MenuItem,Stack,TextField,Typography} from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import {api} from '../services';
import {useAuth} from './auth/authStore';

const parseComponents=(raw:any):any[]=>{
 try{const value=typeof raw==='string'?JSON.parse(raw):raw;return Array.isArray(value)?value:[]}catch{return []}
};
const variableIndexes=(text:string):number[]=>{
 const matches=text.match(/\\{\\{([1-9][0-9]{0,1})\\}\\}/g)||[];
 const values=matches.map((x:string)=>Number(x.slice(2,-2)));
 return Array.from(new Set<number>(values));
};
const slotsFor=(components:any[])=>{
 const slots:string[]=[];
 components.forEach((component:any)=>{
  const type=String(component?.type||'').toUpperCase();
  if((type==='BODY'||type==='HEADER')&&typeof component?.text==='string'){
   variableIndexes(component.text).forEach((n:number)=>slots.push(type+'_'+n));
  }
  if(type==='BUTTONS'&&Array.isArray(component?.buttons)){
   component.buttons.forEach((button:any,index:number)=>{
    if(String(button?.type||'').toUpperCase()==='URL'&&typeof button?.url==='string'){
     variableIndexes(button.url).forEach((n:number)=>slots.push('BUTTON_'+index+'_URL_'+n));
    }
   });
  }
 });
 return Array.from(new Set<string>(slots));
};
const previewText=(text:string,type:string)=>text.replace(/\\{\\{([1-9][0-9]{0,1})\\}\\}/g,(_match:string,n:string)=>'['+type+'_'+n+': Sample value '+n+']');

export default function WhatsAppTemplatesPanel(){
 const session=useAuth(x=>x.session);const access=Boolean(session?.permissions?.includes('whatsapp.templates.manage'));
 const [rows,setRows]=useState<any[]>([]);const [loading,setLoading]=useState(false);const [busy,setBusy]=useState(false);const [error,setError]=useState('');const [message,setMessage]=useState('');
 const [form,setForm]=useState<any>({templateName:'',language:'en',category:'UTILITY',expectedVariableCount:0});
 const load=async()=>{setLoading(true);setError('');try{const r=await api.get('/whatsapp/templates');const data=r?.data?.data??r?.data;setRows(Array.isArray(data)?data:[])}catch(x:any){setError(x?.response?.data?.message||'Unable to load templates')}finally{setLoading(false)}};
 useEffect(()=>{if(access)load()},[access]);
 if(!access)return null;
 const sync=async()=>{setBusy(true);setError('');setMessage('');try{const r=await api.post('/whatsapp/templates/sync');const data=r?.data?.data??r?.data;setMessage('Provider sync finished: '+(data?.synced??0)+' synchronized, '+(data?.skipped??0)+' skipped.');await load()}catch(x:any){setError(x?.response?.data?.message||'Unable to synchronize Meta templates')}finally{setBusy(false)}};
 const register=async()=>{setBusy(true);setError('');setMessage('');try{await api.post('/whatsapp/templates',{templateName:form.templateName,language:form.language,category:form.category,expectedVariableCount:Number(form.expectedVariableCount)});setMessage('Local template metadata registered. Provider approval remains pending until synchronized.');setForm({templateName:'',language:'en',category:'UTILITY',expectedVariableCount:0});await load()}catch(x:any){setError(x?.response?.data?.message||'Unable to register template')}finally{setBusy(false)}};
 return <Card variant="outlined"><CardContent><Stack spacing={2}>
  <Typography sx={{fontWeight:900,fontSize:20}}>WhatsApp Templates</Typography>
  <Alert severity="info">Provider synchronization is read-only. Unknown provider states and unverified local templates remain fail-closed; this panel does not send messages.</Alert>
  {error&&<Alert severity="error">{error}<Button size="small" onClick={load}>Retry</Button></Alert>}{message&&<Alert severity="success">{message}</Alert>}
  <Stack direction={{xs:'column',sm:'row'}} spacing={1}><Button variant="contained" disabled={busy||loading} onClick={sync}>{busy?'Syncing…':'Sync from Meta'}</Button><Button variant="outlined" disabled={busy||loading} onClick={load}>Reload</Button></Stack>
  {loading?<CircularProgress size={24}/>:rows.length===0?<Alert severity="info">No template metadata is registered yet.</Alert>:<Stack spacing={1}>{rows.map((r:any)=>{
   const components=parseComponents(r.components_json);const slots=slotsFor(components);
   return <Card key={r.id||r.template_name+'-'+r.template_language} variant="outlined"><CardContent><Stack spacing={1}>
    <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap"><Typography fontWeight={800}>{r.template_name}</Typography><Chip size="small" label={r.provider_status||'PENDING_SYNC'}/></Stack>
    <Typography variant="body2">{r.template_language} · {r.category} · {r.expected_variable_count} variable slots</Typography>
    <Typography variant="caption" color="text.secondary">Provider ID: {r.provider_template_id||'not synced'} · checked: {r.provider_status_checked_at||'not checked'}</Typography>{r.provider_status_reason&&<Typography variant="caption" color="text.secondary">{r.provider_status_reason}</Typography>}
    {components.length>0&&<Accordion disableGutters><AccordionSummary expandIcon={<ExpandMoreIcon/>}><Typography fontWeight={700}>Preview and variable slots</Typography></AccordionSummary><AccordionDetails><Stack spacing={1}>
      <Alert severity="warning">Preview only. Slot mapping is not persisted and no dispatch is available.</Alert>
      {slots.length===0&&<Typography variant="body2">This template has no supported dynamic slots.</Typography>}
      {slots.map((slot:string)=><Chip key={slot} size="small" variant="outlined" label={slot+' → Sample value'}/>)}
      <Divider/>
      {components.map((component:any,index:number)=><Stack key={index} spacing={0.5}>
       <Typography fontWeight={700}>{String(component.type||'COMPONENT').toUpperCase()}</Typography>
       {typeof component.text==='string'&&<Typography variant="body2">{previewText(component.text,String(component.type||'').toUpperCase())}</Typography>}
       {Array.isArray(component.buttons)&&component.buttons.map((button:any,bindex:number)=><Stack key={bindex} spacing={0.25}><Typography variant="body2">{button.text||button.type||'Button'}</Typography>{button.url&&<Typography variant="caption" sx={{overflowWrap:'anywhere'}}>{previewText(button.url,'BUTTON_'+bindex+'_URL')}</Typography>}</Stack>)}
      </Stack>)}
     </Stack></AccordionDetails></Accordion>}
   </Stack></CardContent></Card>;
  })}</Stack>}
  <Typography fontWeight={800}>Register metadata (optional)</Typography>
  <Stack direction={{xs:'column',md:'row'}} spacing={1}><TextField label="Template name" value={form.templateName} onChange={e=>setForm((x:any)=>({...x,templateName:e.target.value}))} fullWidth/><TextField label="Language" value={form.language} onChange={e=>setForm((x:any)=>({...x,language:e.target.value}))} fullWidth/><TextField select label="Category" value={form.category} onChange={e=>setForm((x:any)=>({...x,category:e.target.value}))} fullWidth><MenuItem value="UTILITY">UTILITY</MenuItem><MenuItem value="MARKETING">MARKETING</MenuItem><MenuItem value="AUTHENTICATION">AUTHENTICATION</MenuItem></TextField><TextField type="number" label="Variable slots" value={form.expectedVariableCount} onChange={e=>setForm((x:any)=>({...x,expectedVariableCount:e.target.value}))} inputProps={{min:0,max:20}} fullWidth/></Stack>
  <Button variant="outlined" disabled={busy||loading} onClick={register}>Register pending template</Button>
 </Stack></CardContent></Card>;
}
