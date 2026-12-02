import {useEffect,useState} from 'react';
import {Alert,Button,Card,CardContent,Chip,CircularProgress,Stack,Typography} from '@mui/material';
import {api} from '../services';
import {useAuth} from './auth/authStore';

const unwrap=(r:any)=>r?.data?.data??r?.data??[];
const cancellable=new Set(['PENDING_POLICY','QUEUED','RETRY_WAIT']);

export default function WhatsAppMessagesPanel(){
 const session=useAuth(x=>x.session);
 const access=Boolean(session?.permissions?.includes('whatsapp.messages.manage'));
 const [rows,setRows]=useState<any[]>([]);
 const [loading,setLoading]=useState(false);
 const [busyId,setBusyId]=useState<string|null>(null);
 const [error,setError]=useState('');
 const [message,setMessage]=useState('');

 async function load(){
  setLoading(true);setError('');
  try{const r=await api.get('/whatsapp/messages');setRows(unwrap(r));}
  catch(e:any){setRows([]);setError(e?.response?.data?.message||'Unable to load WhatsApp message history');}
  finally{setLoading(false);}
 }
 useEffect(()=>{if(access)void load();},[access]);
 if(!access)return null;

 async function cancel(id:string){
  if(busyId)return;
  setBusyId(id);setError('');setMessage('');
  try{
   const r=await api.post('/whatsapp/messages/'+id+'/cancel');
   const result=unwrap(r);
   if(result?.cancelled) setMessage('Message cancellation recorded.');
   else setMessage('Cancellation was not applied: '+String(result?.reason||result?.status||'message state changed'));
   await load();
  }catch(e:any){setError(e?.response?.data?.message||'Unable to cancel message');}
  finally{setBusyId(null);}
 }
 return <Card variant="outlined"><CardContent><Stack spacing={2}>
  <Typography sx={{fontWeight:900,fontSize:20}}>WhatsApp Message History</Typography>
  <Alert severity="info">Recipient numbers and template payloads are not shown. Processing messages cannot be cancelled safely once a provider request may be in flight.</Alert>
  {error&&<Alert severity="error">{error}<Button size="small" onClick={()=>void load()}>Retry</Button></Alert>}
  {message&&<Alert severity="info">{message}</Alert>}
  <Button variant="outlined" disabled={loading||!!busyId} onClick={()=>void load()}>Refresh</Button>
  {loading?<CircularProgress size={24}/>:!rows.length?<Alert severity="info">No WhatsApp messages recorded yet.</Alert>:<Stack spacing={1}>
   {rows.map((x:any)=><Card key={x.id} variant="outlined"><CardContent><Stack spacing={1}>
    <Stack direction="row" alignItems="center" justifyContent="space-between" gap={1} flexWrap="wrap">
     <Typography fontWeight={800}>{x.template_name||'Template message'}</Typography><Chip size="small" label={x.status||'UNKNOWN'}/>
    </Stack>
    <Typography variant="body2">{x.template_language||'—'} · Created {x.created_at||'—'}</Typography>
    {x.provider_delivery_status&&<Stack direction="row" alignItems="center" gap={1} flexWrap="wrap">
     <Chip size="small" color={x.provider_delivery_status==='READ'?'success':x.provider_delivery_status==='FAILED'?'warning':x.provider_delivery_status==='DELIVERED'?'info':'default'} label={'Delivery: '+x.provider_delivery_status}/>
     <Typography variant="caption" color="text.secondary">Updated {x.provider_delivery_status_at||'—'}</Typography>
    </Stack>}
    {x.next_attempt_at&&cancellable.has(String(x.status))&&<Typography variant="caption" color="text.secondary">Next attempt: {x.next_attempt_at}</Typography>}
    {x.provider_message_id&&<Typography variant="caption" color="text.secondary">Provider ID: {x.provider_message_id}</Typography>}
    {x.last_error&&<Typography variant="caption" color="text.secondary">Reason: {x.last_error}</Typography>}
    {cancellable.has(String(x.status))&&<Button size="small" color="warning" variant="outlined" disabled={busyId!==null} onClick={()=>void cancel(String(x.id))}>{busyId===String(x.id)?'Cancelling…':'Cancel queued message'}</Button>}
   </Stack></CardContent></Card>)}
  </Stack>}
 </Stack></CardContent></Card>;
}
