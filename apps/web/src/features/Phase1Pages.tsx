// @ts-nocheck
import {useEffect,useMemo,useRef,useState} from 'react';
import {api} from '../services';
import {createRequestSequence} from './requestSequence.js';
import {Alert,Box,Button,Card,CardContent,Chip,Dialog,DialogActions,DialogContent,DialogTitle,Divider,IconButton,InputAdornment,MenuItem,Select,Stack,Table,TableBody,TableCell,TableHead,TableRow,TextField,Typography} from '@mui/material';
import {AddRounded,DeleteOutlineRounded,EditRounded,RefreshRounded,SearchRounded,PaymentsRounded,EventAvailableRounded,PeopleRounded,TrendingUpRounded} from '@mui/icons-material';

const unwrap=(r:any)=>r?.data?.data??r?.data;
const err=(e:any)=>{const status=e?.response?.status; const body=e?.response?.data; const message=body?.error?.message??body?.message??body?.error??(typeof body==='string'?body:''); return [(status ? 'HTTP '+status : ''),message].filter(Boolean).join(': ')||e?.message||'Request failed';};

function useList(endpoint:string,enabled=true){
 const [rows,setRows]=useState<any[]>([]),[loading,setLoading]=useState(enabled),[error,setError]=useState('');
 const requestSequence=useRef(createRequestSequence());
 const load=async()=>{
  if(!enabled)return;
  const sequence=requestSequence.current.begin();
  setLoading(true);setError('');
  try{
   const r=await api.get(endpoint);
   if(!requestSequence.current.isCurrent(sequence))return;
   const d=unwrap(r);setRows(Array.isArray(d)?d:(d?.data??[]));
  }catch(e){
   if(requestSequence.current.isCurrent(sequence))setError(err(e));
  }finally{
   if(requestSequence.current.isCurrent(sequence))setLoading(false);
  }
 };
 useEffect(()=>{
  if(enabled){setLoading(true);load();}
  else{requestSequence.current.invalidate();setLoading(false);setError('');}
  return ()=>{requestSequence.current.invalidate();};
 },[endpoint,enabled]);
 return {rows,loading,error,load,setRows};
}
function Busy({loading,error}:{loading:boolean;error:string}){if(loading)return <Typography sx={{color:'text.secondary',py:4,textAlign:'center'}}>Loading live data…</Typography>;if(error)return <Alert severity="error">{error}</Alert>;return null;}
function Stat({label,value,caption,icon:Icon,trend}:{label:string;value:any;caption?:string;icon:any;trend?:string}){
 return <Card sx={{height:'100%',position:'relative',overflow:'hidden'}}>
  <CardContent sx={{p:{xs:2,md:2.5}}}>
   <Stack direction="row" justifyContent="space-between" alignItems="flex-start">
    <Box sx={{width:38,height:38,borderRadius:2.2,bgcolor:'#e8f8f5',color:'#0f766e',display:'grid',placeItems:'center'}}><Icon sx={{fontSize:19}}/></Box>
    {trend&&<Chip size="small" label={trend} sx={{bgcolor:'#f0fdf4',color:'#15803d',fontSize:10}}/>}
   </Stack>
   <Typography sx={{fontSize:12,color:'#64748b',mt:2}}>{label}</Typography>
   <Typography sx={{fontSize:{xs:24,md:28},fontWeight:950,letterSpacing:-.8,mt:.25}}>{value}</Typography>
   {caption&&<Typography sx={{fontSize:11,color:'#94a3b8',mt:.35}}>{caption}</Typography>}
  </CardContent>
 </Card>
}

export function LiveDashboard(){
 const [data,setData]=useState<any>({}),[loading,setLoading]=useState(true),[error,setError]=useState('');
 const requestSequence=useRef(createRequestSequence());
 const load=async()=>{const sequence=requestSequence.current.begin();setLoading(true);try{const response=await api.get('/dashboard/summary');if(!requestSequence.current.isCurrent(sequence))return;setData(unwrap(response)||{});setError('')}catch(e){if(requestSequence.current.isCurrent(sequence))setError(err(e))}finally{if(requestSequence.current.isCurrent(sequence))setLoading(false)}};
 useEffect(()=>{load();return()=>{requestSequence.current.invalidate()}},[]);
 return <Stack spacing={2.5}>
  <Stack direction={{xs:'column',sm:'row'}} justifyContent="space-between" alignItems={{sm:'center'}} gap={1}>
   <Box><Typography sx={{fontSize:12,color:'#94a3b8',fontWeight:700}}>TODAY AT A GLANCE</Typography><Typography sx={{fontSize:13,color:'#64748b',mt:.25}}>Monitor the institute from one place.</Typography></Box>
   <Button variant="outlined" startIcon={<RefreshRounded/>} onClick={load} sx={{alignSelf:{xs:'stretch',sm:'auto'}}}>Refresh data</Button>
  </Stack>
  {loading?<Card><CardContent><Typography sx={{py:8,textAlign:'center',color:'#64748b'}}>Loading institute command center…</Typography></CardContent></Card>:error?<Alert severity="error" sx={{borderRadius:3}}>{error}</Alert>:<>
   <Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr 1fr',lg:'repeat(4,1fr)'},gap:1.75}}>
    <Stat label="Active Students" value={data.students??0} caption="Current tenant" icon={PeopleRounded} trend="LIVE"/>
    <Stat label="Today's Attendance" value={`${data.attendance??0}%`} caption={`${data.todaySessions??0} sessions today`} icon={EventAvailableRounded}/>
    <Stat label="Collected" value={money(data.collected)} caption="Across recorded invoices" icon={PaymentsRounded}/>
    <Stat label="Outstanding" value={money(data.outstanding)} caption={`${data.overdue??0} overdue invoices`} icon={TrendingUpRounded}/>
   </Box>
   <Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr',lg:'minmax(0,1.45fr) minmax(300px,.75fr)'},gap:1.75}}>
    <Card>
     <CardContent sx={{p:0}}>
      <Box sx={{px:{xs:2,md:2.5},py:2.25,borderBottom:'1px solid #edf1f5'}}>
       <Typography sx={{fontWeight:900,fontSize:15}}>Recent payments</Typography>
       <Typography sx={{fontSize:11.5,color:'#94a3b8',mt:.35}}>Latest activity from your payment ledger</Typography>
      </Box>
      <Box sx={{overflowX:'auto'}}>
       <Table size="small">
        <TableHead><TableRow><TableCell>Student</TableCell><TableCell>Invoice</TableCell><TableCell align="right">Amount</TableCell><TableCell>Status</TableCell></TableRow></TableHead>
        <TableBody>
         {(data.recentPayments||[]).map((p:any)=><TableRow hover key={p.id}>
          <TableCell><Typography sx={{fontWeight:750,fontSize:13}}>{p.first_name} {p.last_name||''}</Typography></TableCell>
          <TableCell sx={{color:'#64748b'}}>{p.invoice_number}</TableCell>
          <TableCell align="right"><Typography sx={{fontWeight:850}}>{money(p.amount)}</Typography></TableCell>
          <TableCell><Chip size="small" label="SUCCESS" color="success" variant="outlined"/></TableCell>
         </TableRow>)}
         {!(data.recentPayments||[]).length&&<TableRow><TableCell colSpan={4}><Typography sx={{py:4,textAlign:'center',color:'#94a3b8'}}>No payments recorded yet.</Typography></TableCell></TableRow>}
        </TableBody>
       </Table>
      </Box>
     </CardContent>
    </Card>
    <Card>
     <CardContent sx={{p:{xs:2,md:2.5}}}>
      <Typography sx={{fontWeight:900,fontSize:15}}>Institute health</Typography>
      <Typography sx={{fontSize:11.5,color:'#94a3b8',mt:.35,mb:2}}>Key operational indicators</Typography>
      <Stack spacing={1}>
       {[['Active batches',data.batches,'Batches currently running'],['Open alerts',data.alerts,'Needs attention'],['Overdue invoices',data.overdue,'Requires follow-up']].map(([a,b,c])=>
        <Box key={a as string} sx={{p:1.4,bgcolor:'#f8fafc',border:'1px solid #eef2f6',borderRadius:2.25}}>
         <Stack direction="row" justifyContent="space-between" alignItems="center"><Typography sx={{fontSize:12.5,fontWeight:700}}>{a as string}</Typography><Typography sx={{fontWeight:950,fontSize:17}}>{b as any}</Typography></Stack>
         <Typography sx={{fontSize:10.5,color:'#94a3b8',mt:.3}}>{c as string}</Typography>
        </Box>
       )}
      </Stack>
     </CardContent>
    </Card>
   </Box>
  </>}
 </Stack>
}

