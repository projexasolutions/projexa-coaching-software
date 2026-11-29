import {useEffect,useRef,useState} from 'react';
import {Alert,Box,Button,Card,CardContent,Chip,Dialog,DialogActions,DialogContent,DialogTitle,FormControl,InputLabel,MenuItem,Select,Stack,Table,TableBody,TableCell,TableHead,TableRow,TextField,Typography} from '@mui/material';
import {AddRounded,TrendingUpRounded} from '@mui/icons-material';
import {api} from '../services';

const stages=['ENQUIRY','COUNSELLING','DEMO','FOLLOW_UP','ADMITTED','LOST'];
const manualStages=stages.filter(s=>s!=='ADMITTED');
function unwrap(r:any){return r?.data?.data??r?.data??[]}
function err(e:any,f:string){return e?.response?.data?.message||e?.response?.data?.error?.message||f}

export default function AdmissionsPage(){
 const [leads,setLeads]=useState<any[]>([]),[funnel,setFunnel]=useState<any>(),[error,setError]=useState(''),[open,setOpen]=useState(false);
 const [search,setSearch]=useState(''),[stage,setStage]=useState('ALL'),[form,setForm]=useState<any>({name:'',phone:'',email:'',source:'',stage:'ENQUIRY',lostReason:''});
 const [loading,setLoading]=useState(false),[saving,setSaving]=useState(false),[movingId,setMovingId]=useState('');
 const [lostLeadId,setLostLeadId]=useState(''),[lostReason,setLostReason]=useState('');
 const requestRef=useRef(0);
 async function load(){
  const request=++requestRef.current;
  try{
   setLoading(true);setError('');
   const qs=new URLSearchParams();if(search.trim())qs.set('search',search.trim());if(stage!=='ALL')qs.set('stage',stage);
   const [l,f]=await Promise.all([api.get('/admissions/leads?'+qs),api.get('/admissions/funnel')]);
   if(request!==requestRef.current)return;
   setLeads(unwrap(l));setFunnel(unwrap(f));
  }catch(e:any){if(request===requestRef.current)setError(err(e,'Unable to load admissions CRM'))}
  finally{if(request===requestRef.current)setLoading(false)}
 }
 useEffect(()=>{const x=setTimeout(load,350);return()=>{clearTimeout(x);requestRef.current++}},[search,stage]);
 async function save(){
  if(saving)return;setSaving(true);setError('');
  try{await api.post('/admissions/leads',form);setOpen(false);setForm({name:'',phone:'',email:'',source:'',stage:'ENQUIRY',lostReason:''});await load()}
  catch(e:any){setError(err(e,'Unable to create lead'))}finally{setSaving(false)}
 }
 async function move(id:string,next:string,reason?:string){
  if(movingId)return;setMovingId(id);setError('');
  try{await api.post('/admissions/leads/'+id+'/stage',{stage:next,lostReason:reason||null});setLostLeadId('');setLostReason('');await load()}
  catch(e:any){setError(err(e,'Unable to move lead'))}finally{setMovingId('')}
 }
 return <Box>
  <Stack direction={{xs:'column',md:'row'}} spacing={2} sx={{mb:2,justifyContent:'space-between',alignItems:{md:'center'}}}><Typography sx={{fontSize:13,color:'#64748b'}}>Admissions CRM: lead search, stage tracking and admission funnel.</Typography><Button variant="contained" startIcon={<AddRounded/>} onClick={()=>setOpen(true)} disabled={saving} sx={{textTransform:'none'}}>Add lead</Button></Stack>
  {error&&<Alert severity="error" sx={{mb:2}} action={<Button color="inherit" size="small" onClick={load}>Retry</Button>}>{error}</Alert>}
  {funnel&&<><Stack direction="row" spacing={1} sx={{mb:2,alignItems:'center'}}><TrendingUpRounded color="primary"/><Typography sx={{fontWeight:900}}>Admission funnel</Typography></Stack><Box sx={{display:'grid',gridTemplateColumns:{xs:'repeat(2,1fr)',md:'repeat(6,1fr)'},gap:1.5,mb:2}}>{stages.map(s=><Card key={s} variant="outlined" sx={{borderRadius:3}}><CardContent><Typography sx={{fontSize:10,color:'#64748b'}}>{s.replace('_',' ')}</Typography><Typography sx={{fontSize:24,fontWeight:900}}>{(funnel.stages||[]).find((x:any)=>x.stage===s)?.count||0}</Typography></CardContent></Card>)}</Box></>}
  <Card variant="outlined" sx={{borderRadius:3}}><CardContent><Stack direction={{xs:'column',sm:'row'}} spacing={1.5} sx={{mb:2}}><TextField size="small" placeholder="Search name, phone or email" value={search} onChange={e=>setSearch(e.target.value)} sx={{minWidth:{sm:300}}}/><FormControl size="small" sx={{minWidth:180}}><InputLabel>Stage</InputLabel><Select label="Stage" value={stage} onChange={e=>setStage(e.target.value)}><MenuItem value="ALL">All stages</MenuItem>{stages.map(s=><MenuItem key={s} value={s}>{s}</MenuItem>)}</Select></FormControl></Stack>
   {loading&&<Alert severity="info" sx={{mb:1}}>Loading leads…</Alert>}
   {!loading&&!error&&!leads.length?<Typography sx={{py:5,textAlign:'center',color:'#64748b'}}>No leads found.</Typography>:!loading&&!error&&<Table size="small"><TableHead><TableRow><TableCell>Lead</TableCell><TableCell>Source</TableCell><TableCell>Stage</TableCell><TableCell>Next follow-up</TableCell><TableCell align="right">Move</TableCell></TableRow></TableHead><TableBody>{leads.map(l=><TableRow key={l.id} hover><TableCell><Typography sx={{fontWeight:800}}>{l.name}</Typography><Typography sx={{fontSize:11,color:'#64748b'}}>{l.phone||l.email||'No contact details'}</Typography></TableCell><TableCell>{l.source||'—'}</TableCell><TableCell><Chip size="small" label={l.stage}/></TableCell><TableCell>{l.next_follow_up?new Date(l.next_follow_up).toLocaleString():'—'}</TableCell><TableCell align="right">{l.stage==='ADMITTED'?<Typography color="text.secondary" variant="caption">Converted</Typography>:<Select size="small" value="" displayEmpty disabled={!!movingId} onChange={e=>{const next=e.target.value;if(next==='LOST'){setLostLeadId(l.id);setLostReason('')}else if(next)move(l.id,next)}} sx={{minWidth:140}}><MenuItem value="" disabled>Move stage</MenuItem>{manualStages.filter(s=>s!==l.stage).map(s=><MenuItem key={s} value={s}>{s}</MenuItem>)}</Select>}</TableCell></TableRow>)}</TableBody></Table>}
  </CardContent></Card>
  <Dialog open={open} onClose={()=>!saving&&setOpen(false)} fullWidth maxWidth="sm"><DialogTitle sx={{fontWeight:900}}>Add admission lead</DialogTitle><DialogContent><Stack spacing={2} sx={{pt:1}}><TextField label="Name" size="small" inputProps={{maxLength:100}} value={form.name} onChange={e=>setForm({...form,name:e.target.value})}/><TextField label="Phone" size="small" inputProps={{maxLength:30}} value={form.phone} onChange={e=>setForm({...form,phone:e.target.value})}/><TextField label="Email" size="small" inputProps={{maxLength:255}} value={form.email} onChange={e=>setForm({...form,email:e.target.value})}/><TextField label="Source" size="small" inputProps={{maxLength:100}} placeholder="Instagram, Referral, Walk-in..." value={form.source} onChange={e=>setForm({...form,source:e.target.value})}/>{error&&<Alert severity="error">{error}</Alert>}</Stack></DialogContent><DialogActions><Button onClick={()=>setOpen(false)} disabled={saving}>Cancel</Button><Button variant="contained" disabled={saving||!form.name.trim()} onClick={save}>{saving?'Creating…':'Create lead'}</Button></DialogActions></Dialog>
  <Dialog open={!!lostLeadId} onClose={()=>!movingId&&setLostLeadId('')} fullWidth maxWidth="sm"><DialogTitle>Mark lead as lost</DialogTitle><DialogContent><TextField fullWidth label="Reason" value={lostReason} inputProps={{maxLength:200}} onChange={e=>setLostReason(e.target.value)} sx={{mt:1}}/></DialogContent><DialogActions><Button onClick={()=>setLostLeadId('')} disabled={!!movingId}>Cancel</Button><Button variant="contained" color="error" disabled={!!movingId||!lostReason.trim()} onClick={()=>move(lostLeadId,'LOST',lostReason)}>{movingId?'Saving…':'Confirm'}</Button></DialogActions></Dialog>
 </Box>
}
