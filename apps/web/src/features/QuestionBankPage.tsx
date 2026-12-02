import {useEffect,useState} from 'react';
import {Alert,Button,Card,CardContent,FormControlLabel,Radio,RadioGroup,Stack,TextField,Typography} from '@mui/material';
import {api} from '../services';
import {useAuth} from './auth/authStore';

const unwrap=(r:any)=>r?.data?.data??r?.data??[];
export default function QuestionBankPage(){
 const canCreate=useAuth(s=>s.session?.permissions?.includes('questions.manage')??false);
 const [q,setQ]=useState<any[]>([]),[text,setText]=useState(''),[subjectId,setSubjectId]=useState('');
 const [options,setOptions]=useState(['','','','']),[correct,setCorrect]=useState('0'),[error,setError]=useState(''),[loading,setLoading]=useState(true),[saving,setSaving]=useState(false);
 const load=async()=>{setLoading(true);setError('');try{setQ(unwrap(await api.get('/questions')))}catch(e:any){setError(e?.response?.data?.message||'Unable to load questions')}finally{setLoading(false)}};
 useEffect(()=>{load()},[]);
 async function create(){
  if(!canCreate)return;
  if(!subjectId.trim()||!text.trim()||options.some(x=>!x.trim())){setError('Subject ID, question text and all four options are required.');return}
  setSaving(true);setError('');
  try{await api.post('/questions',{subjectId:subjectId.trim(),text,questionType:'MCQ_SINGLE',difficulty:'MEDIUM',topic:'General',chapter:'General',marks:1,options:options.map((v,i)=>({text:v.trim(),correct:String(i)===correct}))});setText('');setOptions(['','','','']);setCorrect('0');await load()}
  catch(e:any){setError(e?.response?.data?.message||'Unable to create question')}finally{setSaving(false)}
 }
 return <Stack spacing={2}>
  {error&&<Alert severity="error">{error}<Button size="small" onClick={load}>Retry list</Button></Alert>}
  {canCreate&&<Card variant="outlined"><CardContent><Typography sx={{fontWeight:900,mb:2}}>Question Bank · MCQ Single</Typography><Stack spacing={1.5}>
   <TextField label="Subject ID" value={subjectId} onChange={e=>setSubjectId(e.target.value)} size="small"/>
   <TextField label="Question" value={text} onChange={e=>setText(e.target.value)} fullWidth size="small"/>
   <RadioGroup value={correct} onChange={e=>setCorrect(e.target.value)}>{options.map((v,i)=><Stack key={i} direction="row" spacing={1} alignItems="center"><FormControlLabel value={String(i)} control={<Radio/>} label={'Correct '+(i+1)}/><TextField label={'Option '+(i+1)} value={v} onChange={e=>setOptions(a=>a.map((x,j)=>j===i?e.target.value:x))} size="small" fullWidth/></Stack>)}</RadioGroup>
   <Button variant="contained" onClick={create} disabled={saving||!text.trim()||!subjectId.trim()||options.some(x=>!x.trim())}>{saving?'Saving…':'Add question'}</Button>
  </Stack></CardContent></Card>}
  {loading?<Typography color="text.secondary">Loading questions…</Typography>:q.map(x=><Card variant="outlined" key={x.id}><CardContent><Typography sx={{fontWeight:800}}>{x.text}</Typography><Typography sx={{fontSize:12,color:'#64748b'}}>{x.question_type} · {x.difficulty} · {x.marks} mark(s)</Typography></CardContent></Card>)}
  {!loading&&!error&&!q.length&&<Alert severity="info">No questions yet. Create the first question above.</Alert>}
 </Stack>
}