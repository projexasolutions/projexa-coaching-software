import {useEffect,useState} from 'react';
import {Alert,Button,Card,CardContent,Chip,Dialog,DialogActions,DialogContent,DialogTitle,Stack,TextField,Typography} from '@mui/material';
import {api} from '../services';
const unwrap=(r:any)=>r?.data?.data??r?.data??[];

export default function SupportPage(){
 const [tickets,setTickets]=useState<any[]>([]);
 const [open,setOpen]=useState(false),[subject,setSubject]=useState(''),[description,setDescription]=useState('');
 const [error,setError]=useState(''),[loading,setLoading]=useState(true),[creating,setCreating]=useState(false);
 const load=async()=>{setLoading(true);setError('');try{const r=await api.get('/support/tickets');setTickets(unwrap(r));}catch(e:any){setError(e?.response?.data?.message||'Unable to load tickets');}finally{setLoading(false);}};
 useEffect(()=>{void load();},[]);
 async function create(){
  if(creating)return;
  setCreating(true);setError('');
  try{await api.post('/support/tickets',{subject:subject.trim(),description:description.trim(),priority:'NORMAL'});setOpen(false);setSubject('');setDescription('');await load();}
  catch(e:any){setError(e?.response?.data?.message||'Unable to create ticket');}
  finally{setCreating(false);}
 }
 return <Stack spacing={2}>
  {error&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={()=>void load()}>Retry</Button>}>{error}</Alert>}
  <Stack direction="row" sx={{justifyContent:'space-between',alignItems:'center'}}><Typography sx={{fontWeight:900,fontSize:20}}>Support & Tickets</Typography><Button variant="contained" onClick={()=>setOpen(true)}>New Ticket</Button></Stack>
  {loading&&<Typography color="text.secondary">Loading tickets…</Typography>}
  {!loading&&!error&&tickets.map(x=><Card variant="outlined" key={x.id}><CardContent><Stack direction="row" sx={{justifyContent:'space-between',alignItems:'center',gap:2}}><div><Typography sx={{fontWeight:900}}>{x.subject}</Typography><Typography sx={{fontSize:12,color:'#64748b',whiteSpace:'pre-wrap'}}>{x.description}</Typography></div><Chip size="small" label={x.status}/></Stack></CardContent></Card>)}
  {!loading&&!error&&!tickets.length&&<Card variant="outlined"><CardContent><Typography color="text.secondary">No support tickets yet. Create a ticket to report an issue.</Typography></CardContent></Card>}
  <Dialog open={open} onClose={()=>!creating&&setOpen(false)} fullWidth maxWidth="sm"><DialogTitle>New support ticket</DialogTitle><DialogContent><Stack spacing={2} sx={{pt:1}}>
   <TextField label="Subject" value={subject} onChange={e=>setSubject(e.target.value)} fullWidth inputProps={{maxLength:200}} helperText={subject.length+'/200'}/>
   <TextField label="Description" value={description} onChange={e=>setDescription(e.target.value)} multiline minRows={4} fullWidth inputProps={{maxLength:5000}} helperText={description.length+'/5000'}/>
  </Stack></DialogContent><DialogActions><Button onClick={()=>setOpen(false)} disabled={creating}>Cancel</Button><Button variant="contained" onClick={create} disabled={creating||!subject.trim()||!description.trim()||subject.trim().length>200||description.trim().length>5000}>{creating?'Creating…':'Create'}</Button></DialogActions></Dialog>
 </Stack>;
}