const money=(n:any)=>`₹${Number(n||0).toLocaleString('en-IN',{maximumFractionDigits:2})}`;

export function LiveStudentsPage(){
 const {rows,loading,error,load}=useList('/students/operational');
 const [q,setQ]=useState(''),[open,setOpen]=useState(false),[edit,setEdit]=useState<any>(null),[enroll,setEnroll]=useState<any>(null),[importOpen,setImportOpen]=useState(false),[archiveError,setArchiveError]=useState('');
 const filtered=useMemo(()=>rows.filter(r=>JSON.stringify(r).toLowerCase().includes(q.toLowerCase())),[rows,q]);
 const archive=async(r:any)=>{
  if(!confirm('Archive this student?'))return;
  setArchiveError('');
  try{await api.delete(`/students/${r.id}`);await load()}
  catch(e){setArchiveError(err(e))}
 };
 return <Stack spacing={2.5}>
  <Stack direction={{xs:'column',sm:'row'}} gap={1.5}>
   <TextField size="small" fullWidth placeholder="Search name, admission number, phone…" value={q} onChange={e=>setQ(e.target.value)} slotProps={{input:{startAdornment:<InputAdornment position="start"><SearchRounded fontSize="small"/></InputAdornment>}}}/>
   <Button variant="outlined" startIcon={<RefreshRounded/>} onClick={load}>Refresh</Button>
   <Button variant="outlined" onClick={()=>setImportOpen(true)}>Import CSV</Button>
   <Button variant="contained" startIcon={<AddRounded/>} onClick={()=>{setEdit(null);setOpen(true)}}>Add student</Button>
  </Stack>
  {archiveError&&<Alert severity="error">{archiveError}</Alert>}
  <Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent sx={{p:0,overflow:'auto'}}>
   <Busy loading={loading} error={error}/>
   {!loading&&!error&&<Table>
    <TableHead><TableRow>{['Admission','Student','Class / Batch','Phone','Email','Status',''].map(x=><TableCell key={x} sx={{fontWeight:900,fontSize:11}}>{x}</TableCell>)}</TableRow></TableHead>
    <TableBody>
     {filtered.map((r:any)=>(
      <TableRow hover key={r.id}>
       <TableCell><Typography sx={{fontWeight:750}}>{r.admissionNumber??r.admission_number??'—'}</Typography></TableCell>
       <TableCell><Typography sx={{fontWeight:800}}>{r.firstName??r.first_name??''} {r.lastName??r.last_name??''}</Typography></TableCell>
       <TableCell>{(r.className??r.class_name)?(r.className??r.class_name)+' • '+(r.batchName??r.batch_name??'No batch'):'Not enrolled'}</TableCell>
       <TableCell>{r.phone||'—'}</TableCell>
       <TableCell>{r.email||'—'}</TableCell>
       <TableCell><Chip size="small" label={r.status??'ACTIVE'} color={(r.status??'ACTIVE')==='ACTIVE'?'success':'default'} variant="outlined"/></TableCell>
       <TableCell align="right">
        <Button size="small" disabled={String(r.status??'ACTIVE').toUpperCase()!=='ACTIVE'} onClick={()=>setEnroll(r)}>Enroll</Button>
        <IconButton onClick={()=>{setEdit(r);setOpen(true)}}><EditRounded/></IconButton>
        <IconButton color="error" onClick={()=>archive(r)}><DeleteOutlineRounded/></IconButton>
       </TableCell>
      </TableRow>
     ))}
     {!filtered.length&&<TableRow><TableCell colSpan={7}><Typography sx={{py:4,textAlign:'center',color:'text.secondary'}}>{q?'No students match your search.':'No students yet. Add a student or import a CSV.'}</Typography></TableCell></TableRow>}
    </TableBody>
   </Table>}
  </CardContent></Card>
  <StudentDialog open={open} initial={edit} onClose={()=>setOpen(false)} onSaved={()=>{setOpen(false);load()}}/>
  <StudentImportDialog open={importOpen} onClose={()=>setImportOpen(false)} onImported={()=>{setImportOpen(false);load()}}/>
  <EnrollmentDialog open={!!enroll} student={enroll} onClose={()=>setEnroll(null)} onSaved={()=>{setEnroll(null);load()}}/>
 </Stack>
}

function StudentDialog({open,initial,onClose,onSaved}:{open:boolean;initial:any;onClose:()=>void;onSaved:()=>void}){
 const [form,setForm]=useState<any>({admissionNumber:'',firstName:'',lastName:'',phone:'',email:'',dateOfBirth:'',gender:'',address:'',status:'ACTIVE'});const [saving,setSaving]=useState(false);const [error,setError]=useState('');
 useEffect(()=>{
  if(initial){
    setForm({
      admissionNumber: initial.admissionNumber ?? initial.admission_number ?? '',
      firstName: initial.firstName ?? initial.first_name ?? '',
      lastName: initial.lastName ?? initial.last_name ?? '',
      phone: initial.phone ?? '',
      email: initial.email ?? '',
      dateOfBirth: initial.dateOfBirth ?? initial.date_of_birth ?? '',
      gender: initial.gender ?? '',
      address: initial.address ?? '',
      status: initial.status ?? 'ACTIVE'
    });
  }else{
    setForm({admissionNumber:'',firstName:'',lastName:'',phone:'',email:'',dateOfBirth:'',gender:'',address:'',status:'ACTIVE'});
  }
  setError('')
},[initial,open]);
 const save=async()=>{
  setSaving(true);setError('');
  try{
    const payload={
      admissionNumber:String(form.admissionNumber??'').trim(),
      firstName:String(form.firstName??'').trim(),
      lastName:String(form.lastName??'').trim()||null,
      phone:String(form.phone??'').trim()||null,
      email:String(form.email??'').trim()||null,
      dateOfBirth:form.dateOfBirth||null,
      gender:String(form.gender??'').trim()||null,
      address:String(form.address??'').trim()||null,
      status:form.status||'ACTIVE'
    };
    if(!payload.admissionNumber||!payload.firstName){setError('Admission number and first name are required.');return;}
    if(initial) await api.put(`/students/${initial.id}`,payload); else await api.post('/students',payload);
    onSaved();
  }catch(e){setError(err(e))}finally{setSaving(false)}
};const f=(k:string)=>(e:any)=>setForm((x:any)=>({...x,[k]:e.target.value}));
 return <Dialog open={open} onClose={onClose} fullWidth maxWidth="md"><DialogTitle>{initial?'Edit student':'Add student'}</DialogTitle><DialogContent><Stack spacing={2} mt={1}>{error&&<Alert severity="error">{error}</Alert>}<Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr',sm:'1fr 1fr'},gap:2}}>{[['admissionNumber','Admission number'],['firstName','First name'],['lastName','Last name'],['phone','Phone'],['email','Email'],['dateOfBirth','Date of birth'],['gender','Gender'],['address','Address']].map(([k,l])=><TextField key={k} label={l} value={form[k]||''} onChange={f(k)} type={k==='dateOfBirth'?'date':'text'} slotProps={k==='dateOfBirth'?{inputLabel:{shrink:true}}:undefined}/>)}</Box><Select value={form.status} onChange={f('status')}><MenuItem value="ACTIVE">Active</MenuItem><MenuItem value="INACTIVE">Inactive</MenuItem><MenuItem value="WITHDRAWN">Withdrawn</MenuItem><MenuItem value="TRANSFERRED">Transferred</MenuItem><MenuItem value="ALUMNI">Alumni</MenuItem></Select></Stack></DialogContent><DialogActions><Button onClick={onClose}>Cancel</Button><Button variant="contained" onClick={save} disabled={saving}>{saving?'Saving…':'Save student'}</Button></DialogActions></Dialog>
}

