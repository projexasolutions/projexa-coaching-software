import {useEffect,useRef,useState} from 'react';
import {Alert,Button,Card,CardContent,Chip,Dialog,DialogActions,DialogContent,DialogTitle,Stack,TextField,Typography} from '@mui/material';
import {api} from '../services';
import {createSupportListStartState,createSupportListFailure,createSupportCreateFailure,createSupportRequestFence} from './supportLoadState.js';
const unwrap=(r:any)=>r?.data?.data??r?.data??[];

export default function SupportPage(){
 const [tickets,setTickets]=useState<any[]>([]);
 const [open,setOpen]=useState(false),[subject,setSubject]=useState(''),[description,setDescription]=useState('');
 const [listError,setListError]=useState(''),[createError,setCreateError]=useState(''),[loading,setLoading]=useState(true),[creating,setCreating]=useState(false);
 const listFence=useRef(createSupportRequestFence());
 const load=async()=>{
  const requestId=listFence.current.next();
  const start=createSupportListStartState();
  setTickets(start.items);setLoading(start.loading);setListError(start.error);
  try{const r=await api.get('/support/tickets');if(listFence.current.isCurrent(requestId))setTickets(unwrap(r));}
  catch(e:any){if(listFence.current.isCurrent(requestId)){const failure=createSupportListFailure(e);setTickets(failure.items);setListError(failure.error);}}
  finally{if(listFence.current.isCurrent(requestId))setLoading(false);}
 };
 useEffect(()=>{void load();return()=>listFence.current.invalidate();},[]);
 async function create(){
  if(creating)return;
  setCreating(true);setCreateError('');
  try{await api.post('/support/tickets',{subject:subject.trim(),description:description.trim(),priority:'NORMAL'});setOpen(false);setSubject('');setDescription('');setCreateError('');await load();}
  catch(e:any){setCreateError(createSupportCreateFailure(e));}
  finally{setCreating(false);}
 }
 return <Stack spacing={2}>
  {listError&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={()=>void load()}>Retry list</Button>}>{listError}</Alert>}
  <Stack direction="row" sx={{justifyContent:'space-between',alignItems:'center'}}><Typography sx={{fontWeight:900,fontSize:20}}>Support & Tickets</Typography><Button variant="contained" onClick={()=>{setCreateError('');setOpen(true);}}>New Ticket</Button></Stack>
  {loading&&<Typography color="text.secondary">Loading tickets…</Typography>}
  {!loading&&!listError&&tickets.map(x=><Card variant="outlined" key={x.id}><CardContent><Stack direction="row" sx={{justifyContent:'space-between',alignItems:'center',gap:2}}><div><Typography sx={{fontWeight:900}}>{x.subject}</Typography><Typography sx={{fontSize:12,color:'#64748b',whiteSpace:'pre-wrap'}}>{x.description}</Typography></div><Chip size="small" label={x.status}/></Stack></CardContent></Card>)}
  {!loading&&!listError&&!tickets.length&&<Card variant="outlined"><CardContent><Typography color="text.secondary">No support tickets yet. Create a ticket to report an issue.</Typography></CardContent></Card>}
  <Dialog open={open} onClose={()=>!creating&&setOpen(false)} fullWidth maxWidth="sm"><DialogTitle>New support ticket</DialogTitle><DialogContent><Stack spacing={2} sx={{pt:1}}>
   {createError&&<Alert severity="error">{createError}</Alert>}
   <TextField label="Subject" value={subject} onChange={e=>setSubject(e.target.value)} fullWidth inputProps={{maxLength:200}} helperText={subject.length+'/200'}/>
   <TextField label="Description" value={description} onChange={e=>setDescription(e.target.value)} multiline minRows={4} fullWidth inputProps={{maxLength:5000}} helperText={description.length+'/5000'}/>
  </Stack></DialogContent><DialogActions><Button onClick={()=>setOpen(false)} disabled={creating}>Cancel</Button><Button variant="contained" onClick={create} disabled={creating||!subject.trim()||!description.trim()||subject.trim().length>200||description.trim().length>5000}>{creating?'Creating…':'Create'}</Button></DialogActions></Dialog>
 </Stack>;
}
