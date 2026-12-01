import {useEffect,useRef,useState} from 'react';
import {Alert,Box,Button,Card,CardContent,Divider,Stack,TextField,Typography} from '@mui/material';
import {SendRounded} from '@mui/icons-material';
import {api} from '../services';
import {createCommunicationLoadStartState,createCommunicationLoadFailure} from './communicationLoadState.js';
function unwrap(r:any){return r?.data?.data??r?.data??[]}
export default function CommunicationPage(){
 const [items,setItems]=useState<any[]>([]),[active,setActive]=useState<any>(),[messages,setMessages]=useState<any[]>([]),[body,setBody]=useState(''),[error,setError]=useState('');
 const [loading,setLoading]=useState(false),[loadingMessages,setLoadingMessages]=useState(false),[sending,setSending]=useState(false);
 const [errorScope,setErrorScope]=useState('list');
 const listSeq=useRef(0),messageSeq=useRef(0);
 async function load(){
  const seq=++listSeq.current;const start=createCommunicationLoadStartState();
  setItems(start.items);setLoading(start.loading);setError(start.error);setErrorScope(start.errorScope);
  try{const r=await api.get('/communication/conversations');if(seq===listSeq.current)setItems(unwrap(r))}
  catch(e:any){if(seq===listSeq.current){const failure=createCommunicationLoadFailure(e);setItems(failure.items);setError(failure.error);setErrorScope(failure.errorScope)}}
  finally{if(seq===listSeq.current)setLoading(false)}
 }
 async function open(id:string){
  const seq=++messageSeq.current;setError('');setErrorScope('messages');setLoadingMessages(true);setMessages([]);
  const selected=items.find(x=>x.id===id);if(selected)setActive(selected);
  try{const r=await api.get('/communication/conversations/'+id+'/messages');if(seq!==messageSeq.current)return;setActive(selected||{id});setMessages(unwrap(r));await api.post('/communication/conversations/'+id+'/read')}
  catch(e:any){if(seq===messageSeq.current){setError(e?.response?.data?.message||'Unable to open conversation');setErrorScope('messages')}}
  finally{if(seq===messageSeq.current)setLoadingMessages(false)}
 }
 async function send(){
  if(sending||!active||!body.trim())return;setSending(true);setError('');
  try{await api.post('/communication/conversations/'+active.id+'/messages',{body});setBody('');await open(active.id);await load()}
  catch(e:any){setError(e?.response?.data?.message||'Unable to send message')}
  finally{setSending(false)}
 }
 useEffect(()=>{load();return()=>{listSeq.current++;messageSeq.current++}},[]);
 return <Box sx={{display:'grid',gridTemplateColumns:{xs:'1fr',md:'320px 1fr'},gap:2,height:'calc(100vh - 180px)',minHeight:500}}>
  {error&&<Alert severity="error" sx={{gridColumn:'1 / -1'}} action={<Button color="inherit" size="small" onClick={()=>errorScope==='messages'&&active?open(active.id):load()}>Retry</Button>}>{error}</Alert>}
  <Card variant="outlined" sx={{borderRadius:3,overflow:'auto'}}><CardContent><Typography sx={{fontWeight:900,mb:1}}>Messages</Typography>{loading&&!items.length?<Typography sx={{py:5,color:'#64748b',fontSize:13}}>Loading conversations…</Typography>:!items.length?<Typography sx={{py:5,color:'#64748b',fontSize:13}}>No conversations yet.</Typography>:items.map(x=><Box key={x.id} onClick={()=>open(x.id)} sx={{p:1.5,borderRadius:2,cursor:'pointer',bgcolor:active?.id===x.id?'#eef6ff':'transparent','&:hover':{bgcolor:'#f5f7fb'}}}><Typography sx={{fontWeight:800,fontSize:14}}>{x.title||x.type}</Typography><Typography sx={{fontSize:11,color:'#64748b'}}>{x.member_count||0} members · {x.last_message_at?new Date(x.last_message_at).toLocaleString():'No messages'}</Typography></Box>)}</CardContent></Card>
  <Card variant="outlined" sx={{borderRadius:3,display:'flex',flexDirection:'column'}}>{!active?<Box sx={{m:'auto',textAlign:'center',p:4}}><Typography sx={{fontWeight:900}}>Select a conversation</Typography><Typography sx={{color:'#64748b',fontSize:13}}>Internal communication stays inside the institute workspace.</Typography></Box>:<><CardContent sx={{pb:1}}><Typography sx={{fontWeight:900}}>{active.title||active.type}</Typography></CardContent><Divider/><Box sx={{flex:1,overflow:'auto',p:2}}>{loadingMessages?<Typography color="text.secondary">Loading messages…</Typography>:!messages.length?<Typography color="text.secondary">No messages yet. Send the first message.</Typography>:messages.map(m=><Box key={m.id} sx={{mb:1.5}}><Typography sx={{fontSize:10,fontWeight:800,color:'#64748b'}}>{m.sender_email} · {new Date(m.created_at).toLocaleString()}</Typography><Typography sx={{fontSize:14,whiteSpace:'pre-wrap'}}>{m.body}</Typography></Box>)}</Box><CardContent><Stack direction="row" spacing={1}><TextField fullWidth size="small" multiline maxRows={5} placeholder="Write a message…" value={body} onChange={e=>setBody(e.target.value)} onKeyDown={e=>{if(e.key==='Enter'&&!e.shiftKey&&!sending){e.preventDefault();send()}}}/><Button variant="contained" onClick={send} disabled={!body.trim()||sending||loadingMessages}>{sending?'Sending…':<SendRounded/>}</Button></Stack></CardContent></>}</Card>
 </Box>
}