function EnrollmentDialog({open,student,onClose,onSaved}:{open:boolean;student:any;onClose:()=>void;onSaved:()=>void}){
 const {rows:years,loading:yearsLoading,error:yearsError,load:loadYears}=useList('/academic-years',open);
 const {rows:classes,loading:classesLoading,error:classesError,load:loadClasses}=useList('/classes',open);
 const {rows:streams,loading:streamsLoading,error:streamsError,load:loadStreams}=useList('/streams',open);
 const {rows:batches,loading:batchesLoading,error:batchesError,load:loadBatches}=useList('/batches',open);
 const {rows:programs,loading:programsLoading,error:programsError,load:loadPrograms}=useList('/programs',open);
 const [f,setF]=useState<any>({academicYearId:'',classId:'',streamId:'',batchId:'',programId:''});
 const [error,setError]=useState('');
 const [saving,setSaving]=useState(false);
 const optionLoading=yearsLoading||classesLoading||streamsLoading||batchesLoading||programsLoading;
 const optionErrors=[yearsError,classesError,streamsError,batchesError,programsError].filter(Boolean);
 const activeYears=useMemo(()=>years.filter((x:any)=>String(x.status||'ACTIVE').toUpperCase()==='ACTIVE'),[years]);
 const activeClasses=useMemo(()=>classes.filter((x:any)=>x.active!==false),[classes]);
 const activeStreams=useMemo(()=>streams.filter((x:any)=>x.active!==false),[streams]);
 const activePrograms=useMemo(()=>programs.filter((x:any)=>x.active!==false),[programs]);
 const eligibleBatches=useMemo(()=>batches.filter((b:any)=>{
   if(String(b.status||'ACTIVE').toUpperCase()!=='ACTIVE')return false;
   const yearId=b.academicYearId??b.academic_year_id;
   const classId=b.classId??b.class_id;
   const streamId=b.streamId??b.stream_id??null;
   return !!f.academicYearId&&!!f.classId&&yearId===f.academicYearId&&classId===f.classId&&(f.streamId?streamId===f.streamId:streamId===null);
 }),[batches,f.academicYearId,f.classId,f.streamId]);
 useEffect(()=>{
   if(!open||optionLoading)return;
   const yearId=activeYears.some((x:any)=>x.id===student?.academicYearId)?student?.academicYearId:activeYears.find((x:any)=>x.isCurrent||x.current)?.id||activeYears[0]?.id||'';
   const classId=activeClasses.some((x:any)=>x.id===student?.classId)?student?.classId:'';
   const streamId=activeStreams.some((x:any)=>x.id===student?.streamId)?student?.streamId:'';
   const programId=activePrograms.some((x:any)=>x.id===student?.programId)?student?.programId:'';
   const batchId=batches.some((x:any)=>x.id===student?.batchId&&String(x.status||'ACTIVE').toUpperCase()==='ACTIVE'&&(x.academicYearId??x.academic_year_id)===yearId&&(x.classId??x.class_id)===classId&&(x.streamId??x.stream_id??null)===(streamId||null))?student?.batchId:'';
   setF({academicYearId:yearId,classId,streamId,batchId,programId});
   setError('');
   setSaving(false);
 },[open,student,optionLoading,activeYears,activeClasses,activeStreams,activePrograms,batches]);
 const reloadOptions=()=>Promise.all([loadYears(),loadClasses(),loadStreams(),loadBatches(),loadPrograms()]);
 const save=async()=>{
   if(saving)return;
   setError('');
   if(optionErrors.length){setError('Reload the enrollment options before saving.');return;}
   if(!f.academicYearId||!f.classId||!f.batchId){setError('Academic year, class and compatible active batch are required.');return;}
   if(!eligibleBatches.some((b:any)=>b.id===f.batchId)){setError('Choose a batch that matches the selected academic year, class and stream.');return;}
   setSaving(true);
   try{
     await api.post(`/students/${student.id}/enrollment`,{...f,streamId:f.streamId||null,programId:f.programId||null});
     onSaved();
   }catch(e){setError(err(e))}finally{setSaving(false)}
 };
 return <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm"><DialogTitle>Assign academic enrollment</DialogTitle><DialogContent><Stack spacing={2} mt={1}>
   {error&&<Alert severity="error">{error}</Alert>}
   {optionLoading&&<Alert severity="info">Loading active enrollment options…</Alert>}
   {optionErrors.length>0&&<Alert severity="error">Some enrollment options failed to load: {optionErrors.join(' • ')} <Button size="small" onClick={reloadOptions}>Retry</Button></Alert>}
   <Select disabled={optionLoading||optionErrors.length>0} value={f.academicYearId} displayEmpty onChange={e=>setF((x:any)=>({...x,academicYearId:e.target.value,classId:'',streamId:'',batchId:'',programId:''}))}><MenuItem value="">Select academic year</MenuItem>{activeYears.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
   <Select disabled={optionLoading||optionErrors.length>0||!f.academicYearId} value={f.classId} displayEmpty onChange={e=>setF((x:any)=>({...x,classId:e.target.value,streamId:'',batchId:'',programId:''}))}><MenuItem value="">Select class</MenuItem>{activeClasses.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
   <Select disabled={optionLoading||optionErrors.length>0||!f.classId} value={f.streamId} displayEmpty onChange={e=>setF((x:any)=>({...x,streamId:e.target.value,batchId:''}))}><MenuItem value="">No stream</MenuItem>{activeStreams.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
   <Select disabled={optionLoading||optionErrors.length>0} value={f.programId} displayEmpty onChange={e=>setF((x:any)=>({...x,programId:e.target.value}))}><MenuItem value="">Use batch program</MenuItem>{activePrograms.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
   <Select disabled={optionLoading||optionErrors.length>0||!f.academicYearId||!f.classId} value={f.batchId} displayEmpty onChange={e=>setF((x:any)=>({...x,batchId:e.target.value}))}><MenuItem value="">Select compatible batch</MenuItem>{eligibleBatches.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
   {!optionLoading&&!optionErrors.length&&f.classId&&!eligibleBatches.length&&<Alert severity="warning">No active batch matches the selected year, class and stream.</Alert>}
 </Stack></DialogContent><DialogActions><Button onClick={onClose} disabled={saving}>Cancel</Button><Button variant="contained" onClick={save} disabled={saving||optionLoading||optionErrors.length>0}>{saving?'Saving…':'Save enrollment'}</Button></DialogActions></Dialog>}
function StudentImportDialog({open,onClose,onImported}:{open:boolean;onClose:()=>void;onImported:()=>void}){
 const input=useRef<HTMLInputElement|null>(null); const [file,setFile]=useState<File|null>(null); const [result,setResult]=useState<any>(null); const [busy,setBusy]=useState(false); const [error,setError]=useState('');
 const send=async(commit:boolean)=>{
  if(!file){setError('Choose a CSV file first.');return}
  setBusy(true);setError('');
  try{const body=new FormData();body.append('file',file);const r=await api.post(commit?'/students/import':'/students/import/preview',body,{headers:{'Content-Type':'multipart/form-data'}});setResult(r.data?.data??r.data);if(commit)onImported();}
  catch(e){setError(err(e))}finally{setBusy(false)}
 };
 useEffect(()=>{if(!open){setFile(null);setResult(null);setError('')}},[open]);
 return <Dialog open={open} onClose={onClose} fullWidth maxWidth="md">
  <DialogTitle>Import students from CSV</DialogTitle>
  <DialogContent><Stack spacing={2} mt={1}>
   {error&&<Alert severity="error">{error}</Alert>}
   <Card variant="outlined" sx={{p:2}}><Stack direction={{xs:'column',sm:'row'}} spacing={1.5} alignItems={{sm:'center'}}>
    <input ref={input} type="file" accept=".csv,text/csv" hidden onChange={e=>{setFile(e.target.files?.[0]||null);setResult(null)}}/>
    <Button variant="outlined" onClick={()=>input.current?.click()}>Choose CSV</Button>
    <Typography sx={{fontSize:12,color:'#64748b'}}>{file?.name||'Required columns: admissionNumber, firstName. Optional: lastName, email, phone, dateOfBirth, gender, status, address.'}</Typography>
   </Stack></Card>
   {result&&<><Box sx={{display:'grid',gridTemplateColumns:{xs:'repeat(2,1fr)',sm:'repeat(4,1fr)'},gap:1}}>{[['Rows',result.totalRows],['Valid',result.validRows],['Errors',result.failedRows],['Imported',result.importedRows]].map(([k,v])=><Card key={k as string} variant="outlined"><CardContent sx={{p:1.5}}><Typography sx={{fontSize:10,color:'#64748b'}}>{k as string}</Typography><Typography sx={{fontSize:22,fontWeight:900}}>{v as any}</Typography></CardContent></Card>)}</Box>
    {(result.errors||[]).length>0&&<Box><Alert severity="warning">Fix the listed rows and preview again before importing.</Alert><Box sx={{mt:1,maxHeight:240,overflowY:'auto',border:'1px solid #e5e7eb',borderRadius:1,p:1}}>{result.errors.slice(0,50).map((row:any,i:number)=><Typography key={i} sx={{fontSize:12,py:.5}}>Row {row.row}: {(row.errors||[]).join('; ')}</Typography>)}{result.errors.length>50&&<Typography sx={{fontSize:12,color:'text.secondary'}}>Showing the first 50 error rows.</Typography>}</Box></Box>}
    {(result.preview||[]).length>0&&<Box sx={{overflowX:'auto'}}><Table size="small"><TableHead><TableRow>{['Admission','First name','Last name','Phone','Email'].map(x=><TableCell key={x} sx={{fontWeight:900,fontSize:11}}>{x}</TableCell>)}</TableRow></TableHead><TableBody>{result.preview.slice(0,8).map((r:any,i:number)=><TableRow key={i}><TableCell>{r.admissionNumber}</TableCell><TableCell>{r.firstName}</TableCell><TableCell>{r.lastName||'—'}</TableCell><TableCell>{r.phone||'—'}</TableCell><TableCell>{r.email||'—'}</TableCell></TableRow>)}</TableBody></Table></Box>}
   </>}
  </Stack></DialogContent>
  <DialogActions><Button onClick={onClose}>Cancel</Button><Button variant="outlined" disabled={!file||busy} onClick={()=>send(false)}>Preview & Validate</Button><Button variant="contained" disabled={!file||busy||!result||result.failedRows>0} onClick={()=>send(true)}>Import valid students</Button></DialogActions>
 </Dialog>
}

export function LiveStudentProfile({id}:{id:string}){
 const [student,setStudent]=useState<any>(null),[invoices,setInvoices]=useState<any[]>([]),[loading,setLoading]=useState(true);
 const [profileError,setProfileError]=useState(''),[invoiceError,setInvoiceError]=useState('');
 useEffect(()=>{
  let cancelled=false;
  (async()=>{
   setLoading(true);setProfileError('');setInvoiceError('');
   try{const s=await api.get(`/students/${id}`);if(!cancelled)setStudent(unwrap(s))}
   catch(e){if(!cancelled){setStudent(null);setProfileError(err(e))}}
   try{const f=await api.get('/finance/invoices',{params:{studentId:id}});if(!cancelled)setInvoices(unwrap(f)||[])}
   catch(e){if(!cancelled){setInvoices([]);setInvoiceError(err(e))}}
   finally{if(!cancelled)setLoading(false)}
  })();
  return ()=>{cancelled=true};
 },[id]);
 if(loading)return <Typography>Loading student…</Typography>;
 if(profileError)return <Alert severity="error">{profileError}</Alert>;
 if(!student)return <Alert severity="error">Student record could not be loaded.</Alert>;
 return <Stack spacing={2.5}>
  <Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent>
   <Typography sx={{fontSize:12,color:'text.secondary'}}>Student record</Typography>
   <Typography variant="h5" sx={{fontWeight:900}}>{student.firstName} {student.lastName||''}</Typography>
   <Typography color="text.secondary">{student.admissionNumber} • {student.phone||'No phone'} • {student.email||'No email'}</Typography>
  </CardContent></Card>
  <Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr 1fr',md:'repeat(3,1fr)'},gap:2}}>
   <Stat label="Status" value={student.status} icon={PeopleRounded}/>
   <Stat label="Phone" value={student.phone||'—'} icon={PeopleRounded}/>
   <Stat label="Invoices" value={invoices.length} icon={PaymentsRounded}/>
  </Box>
  <Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent>
   <Typography sx={{fontWeight:900,mb:1.5}}>Fee ledger</Typography>
   {invoiceError&&<Alert severity="warning" sx={{mb:1.5}}>Student profile loaded, but invoices could not be loaded: {invoiceError}</Alert>}
   <Table size="small">
    <TableHead><TableRow><TableCell>Invoice</TableCell><TableCell>Due</TableCell><TableCell>Amount</TableCell><TableCell>Paid</TableCell><TableCell>Status</TableCell></TableRow></TableHead>
    <TableBody>
     {invoices.map((i:any)=>(
      <TableRow key={i.id}>
       <TableCell>{i.invoice_number}</TableCell><TableCell>{i.due_date}</TableCell><TableCell>{money(i.amount)}</TableCell><TableCell>{money(i.paid_amount)}</TableCell><TableCell><Chip size="small" label={i.status} variant="outlined"/></TableCell>
      </TableRow>
     ))}
     {!invoiceError&&!invoices.length&&<TableRow><TableCell colSpan={5}><Typography color="text.secondary">No invoices for this student.</Typography></TableCell></TableRow>}
    </TableBody>
   </Table>
  </CardContent></Card>
 </Stack>
}

export function LiveAcademicsPage(){
 const resources=[['Academic years','/academic-years',['name','startDate','endDate','current','status']],['Classes','/classes',['name','displayOrder','active']],['Streams','/streams',['name','code','active']],['Subjects','/subjects',['name','code','active']],['Batches','/batches',['name','code','capacity','status']]] as const;
 const [tab,setTab]=useState(0); const [refresh,setRefresh]=useState(0);
 return <Stack spacing={2.5}><Box sx={{display:'flex',gap:1,overflow:'auto'}}>{resources.map((r,i)=><Button key={r[0]} variant={tab===i?'contained':'outlined'} onClick={()=>setTab(i)}>{r[0]}</Button>)}</Box><AcademicResource key={refresh} title={resources[tab][0]} endpoint={resources[tab][1]} fields={[...resources[tab][2]]} onChanged={()=>setRefresh(x=>x+1)}/></Stack>
}
function AcademicResource({title,endpoint,fields,onChanged}:{title:string;endpoint:string;fields:string[];onChanged:()=>void}){
 const {rows,loading,error,load}=useList(endpoint);const [open,setOpen]=useState(false);const [edit,setEdit]=useState<any>(null);
 const labels:any={name:'Name',startDate:'Start date',endDate:'End date',current:'Current',status:'Status',displayOrder:'Display order',active:'Active',code:'Code',capacity:'Capacity'};
 const value=(r:any,f:string)=>{const v=r[f]??(f==='current'?r.isCurrent:undefined);if(v===null||v===undefined||v==='')return '—';if(typeof v==='boolean')return v?'Yes':'No';return String(v)};
 return <Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent sx={{p:0}}>
  <Stack direction={{xs:'column',sm:'row'}} justifyContent="space-between" alignItems={{sm:'center'}} gap={1} sx={{px:{xs:2,md:2.5},py:2}}><Box><Typography fontWeight={900}>{title}</Typography><Typography fontSize={12} color="text.secondary">{rows.length} records in this tenant</Typography></Box><Button variant="contained" startIcon={<AddRounded/>} onClick={()=>{setEdit(null);setOpen(true)}}>Add</Button></Stack>
  <Busy loading={loading} error={error}/>{!loading&&!error&&<Box sx={{overflowX:'auto'}}><Table size="small"><TableHead><TableRow>{fields.map(f=><TableCell key={f} sx={{fontWeight:900,fontSize:11}}>{labels[f]||f}</TableCell>)}<TableCell align="right">Actions</TableCell></TableRow></TableHead>
  <TableBody>{rows.map(r=><TableRow hover key={r.id}>{fields.map(f=><TableCell key={f}>{value(r,f)}</TableCell>)}<TableCell align="right"><IconButton aria-label="Edit" onClick={()=>{setEdit(r);setOpen(true)}}><EditRounded fontSize="small"/></IconButton><IconButton aria-label="Delete" color="error" onClick={async()=>{if(confirm('Delete this record?')){try{await api.delete(endpoint+'/'+r.id);load();onChanged()}catch(e){alert(err(e))}}}}><DeleteOutlineRounded fontSize="small"/></IconButton></TableCell></TableRow>)}{!rows.length&&<TableRow><TableCell colSpan={fields.length+1}><Typography sx={{py:5,textAlign:'center',color:'text.secondary'}}>No records found. Click Add to create one.</Typography></TableCell></TableRow>}</TableBody></Table></Box>}
  {endpoint==='/batches'?<BatchDialog open={open} initial={edit} onClose={()=>setOpen(false)} onSaved={()=>{setOpen(false);load();onChanged()}}/>:<AcademicDialog open={open} initial={edit} endpoint={endpoint} fields={fields} onClose={()=>setOpen(false)} onSaved={()=>{setOpen(false);load();onChanged()}}/>}
 </CardContent></Card>
}
function AcademicDialog({open,initial,endpoint,fields,onClose,onSaved}:{open:boolean;initial:any;endpoint:string;fields:string[];onClose:()=>void;onSaved:()=>void}){
 const [form,setForm]=useState<any>({});const [saving,setSaving]=useState(false),[error,setError]=useState('');const labels:any={name:'Name',startDate:'Start date',endDate:'End date',current:'Current',status:'Status',displayOrder:'Display order',active:'Active',code:'Code'};
 useEffect(()=>{const x:any={};fields.forEach(f=>x[f]=initial?.[f]??(f==='current'?(initial?.current??initial?.isCurrent??false):f==='active'?true:f==='status'?'ACTIVE':''));setForm(x);setError('')},[initial,open,fields.join(',')]);
 const set=(k:string)=>(e:any)=>setForm((x:any)=>({...x,[k]:e.target.value}));
 const save=async()=>{setSaving(true);setError('');try{const payload={...form};if('displayOrder' in payload)payload.displayOrder=Number(payload.displayOrder||0);if(initial)await api.put(endpoint+'/'+initial.id,payload);else await api.post(endpoint,payload);onSaved()}catch(e){setError(err(e))}finally{setSaving(false)}};
 return <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm"><DialogTitle>{initial?'Edit':'Add'} {endpoint==='/academic-years'?'academic year':endpoint==='/classes'?'class':endpoint==='/streams'?'stream':'subject'}</DialogTitle><DialogContent><Stack spacing={2} mt={1}>{error&&<Alert severity="error">{error}</Alert>}{fields.map(f=>{if(f==='active'||f==='current')return <FormControl key={f} fullWidth><InputLabel>{labels[f]}</InputLabel><Select label={labels[f]} value={String(form[f])} onChange={e=>setForm((x:any)=>({...x,[f]:e.target.value==='true'}))}><MenuItem value="true">{f==='current'?'Current':'Active'}</MenuItem><MenuItem value="false">{f==='current'?'Not current':'Inactive'}</MenuItem></Select></FormControl>;if(f==='status')return <FormControl key={f} fullWidth><InputLabel>Status</InputLabel><Select label="Status" value={form[f]||'ACTIVE'} onChange={set(f)}><MenuItem value="ACTIVE">ACTIVE</MenuItem><MenuItem value="ARCHIVED">ARCHIVED</MenuItem></Select></FormControl>;const type=f==='startDate'||f==='endDate'?'date':f==='displayOrder'?'number':'text';return <TextField key={f} label={labels[f]||f} value={form[f]??''} onChange={set(f)} type={type} slotProps={type==='date'?{inputLabel:{shrink:true}}:undefined}/>})}</Stack></DialogContent><DialogActions><Button onClick={onClose}>Cancel</Button><Button variant="contained" disabled={saving} onClick={save}>{saving?'Saving…':'Save'}</Button></DialogActions></Dialog>
}
function BatchDialog({open,initial,onClose,onSaved}:{open:boolean;initial:any;onClose:()=>void;onSaved:()=>void}){
 const {rows:years}=useList('/academic-years');
 const {rows:classes}=useList('/classes');
 const {rows:streams}=useList('/streams');
 const [form,setForm]=useState<any>({academicYearId:'',classId:'',streamId:'',name:'',code:'',capacity:'',status:'ACTIVE'});
 const [saving,setSaving]=useState(false),[error,setError]=useState('');
 useEffect(()=>{
   const currentYear=years.find((x:any)=>x.isCurrent)?.id||years[0]?.id||'';
   setForm({
     academicYearId:initial?.academicYearId||initial?.academic_year_id||currentYear,
     classId:initial?.classId||initial?.class_id||'',
     streamId:initial?.streamId||initial?.stream_id||'',
     name:initial?.name||'', code:initial?.code||'', capacity:initial?.capacity??'', status:initial?.status||'ACTIVE'
   });
   setError('');
 },[open,initial,years]);
 const set=(key:string)=>(e:any)=>setForm((x:any)=>({...x,[key]:e.target.value}));
 const save=async()=>{
   if(!form.academicYearId||!form.classId||!form.name.trim()){setError('Academic year, class and batch name are required.');return;}
   setSaving(true);setError('');
   try{
     const payload={...form,streamId:form.streamId||null,capacity:form.capacity===''?null:Number(form.capacity)};
     if(initial) await api.put(`/batches/${initial.id}`,payload); else await api.post('/batches',payload);
     onSaved();
   }catch(e){setError(err(e))}finally{setSaving(false)}
 };
 return <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
   <DialogTitle>{initial?'Edit':'Add'} batch</DialogTitle>
   <DialogContent><Stack spacing={2} mt={1}>
     {error&&<Alert severity="error">{error}</Alert>}
     <Select value={form.academicYearId} displayEmpty onChange={set('academicYearId')}><MenuItem value="" disabled>Select academic year</MenuItem>{years.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}{x.isCurrent?' • Current':''}</MenuItem>)}</Select>
     <Select value={form.classId} displayEmpty onChange={set('classId')}><MenuItem value="" disabled>Select class</MenuItem>{classes.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
     <Select value={form.streamId} displayEmpty onChange={set('streamId')}><MenuItem value="">No stream</MenuItem>{streams.map((x:any)=><MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}</Select>
     <TextField label="Batch name" value={form.name} onChange={set('name')} required/>
     <TextField label="Code" value={form.code} onChange={set('code')}/>
     <TextField label="Capacity" type="number" value={form.capacity} onChange={set('capacity')}/>
     <Select value={form.status} onChange={set('status')}><MenuItem value="ACTIVE">ACTIVE</MenuItem><MenuItem value="INACTIVE">INACTIVE</MenuItem></Select>
   </Stack></DialogContent>
   <DialogActions><Button onClick={onClose}>Cancel</Button><Button variant="contained" disabled={saving} onClick={save}>{saving?'Saving…':'Save batch'}</Button></DialogActions>
 </Dialog>;
}

export function LiveAttendancePage(){
 const {rows:batches,loading:batchLoading,error:batchError,load:loadBatches}=useList('/batches');
 const {rows:subjects,loading:subjectLoading,error:subjectError,load:loadSubjects}=useList('/subjects');
 const activeBatches=useMemo(()=>batches.filter((b:any)=>String(b.status||'ACTIVE').toUpperCase()==='ACTIVE'),[batches]);
 const activeSubjects=useMemo(()=>subjects.filter((s:any)=>s.active!==false),[subjects]);
 const [batchId,setBatchId]=useState(''); const [date,setDate]=useState(new Date().toISOString().slice(0,10));
 const [sessions,setSessions]=useState<any[]>([]); const [session,setSession]=useState<any>(null); const [records,setRecords]=useState<any[]>([]); const [summary,setSummary]=useState<any>({});
 const [creating,setCreating]=useState(false),[saving,setSaving]=useState(false),[loadingSessions,setLoadingSessions]=useState(false),[loadingRecords,setLoadingRecords]=useState(false),[error,setError]=useState('');
 const [sessionReload,setSessionReload]=useState(0);
 const sessionsRequestRef=useRef(0),selectionRef=useRef({batchId,date});
 selectionRef.current={batchId,date};
 const [creatingSubject,setCreatingSubject]=useState(''),[creatingStart,setCreatingStart]=useState(''),[creatingEnd,setCreatingEnd]=useState('');
 useEffect(()=>{if(!batchId&&activeBatches[0]?.id)setBatchId(activeBatches[0].id)},[activeBatches,batchId]);
 const loadSessions=async(selectId?:string)=>{
   const requestId=++sessionsRequestRef.current;
   const requestedBatchId=batchId,requestedDate=date;
   if(!requestedBatchId){setSessions([]);setSession(null);setLoadingSessions(false);return;}
   setLoadingSessions(true);setError('');
   try{
     const list=unwrap(await api.get('/attendance/sessions',{params:{batchId:requestedBatchId,date:requestedDate}}))||[];
     if(requestId!==sessionsRequestRef.current||selectionRef.current.batchId!==requestedBatchId||selectionRef.current.date!==requestedDate)return;
     setSessions(list);
     const selectedId=selectId??session?.id;
     const current=selectedId?list.find((x:any)=>x.id===selectedId):list[0];
     setSession(current||null);
   }catch(e){
     if(requestId===sessionsRequestRef.current&&selectionRef.current.batchId===requestedBatchId&&selectionRef.current.date===requestedDate){setError(err(e));setSessions([]);setSession(null)}
   }finally{
     if(requestId===sessionsRequestRef.current&&selectionRef.current.batchId===requestedBatchId&&selectionRef.current.date===requestedDate)setLoadingSessions(false);
   }
 };
 useEffect(()=>{loadSessions()},[batchId,date]);
 useEffect(()=>{
   const id=session?.id;
   if(!id){setRecords([]);setSummary({});setLoadingRecords(false);return;}
   let cancelled=false;
   setLoadingRecords(true);setError('');
   Promise.all([api.get('/attendance/sessions/'+id+'/records'),api.get('/attendance/sessions/'+id+'/summary')])
     .then(([r,s])=>{if(!cancelled){setRecords(unwrap(r)||[]);setSummary(unwrap(s)||{})}})
     .catch(e=>{if(!cancelled){setError(err(e));setRecords([]);setSummary({})}})
     .finally(()=>{if(!cancelled)setLoadingRecords(false)});
   return ()=>{cancelled=true};
 },[session?.id,sessionReload]);
 const createSession=async()=>{
   if(saving)return;
   const requestedBatchId=batchId,requestedDate=date;
   setSaving(true);setError('');
   try{
     const created=unwrap(await api.post('/attendance/sessions',{batchId:requestedBatchId,subjectId:creatingSubject||null,sessionDate:requestedDate,startTime:creatingStart||null,endTime:creatingEnd||null}));
     setCreating(false);setCreatingSubject('');setCreatingStart('');setCreatingEnd('');
     if(selectionRef.current.batchId===requestedBatchId&&selectionRef.current.date===requestedDate)await loadSessions(created?.id);
   }catch(e){setError(err(e))}finally{setSaving(false)}
 };
 const save=async()=>{if(!session||session.status!=='OPEN'||saving||loadingRecords||error)return;setSaving(true);setError('');try{await api.post('/attendance/sessions/'+session.id+'/records/bulk',{records:records.map(r=>({studentId:r.student_id,status:r.status}))});setSessionReload(x=>x+1)}catch(e){setError(err(e))}finally{setSaving(false)}};
 const closeSession=async()=>{if(!session||session.status!=='OPEN'||saving||loadingRecords||error)return;const requestedBatchId=batchId,requestedDate=date;setSaving(true);setError('');try{await api.post('/attendance/sessions/'+session.id+'/close');if(selectionRef.current.batchId===requestedBatchId&&selectionRef.current.date===requestedDate){await loadSessions(session.id);setSessionReload(x=>x+1)}}catch(e){setError(err(e))}finally{setSaving(false)}};
 const setAll=(status:string)=>setRecords(x=>x.map(r=>({...r,status})));
 const present=Number(summary.present||0),absent=Number(summary.absent||0),late=Number(summary.late||0),leave=Number(summary.leave||0),unmarked=Number(summary.unmarked||0),total=Number(summary.total||records.length);
 const percentage=total?Math.round(((present+late)/total)*100):0;
 return <Stack spacing={2.5}>
  {batchError&&<Alert severity="error">{batchError} <Button size="small" onClick={loadBatches}>Retry batches</Button></Alert>}
  {subjectError&&<Alert severity="warning">Subject list unavailable. General sessions remain available. <Button size="small" onClick={loadSubjects}>Retry subjects</Button></Alert>}
  <Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent><Stack direction={{xs:'column',lg:'row'}} gap={1.5} alignItems={{lg:'center'}}>
   <Select size="small" value={batchId} onChange={e=>{setBatchId(e.target.value as string);setSession(null)}} displayEmpty disabled={batchLoading||!!batchError} sx={{minWidth:240}}><MenuItem value="" disabled>{batchLoading?'Loading batches…':'Select active batch'}</MenuItem>{activeBatches.map((b:any)=><MenuItem key={b.id} value={b.id}>{b.name}</MenuItem>)}</Select>
   <TextField size="small" type="date" value={date} onChange={e=>{setDate(e.target.value);setSession(null)}} slotProps={{inputLabel:{shrink:true}}}/>
   <Select size="small" value={session?.id||''} onChange={e=>setSession(sessions.find(x=>x.id===e.target.value)||null)} displayEmpty disabled={loadingSessions||!sessions.length} sx={{minWidth:260}}><MenuItem value="" disabled>{loadingSessions?'Loading sessions…':sessions.length?'Select session':'No sessions for this date'}</MenuItem>{sessions.map(s=><MenuItem key={s.id} value={s.id}>{s.subject_name}{s.start_time?' • '+s.start_time:''}</MenuItem>)}</Select>
   <Box flex={1}/><Button variant="outlined" onClick={()=>setCreating(true)} disabled={!batchId||batchLoading||!!batchError||saving}>Create session</Button><Button variant="contained" onClick={save} disabled={!session||session.status!=='OPEN'||saving||loadingRecords||!!error}>{saving?'Saving…':'Save attendance'}</Button>
  </Stack></CardContent></Card>
  {error&&<Alert severity="error">{error} <Button size="small" onClick={()=>{loadSessions(session?.id);setSessionReload(x=>x+1)}}>Retry</Button></Alert>}
  {loadingSessions&&<Alert severity="info">Loading attendance sessions…</Alert>}
  {loadingRecords&&<Alert severity="info">Loading selected session roster…</Alert>}
  {!loadingSessions&&batchId&&!sessions.length&&!error&&<Alert severity="info">No attendance sessions for this batch and date. Create one to begin.</Alert>}
  {session&&<Box sx={{display:'grid',gridTemplateColumns:{xs:'repeat(2,1fr)',md:'repeat(6,1fr)'},gap:1.5}}>{[['Total',total],['Present',present],['Absent',absent],['Late',late],['Leave',leave],['Attendance',percentage+'%']].map(([a,b])=><Stat key={String(a)} label={String(a)} value={b} icon={EventAvailableRounded}/>)}</Box>}
  {session&&<Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent>
   <Stack direction={{xs:'column',sm:'row'}} justifyContent="space-between" gap={1} mb={1.5}><Box><Typography sx={{fontWeight:900}}>{session.batch_name} • {session.subject_name}</Typography><Typography sx={{fontSize:12,color:'text.secondary'}}>{date}{session.start_time?' • '+session.start_time:''} • {session.status||'OPEN'}</Typography></Box><Stack direction="row" gap={1} flexWrap="wrap"><Button size="small" variant="outlined" onClick={()=>setAll('PRESENT')} disabled={session.status!=='OPEN'||saving||loadingRecords||!!error}>Mark all present</Button><Button size="small" variant="outlined" onClick={()=>setAll('ABSENT')} disabled={session.status!=='OPEN'||saving||loadingRecords||!!error}>Mark all absent</Button><Button size="small" variant="contained" onClick={closeSession} disabled={session.status!=='OPEN'||saving||loadingRecords||!!error}>Close session</Button></Stack></Stack>
   {unmarked>0&&<Alert severity="warning" sx={{mb:1.5}}>{unmarked} student(s) are still unmarked.</Alert>}
   {records.map((r,i)=><Stack key={r.student_id} direction="row" alignItems="center" gap={2} py={1.2} sx={{borderTop:'1px solid #f1f5f9'}}><Box flex={1}><Typography sx={{fontWeight:800}}>{r.first_name} {r.last_name||''}</Typography><Typography sx={{fontSize:11,color:'text.secondary'}}>{r.admission_number}</Typography></Box><Select size="small" value={r.status||'UNMARKED'} disabled={session.status!=='OPEN'||saving||loadingRecords||!!error} onChange={e=>setRecords(x=>x.map((z,j)=>j===i?{...z,status:e.target.value}:z))} sx={{minWidth:145}}>{['UNMARKED','PRESENT','ABSENT','LATE','LEAVE'].map(v=><MenuItem key={v} value={v}>{v==='UNMARKED'?'Not marked':v}</MenuItem>)}</Select></Stack>)}
   {!records.length&&!loadingRecords&&<Typography color="text.secondary">No active enrolled students in this batch.</Typography>}
  </CardContent></Card>}
  <Dialog open={creating} onClose={()=>setCreating(false)} fullWidth maxWidth="sm"><DialogTitle>Create attendance session</DialogTitle><DialogContent><Stack spacing={2} mt={1}><Typography sx={{fontSize:12,color:'text.secondary'}}>Batch: {activeBatches.find((b:any)=>b.id===batchId)?.name||'—'} • {date}</Typography><Select disabled={subjectLoading||!!subjectError} value={creatingSubject} displayEmpty onChange={e=>setCreatingSubject(e.target.value as string)}><MenuItem value="">General session</MenuItem>{activeSubjects.map((s:any)=><MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}</Select><Box sx={{display:'grid',gridTemplateColumns:'1fr 1fr',gap:2}}><TextField label="Start time" type="time" value={creatingStart} onChange={e=>setCreatingStart(e.target.value)} slotProps={{inputLabel:{shrink:true}}}/><TextField label="End time" type="time" value={creatingEnd} onChange={e=>setCreatingEnd(e.target.value)} slotProps={{inputLabel:{shrink:true}}}/></Box></Stack></DialogContent><DialogActions><Button onClick={()=>setCreating(false)} disabled={saving}>Cancel</Button><Button variant="contained" onClick={createSession} disabled={saving||batchLoading||!!batchError}>{saving?'Creating…':'Create session'}</Button></DialogActions></Dialog>
 </Stack>;
}

export function LiveFinancePage(){
 const {rows:invoices,loading,error,load}=useList('/finance/invoices');
 const {rows:students,loading:studentsLoading,error:studentsError,load:loadStudents}=useList('/students');
 const [summary,setSummary]=useState<any>({});
 const [summaryLoading,setSummaryLoading]=useState(true),[summaryError,setSummaryError]=useState('');
 const [pendingPayments,setPendingPayments]=useState<any[]>([]),[pendingError,setPendingError]=useState('');
 const [verifyingId,setVerifyingId]=useState('');
 const [open,setOpen]=useState(false),[pay,setPay]=useState<any>(null);
 const refreshSequence=useRef(0);
 const refresh=async()=>{
  const sequence=++refreshSequence.current;
  setSummaryLoading(true);setSummaryError('');setPendingError('');
  await load();
  const results=await Promise.allSettled([api.get('/finance/summary'),api.get('/finance/payments/pending')]);
  // Only the newest refresh may publish data or change the loading state.
  if(sequence!==refreshSequence.current)return;
  if(results[0].status==='fulfilled')setSummary(unwrap(results[0].value)||{});else setSummaryError(err(results[0].reason));
  if(results[1].status==='fulfilled')setPendingPayments(unwrap(results[1].value)||[]);else setPendingError(err(results[1].reason));
  setSummaryLoading(false);
 };
 useEffect(()=>{refresh();return()=>{refreshSequence.current++}},[]);
 const verify=async(id:string)=>{
  if(verifyingId)return;
  setVerifyingId(id);
  try{const result=unwrap(await api.post('/finance/payments/'+id+'/verify'));if(result?.receiptNumber)alert('Payment verified. Receipt number: '+result.receiptNumber);await refresh()}
  catch(e){alert(err(e))}finally{setVerifyingId('')}
 };
 return <Stack spacing={2.5}>
  {summaryError&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={refresh}>Retry</Button>}>Finance summary failed to load: {summaryError}</Alert>}
  <Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr 1fr',md:'repeat(4,1fr)'},gap:2}}>
   <Stat label="Invoices" value={summaryLoading?'—':summary.invoices??0} icon={PaymentsRounded}/><Stat label="Billed" value={summaryLoading?'—':money(summary.billed)} icon={PaymentsRounded}/><Stat label="Collected" value={summaryLoading?'—':money(summary.collected)} icon={PaymentsRounded}/><Stat label="Outstanding" value={summaryLoading?'—':money(summary.outstanding)} icon={PaymentsRounded}/>
  </Box>
  <Stack direction="row" justifyContent="flex-end"><Button variant="contained" startIcon={<AddRounded/>} onClick={()=>setOpen(true)} disabled={studentsLoading&&!!studentsError}>Create invoice</Button></Stack>
  <Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent sx={{p:0,overflow:'auto'}}>
   <Busy loading={loading} error={error}/>
   {error&&<Stack alignItems="center" pb={2}><Button startIcon={<RefreshRounded/>} onClick={load}>Retry invoices</Button></Stack>}
   {!loading&&!error&&<Table><TableHead><TableRow>{['Invoice','Student','Amount','Paid','Due','Status',''].map(x=><TableCell key={x} sx={{fontWeight:900,fontSize:11}}>{x}</TableCell>)}</TableRow></TableHead><TableBody>
    {invoices.map(i=><TableRow key={i.id}><TableCell>{i.invoice_number}</TableCell><TableCell>{i.first_name?i.first_name+' '+(i.last_name||''):i.student_id}</TableCell><TableCell>{money(i.amount)}</TableCell><TableCell>{money(i.paid_amount)}</TableCell><TableCell>{i.due_date}</TableCell><TableCell><Chip size="small" label={i.status} color={i.status==='PAID'?'success':i.status==='PARTIALLY_PAID'?'warning':'default'} variant="outlined"/></TableCell><TableCell align="right">{i.status!=='PAID'&&<Button size="small" onClick={()=>setPay(i)}>Record payment</Button>}</TableCell></TableRow>)}
    {!invoices.length&&<TableRow><TableCell colSpan={7} align="center"><Typography color="text.secondary" py={3}>No invoices have been created yet.</Typography></TableCell></TableRow>}
   </TableBody></Table>}
  </CardContent></Card>
  {pendingError&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={refresh}>Retry</Button>}>Pending-payment verification list failed to load: {pendingError}</Alert>}
  {!pendingError&&!pendingPayments.length&&!summaryLoading&&<Alert severity="info">No pending payments require verification.</Alert>}
  {pendingPayments.length>0&&<Card elevation={0} sx={{border:'1px solid #e5e7eb'}}><CardContent><Typography sx={{fontWeight:900,mb:1.5}}>Pending payment verification</Typography><Table size="small"><TableHead><TableRow><TableCell>Student</TableCell><TableCell>Invoice</TableCell><TableCell>Amount</TableCell><TableCell>Gateway</TableCell><TableCell align="right">Action</TableCell></TableRow></TableHead><TableBody>{pendingPayments.map(p=><TableRow key={p.id}><TableCell>{p.first_name} {p.last_name||''}<Typography sx={{fontSize:10,color:'text.secondary'}}>{p.admission_number}</Typography></TableCell><TableCell>{p.invoice_number}</TableCell><TableCell>{money(p.amount)}</TableCell><TableCell>{p.gateway}</TableCell><TableCell align="right"><Button size="small" variant="contained" onClick={()=>verify(p.id)} disabled={!!verifyingId}>{verifyingId===p.id?'Verifying…':'Verify'}</Button></TableCell></TableRow>)}</TableBody></Table></CardContent></Card>}
  <InvoiceDialog open={open} students={students} studentsLoading={studentsLoading} studentsError={studentsError} onRetryStudents={loadStudents} onClose={()=>setOpen(false)} onSaved={()=>{setOpen(false);refresh()}}/>
  <PaymentDialog invoice={pay} onClose={()=>setPay(null)} onSaved={()=>{setPay(null);refresh()}}/>
 </Stack>
}
function InvoiceDialog({open,students,studentsLoading,studentsError,onRetryStudents,onClose,onSaved}:{open:boolean;students:any[];studentsLoading:boolean;studentsError:string;onRetryStudents:()=>void;onClose:()=>void;onSaved:()=>void}){
 const [f,setF]=useState<any>({studentId:'',amount:'',dueDate:new Date().toISOString().slice(0,10),invoiceNumber:''}),[error,setError]=useState(''),[saving,setSaving]=useState(false);
 const save=async()=>{if(saving||!f.studentId||!Number(f.amount)||Number(f.amount)<=0)return;setSaving(true);setError('');try{await api.post('/finance/invoices',{...f,amount:Number(f.amount),invoiceNumber:f.invoiceNumber||null,installmentId:null});onSaved()}catch(e){setError(err(e))}finally{setSaving(false)}};
 return <Dialog open={open} onClose={()=>!saving&&onClose()} fullWidth maxWidth="sm"><DialogTitle>Create invoice</DialogTitle><DialogContent><Stack spacing={2} mt={1}>
  {error&&<Alert severity="error">{error}</Alert>}
  {studentsError&&<Alert severity="error" action={<Button color="inherit" size="small" onClick={onRetryStudents}>Retry students</Button>}>Student list failed to load: {studentsError}</Alert>}
  <Select disabled={studentsLoading||!!studentsError} value={f.studentId} displayEmpty onChange={e=>setF((x:any)=>({...x,studentId:e.target.value}))}><MenuItem value="" disabled>Select student</MenuItem>{students.map(s=><MenuItem key={s.id} value={s.id}>{s.admissionNumber} • {s.firstName} {s.lastName||''}</MenuItem>)}</Select>
  <TextField label="Amount" type="number" inputProps={{min:0.01,step:0.01}} value={f.amount} onChange={e=>setF((x:any)=>({...x,amount:e.target.value}))}/>
  <TextField label="Due date" type="date" value={f.dueDate} onChange={e=>setF((x:any)=>({...x,dueDate:e.target.value}))} slotProps={{inputLabel:{shrink:true}}}/>
  <TextField label="Invoice number (optional)" value={f.invoiceNumber} inputProps={{maxLength:100}} onChange={e=>setF((x:any)=>({...x,invoiceNumber:e.target.value}))}/>
 </Stack></DialogContent><DialogActions><Button onClick={onClose} disabled={saving}>Cancel</Button><Button variant="contained" onClick={save} disabled={saving||studentsLoading||!!studentsError||!f.studentId||!Number(f.amount)||Number(f.amount)<=0}>{saving?'Creating…':'Create'}</Button></DialogActions></Dialog>
}
function PaymentDialog({invoice,onClose,onSaved}:{invoice:any;onClose:()=>void;onSaved:()=>void}){
 const [amount,setAmount]=useState(''),[error,setError]=useState(''),[pending,setPending]=useState(false),[completed,setCompleted]=useState(false),[paymentResult,setPaymentResult]=useState<any>(null),[busy,setBusy]=useState(false),[idempotencyKey,setIdempotencyKey]=useState('');
 const outcomeUnresolved=Boolean(idempotencyKey)&&!pending&&!completed;
 useEffect(()=>{if(invoice){setAmount(String(Number(invoice.amount)-Number(invoice.paid_amount||0)));setPending(false);setCompleted(false);setPaymentResult(null);setBusy(false);setIdempotencyKey('');setError('')}},[invoice]);
 const save=async()=>{if(busy||pending||completed||!Number(amount)||Number(amount)<=0)return;const requestKey=idempotencyKey||crypto.randomUUID();if(!idempotencyKey)setIdempotencyKey(requestKey);setBusy(true);setError('');try{const response=await api.post('/finance/payments',{invoiceId:invoice.id,amount:Number(amount),gateway:'MANUAL',idempotencyKey:requestKey});const result=response?.data??response;const status=String(result?.status??'').toUpperCase();if(status!=='PENDING'&&status!=='SUCCESS')throw new Error('Payment response did not contain a recognized status. Retry the same payment to reconcile its outcome.');setPaymentResult({paymentId:result.paymentId??null,status,receiptNumber:result.receiptNumber??null,idempotent:result.idempotent===true});setPending(status==='PENDING');setCompleted(status==='SUCCESS')}catch(e){setError(err(e))}finally{setBusy(false)}};
 const close=()=>{if(busy||outcomeUnresolved)return;onClose()};
 return <Dialog open={!!invoice} onClose={close}><DialogTitle>Record payment</DialogTitle><DialogContent><Stack spacing={2} mt={1}>
  {error&&<Alert severity="error">{error}{outcomeUnresolved?' Retry sends the exact same amount with the original idempotency key. Do not change or start another payment until this attempt is resolved.':''}</Alert>}
  {pending&&<Alert severity="info">Payment {paymentResult?.paymentId?'#'+paymentResult.paymentId+' ':''}recorded as pending. An authorized institute user must verify it before the invoice balance is updated.</Alert>}
  {completed&&<Alert severity="success">Payment {paymentResult?.paymentId?'#'+paymentResult.paymentId+' ':''}is verified.{paymentResult?.receiptNumber?' Receipt: '+paymentResult.receiptNumber+'.':''}{paymentResult?.idempotent?' Existing payment was safely recovered.':''}</Alert>}
  <Typography>Balance: <b>{money(Number(invoice?.amount||0)-Number(invoice?.paid_amount||0))}</b></Typography>
  <TextField label="Payment amount" type="number" inputProps={{min:0.01,step:0.01}} value={amount} onChange={e=>setAmount(e.target.value)} disabled={pending||completed||busy||outcomeUnresolved}/>
 </Stack></DialogContent><DialogActions><Button onClick={close} disabled={busy||outcomeUnresolved}>{pending||completed?'Close':outcomeUnresolved?'Resolve payment first':'Cancel'}</Button>{!pending&&!completed&&<Button variant="contained" onClick={save} disabled={busy||!Number(amount)||Number(amount)<=0}>{busy?'Submitting…':outcomeUnresolved?'Retry same payment':'Submit payment'}</Button>}</DialogActions></Dialog>
}
