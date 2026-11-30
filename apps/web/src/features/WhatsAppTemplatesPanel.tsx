import {useEffect,useState} from 'react';
import {Alert,Button,Card,CardContent,Chip,CircularProgress,MenuItem,Stack,TextField,Typography} from '@mui/material';
import {api} from '../services';
import {useAuth} from './auth/authStore';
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
  {loading?<CircularProgress size={24}/>:rows.length===0?<Alert severity="info">No template metadata is registered yet.</Alert>:<Stack spacing={1}>{rows.map((r:any)=><Card key={r.id||r.template_name+'-'+r.template_language} variant="outlined"><CardContent><Stack spacing={0.5}><Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap"><Typography fontWeight={800}>{r.template_name}</Typography><Chip size="small" label={r.provider_status||'PENDING_SYNC'}/></Stack><Typography variant="body2">{r.template_language} · {r.category} · {r.expected_variable_count} variables</Typography><Typography variant="caption" color="text.secondary">Provider ID: {r.provider_template_id||'not synced'} · checked: {r.provider_status_checked_at||'not checked'}</Typography>{r.provider_status_reason&&<Typography variant="caption" color="text.secondary">{r.provider_status_reason}</Typography>}</Stack></CardContent></Card>)}</Stack>}
  <Typography fontWeight={800}>Register metadata (optional)</Typography>
  <Stack direction={{xs:'column',md:'row'}} spacing={1}><TextField label="Template name" value={form.templateName} onChange={e=>setForm((x:any)=>({...x,templateName:e.target.value}))} fullWidth/><TextField label="Language" value={form.language} onChange={e=>setForm((x:any)=>({...x,language:e.target.value}))} fullWidth/><TextField select label="Category" value={form.category} onChange={e=>setForm((x:any)=>({...x,category:e.target.value}))} fullWidth><MenuItem value="UTILITY">UTILITY</MenuItem><MenuItem value="MARKETING">MARKETING</MenuItem><MenuItem value="AUTHENTICATION">AUTHENTICATION</MenuItem></TextField><TextField type="number" label="Variables" value={form.expectedVariableCount} onChange={e=>setForm((x:any)=>({...x,expectedVariableCount:e.target.value}))} inputProps={{min:0,max:20}} fullWidth/></Stack>
  <Button variant="outlined" disabled={busy||loading} onClick={register}>Register pending template</Button>
 </Stack></CardContent></Card>;
}
