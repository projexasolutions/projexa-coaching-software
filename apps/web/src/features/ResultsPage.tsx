import {useEffect,useRef,useState} from 'react';
import {Alert,Box,Button,Card,CardContent,Chip,Stack,Table,TableBody,TableCell,TableHead,TableRow,Typography} from '@mui/material';
import {AnalyticsRounded,PublishRounded,RefreshRounded} from '@mui/icons-material';
import {api} from '../services';
import {useAuth} from './auth/authStore';

function unwrap(r:any){return r?.data?.data??r?.data??[]}
function err(e:any,f:string){return e?.response?.data?.message||e?.response?.data?.error?.message||f}

export default function ResultsPage(){
 const canManageResults=useAuth(s=>Boolean(s.session?.permissions?.includes('results.manage')||s.session?.roles?.includes('INSTITUTE_OWNER')));
 const [exams,setExams]=useState<any[]>([]),[examId,setExamId]=useState(''),[students,setStudents]=useState<any[]>([]),[dashboard,setDashboard]=useState<any|null>(null),[error,setError]=useState(''),[loading,setLoading]=useState(false),[loadingExams,setLoadingExams]=useState(true);
 const requestSeq=useRef(0);
 async function loadExams(){setLoadingExams(true);try{const r=await api.get('/exams');const x=unwrap(r);setExams(x);if(!examId&&x[0])setExamId(x[0].id)}catch(e:any){setExams([]);setError(err(e,'Unable to load exams'))}finally{setLoadingExams(false)}}
 async function load(){const seq=++requestSeq.current;if(!examId){setStudents([]);setDashboard(null);setLoading(false);return}setLoading(true);setError('');setStudents([]);setDashboard(null);try{const [s,d]=await Promise.all([api.get('/results/exams/'+examId+'/students'),api.get('/results/exams/'+examId+'/dashboard')]);if(seq!==requestSeq.current)return;setStudents(unwrap(s));setDashboard(unwrap(d))}catch(e:any){if(seq===requestSeq.current){setStudents([]);setDashboard(null);setError(err(e,'Unable to load results'))}}finally{if(seq===requestSeq.current)setLoading(false)}}
 useEffect(()=>{loadExams()},[]);useEffect(()=>{load();return()=>{requestSeq.current++}},[examId]);
 async function generate(){if(!canManageResults||!examId)return;try{await api.post('/results/exams/'+examId+'/generate');await load()}catch(e:any){setError(err(e,'Unable to generate results'))}}
 async function publish(){if(!canManageResults||!examId||!window.confirm('Publish these results to students and parents?'))return;try{await api.post('/results/exams/'+examId+'/publish');await load();await loadExams()}catch(e:any){setError(err(e,'Unable to publish results'))}}
 async function refresh(){await loadExams();if(examId)await load()}
 const selected=exams.find(e=>e.id===examId);
 return <Box>
  <Stack direction={{xs:'column',md:'row'}} spacing={2} sx={{mb:2,alignItems:{xs:'stretch',md:'center'},justifyContent:'space-between'}}><Typography sx={{fontSize:13,color:'#64748b'}}>Generate ranks, publish results and inspect performance by exam and subject.</Typography><Stack direction="row" spacing={1}><Button startIcon={<RefreshRounded/>} onClick={refresh} sx={{textTransform:'none'}}>Refresh</Button>{canManageResults&&examId&&<Button variant="contained" startIcon={<AnalyticsRounded/>} disabled={loading} onClick={generate} sx={{textTransform:'none'}}>Generate results</Button>}{canManageResults&&examId&&<Button variant="outlined" startIcon={<PublishRounded/>} disabled={loading} onClick={publish} sx={{textTransform:'none'}}>Publish</Button>}</Stack></Stack>
  {error&&<Alert severity="error" sx={{mb:2}}>{error}</Alert>}
  {loadingExams&&<Alert severity="info" sx={{mb:2}}>Loading exams…</Alert>}
  {!loadingExams&&!exams.length&&!error&&<Alert severity="info" sx={{mb:2}}>No exams are available yet.</Alert>}
  <Card variant="outlined" sx={{borderRadius:3,mb:2}}><CardContent><Stack direction={{xs:'column',md:'row'}} spacing={2} sx={{alignItems:{md:'center'}}}><Typography sx={{fontWeight:900}}>Exam</Typography><select value={examId} onChange={e=>setExamId(e.target.value)} style={{minWidth:280,padding:10,borderRadius:8,border:'1px solid #cbd5e1'}}>{exams.map(e=><option key={e.id} value={e.id}>{e.name} · {e.exam_type}</option>)}</select>{selected&&<Chip label={selected.status}/>}</Stack></CardContent></Card>
  {loading&&<Alert severity="info" sx={{mb:2}}>Loading results…</Alert>}
  {!loading&&!loadingExams&&!error&&examId&&!dashboard&&<Alert severity="info" sx={{mb:2}}>No result summary is available for this exam yet.</Alert>}
  {dashboard&&<><Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr 1fr',md:'repeat(5,1fr)'},gap:2,mb:2}}>{[['Students',dashboard.summary.students],['Average %',Number(dashboard.summary.average_percentage||0).toFixed(2)],['Highest %',Number(dashboard.summary.highest_percentage||0).toFixed(2)],['Passed',dashboard.summary.pass_count],['Failed',dashboard.summary.fail_count]].map(([a,b])=><Card key={String(a)} variant="outlined" sx={{borderRadius:3}}><CardContent><Typography sx={{fontSize:11,color:'#64748b'}}>{a}</Typography><Typography sx={{fontSize:24,fontWeight:900,mt:.5}}>{b}</Typography></CardContent></Card>)}</Box>
  <Card variant="outlined" sx={{borderRadius:3,mb:2}}><CardContent><Typography sx={{fontWeight:900,mb:1}}>Subject performance</Typography><Table size="small"><TableHead><TableRow><TableCell>Subject</TableCell><TableCell>Students</TableCell><TableCell>Average</TableCell><TableCell>Highest</TableCell></TableRow></TableHead><TableBody>{(dashboard.subjects||[]).map((s:any)=><TableRow key={s.subject_id}><TableCell>{s.subject_name}</TableCell><TableCell>{s.students}</TableCell><TableCell>{Number(s.average_marks).toFixed(2)}</TableCell><TableCell>{Number(s.highest_marks).toFixed(2)}</TableCell></TableRow>)}</TableBody></Table></CardContent></Card>
  <Card variant="outlined" sx={{borderRadius:3}}><CardContent><Typography sx={{fontWeight:900,mb:1}}>Student ranking</Typography><Table size="small"><TableHead><TableRow><TableCell>Rank</TableCell><TableCell>Student</TableCell><TableCell>Marks</TableCell><TableCell>%</TableCell><TableCell>Status</TableCell></TableRow></TableHead><TableBody>{students.map(s=><TableRow key={s.student_id}><TableCell sx={{fontWeight:900}}>{s.rank??'—'}</TableCell><TableCell>{s.first_name} {s.last_name||''}<Typography sx={{fontSize:11,color:'#64748b'}}>{s.admission_number}</Typography></TableCell><TableCell>{Number(s.obtained_marks||0).toFixed(2)} / {Number(s.total_marks||0).toFixed(2)}</TableCell><TableCell>{Number(s.percentage||0).toFixed(2)}%</TableCell><TableCell><Chip size="small" label={s.status}/></TableCell></TableRow>)}</TableBody></Table></CardContent></Card></>}
 </Box>
}
