import {useEffect,useRef,useState} from 'react';
import {Alert,Button,Card,CardContent,Chip,Stack,Typography} from '@mui/material';
import {api} from '../services';
import {createNotificationsLoadStartState,createNotificationsLoadFailure} from './notificationsLoadState.js';
const unwrap=(r:any)=>r?.data?.data??r?.data??[];
export default function NotificationsPage(){
 const [n,setN]=useState<any[]>([]),[e,setE]=useState(''),[loading,setLoading]=useState(false),[busy,setBusy]=useState<string|null>(null);
 const seq=useRef(0);
 const load=async()=>{
  const current=++seq.current;const start=createNotificationsLoadStartState();setN(start.items);setLoading(start.loading);setE(start.error);
  try{const r=await api.get('/notifications');if(current===seq.current)setN(unwrap(r))}
  catch(x:any){if(current===seq.current){const failure=createNotificationsLoadFailure(x);setN(failure.items);setE(failure.error)}}
  finally{if(current===seq.current)setLoading(false)}
 };
 useEffect(()=>{load();return()=>{seq.current++}},[]);
 async function read(id:string){
  if(busy)return;setBusy(id);setE('');
  try{await api.post('/notifications/'+id+'/read');await load()}
  catch(x:any){setE(x?.response?.data?.message||'Unable to mark notification read')}
  finally{setBusy(null)}
 }
 const content=loading&&!n.length
  ? <Card variant="outlined"><CardContent><Typography color="text.secondary">Loading notifications…</Typography></CardContent></Card>
   : e&&!n.length
    ? <Card variant="outlined"><CardContent><Typography color="text.secondary">Notifications are unavailable. Retry to load them.</Typography></CardContent></Card>
    : n.length===0
    ? <Card variant="outlined"><CardContent><Typography color="text.secondary">No notifications.</Typography></CardContent></Card>
    : <Stack spacing={1.5}>{n.map((x:any)=><Card variant="outlined" key={x.id} onClick={()=>{if(!x.read_at&&!busy)read(x.id)}} sx={{cursor:x.read_at?'default':'pointer'}}>
      <CardContent><Stack direction="row" sx={{justifyContent:'space-between',gap:2}}>
        <div><Typography sx={{fontWeight:900}}>{x.title}</Typography><Typography sx={{fontSize:13,color:'#64748b'}}>{x.body}</Typography></div>
        {!x.read_at&&<Chip size="small" color="primary" label={busy===x.id?'Updating…':'Unread'}/>}
      </Stack></CardContent>
    </Card>)}</Stack>;
 return <Stack spacing={1.5}>{e&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={()=>load()}>Retry</Button>}>{e}</Alert>}{content}</Stack>;
}
