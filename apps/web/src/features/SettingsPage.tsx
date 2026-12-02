import {useEffect,useState} from 'react';
import {Alert,Button,Card,CardContent,Stack,Switch,TextField,Typography,CircularProgress} from '@mui/material';
import {api} from '../services';
import {useAuth} from './auth/authStore';
import WhatsAppTemplatesPanel from './WhatsAppTemplatesPanel';
import WhatsAppMessagesPanel from './WhatsAppMessagesPanel';

export default function SettingsPage(){
 const session=useAuth(x=>x.session);
 const wAccess=Boolean(session?.permissions?.includes('whatsapp.settings.manage'));
 const [s,setS]=useState<any>({});
 const [e,setE]=useState('');
 const [ok,setOk]=useState(false);
 const [w,setW]=useState<any>({graphApiVersion:'v27.0'});
 const [wError,setWError]=useState('');
 const [wOk,setWOk]=useState('');
 const [wLoading,setWLoading]=useState(true);
 const [wBusy,setWBusy]=useState(false);
 const [wTestBusy,setWTestBusy]=useState(false);
 const [wDirty,setWDirty]=useState(false);
 const loadWhatsApp=async()=>{setWLoading(true);setWError('');try{const r=await api.get('/whatsapp/settings');setW(r?.data?.data??r?.data??{graphApiVersion:'v27.0'});setWDirty(false)}catch(x:any){setWError(x?.response?.data?.message||'Unable to load WhatsApp settings')}finally{setWLoading(false)}};
 useEffect(()=>{api.get('/settings').then(r=>setS(r?.data?.data??r?.data??{})).catch((x:any)=>setE(x?.response?.data?.message||'Unable to load settings'));if(wAccess)loadWhatsApp();else setWLoading(false)},[wAccess]);
 const set=(k:string,v:any)=>setS((x:any)=>({...x,[k]:v}));
 async function save(){try{await api.put('/settings',s);setOk(true);setTimeout(()=>setOk(false),2500)}catch(x:any){setE(x?.response?.data?.message||'Unable to save settings')}}
 const changeWhatsApp=(k:string,v:any)=>{setW((x:any)=>({...x,[k]:v}));setWDirty(true);setWError('');setWOk('')};
 async function saveWhatsApp(){setWBusy(true);setWError('');setWOk('');try{const r=await api.put('/whatsapp/settings',{phoneNumberId:w.phoneNumberId,businessAccountId:w.businessAccountId,graphApiVersion:w.graphApiVersion||'v27.0',accessToken:w.accessToken||'',appSecret:w.appSecret||'',webhookVerifyToken:w.webhookVerifyToken||'',enabled:Boolean(w.enabled)});const data=r?.data?.data??r?.data;setW({...data,accessToken:'',appSecret:'',webhookVerifyToken:''});setWDirty(false);setWOk('Configuration saved. Test the connection before enabling after any change.')}catch(x:any){setWError(x?.response?.data?.message||'Unable to save WhatsApp settings')}finally{setWBusy(false)}}
 async function testWhatsApp(){setWTestBusy(true);setWError('');setWOk('');try{const r=await api.post('/whatsapp/settings/test-connection');const data=r?.data?.data??r?.data;setW((x:any)=>({...x,...data}));if(data?.connectionStatus==='CONNECTED')setWOk('Meta connection check succeeded. No message was sent.');else setWError(data?.connectionError||'Connection check failed.')}catch(x:any){setWError(x?.response?.data?.message||'Connection check failed')}finally{setWTestBusy(false)}}
 return <Stack spacing={2.5}>
  {e&&<Alert severity="error">{e}</Alert>}{ok&&<Alert severity="success">Settings saved.</Alert>}
  <Card variant="outlined"><CardContent><Typography sx={{fontWeight:900,fontSize:20,mb:2}}>Institute Settings</Typography><Stack spacing={2}>
   <TextField label="Institute display name" value={s.instituteName||''} onChange={e=>set('instituteName',e.target.value)} fullWidth/>
   <TextField label="Support email" value={s.supportEmail||''} onChange={e=>set('supportEmail',e.target.value)} fullWidth/>
   <Stack direction="row" sx={{alignItems:'center',justifyContent:'space-between'}}><div><Typography sx={{fontWeight:800}}>Fee-based attendance restriction</Typography><Typography sx={{fontSize:12,color:'#64748b'}}>Block student self check-in when configured fees are overdue.</Typography></div><Switch checked={Boolean(s.feeAttendanceRestriction&&typeof s.feeAttendanceRestriction==='object'?s.feeAttendanceRestriction.enabled:s.feeAttendanceRestriction)} onChange={e=>setS((x:any)=>({...x,feeAttendanceRestriction:{...(x.feeAttendanceRestriction&&typeof x.feeAttendanceRestriction==='object'?x.feeAttendanceRestriction:{}),enabled:e.target.checked}}))}/></Stack>
   <Stack direction="row" sx={{alignItems:'center',justifyContent:'space-between'}}><div><Typography sx={{fontWeight:800}}>Show student ranks</Typography><Typography sx={{fontSize:12,color:'#64748b'}}>Controls rank visibility in published results.</Typography></div><Switch checked={typeof s.ranking?.visibility==='string'?s.ranking.visibility!=='HIDDEN':s.showRanks!==false} onChange={e=>setS((x:any)=>({...x,ranking:{...(x.ranking&&typeof x.ranking==='object'?x.ranking:{}),visibility:e.target.checked?'STUDENT_PARENT':'HIDDEN'}}))}/></Stack>
   <Button variant="contained" onClick={save}>Save Settings</Button>
  </Stack></CardContent></Card>
  {wAccess&&<Card variant="outlined"><CardContent><Stack spacing={2}>
   <Typography sx={{fontWeight:900,fontSize:20}}>WhatsApp Business Cloud API</Typography>
   <Alert severity="info">M1 settings only. This screen does not send messages. Credentials are encrypted server-side and never returned. Leave secret fields blank to retain saved values.</Alert>
   {wError&&<Alert severity="error">{wError}</Alert>}{wOk&&<Alert severity="success">{wOk}</Alert>}
   {wLoading?<CircularProgress size={24}/>:<>
    <Stack direction={{xs:'column',md:'row'}} spacing={2}><TextField label="Phone-number ID" value={w.phoneNumberId||''} onChange={e=>changeWhatsApp('phoneNumberId',e.target.value)} fullWidth/><TextField label="WhatsApp Business Account ID" value={w.businessAccountId||''} onChange={e=>changeWhatsApp('businessAccountId',e.target.value)} fullWidth/></Stack>
    <TextField label="Graph API version" helperText="Use a version supported by your Meta app." value={w.graphApiVersion||'v27.0'} onChange={e=>changeWhatsApp('graphApiVersion',e.target.value)}/>
    <TextField label="Access token" type="password" autoComplete="new-password" value={w.accessToken||''} onChange={e=>changeWhatsApp('accessToken',e.target.value)} placeholder={w.accessTokenConfigured?'Saved token — leave blank to retain':''}/>
    <TextField label="Meta app secret" type="password" autoComplete="new-password" value={w.appSecret||''} onChange={e=>changeWhatsApp('appSecret',e.target.value)} placeholder={w.appSecretConfigured?'Saved secret — leave blank to retain':''}/>
    <TextField label="Webhook verification token" type="password" autoComplete="new-password" value={w.webhookVerifyToken||''} onChange={e=>changeWhatsApp('webhookVerifyToken',e.target.value)} placeholder={w.webhookVerifyTokenConfigured?'Saved token — leave blank to retain':''}/>
    <Stack direction="row" spacing={1} alignItems="center"><Typography fontWeight={700}>Integration enabled</Typography><Switch checked={Boolean(w.enabled)} onChange={e=>changeWhatsApp('enabled',e.target.checked)}/></Stack>
    <Stack direction={{xs:'column',sm:'row'}} spacing={1}><Button variant="contained" disabled={wBusy||wTestBusy} onClick={saveWhatsApp}>Save configuration</Button><Button variant="outlined" disabled={wBusy||wTestBusy||wDirty||!w.configured} onClick={testWhatsApp}>{wTestBusy?'Testing…':'Test connection'}</Button><Button variant="text" disabled={wBusy||wTestBusy} onClick={loadWhatsApp}>Reload</Button></Stack>
   </>}
   <Typography variant="body2" color="text.secondary">Status: {w.connectionStatus||'NOT_CONFIGURED'}{w.verifiedName&&' · '+w.verifiedName}{w.verifiedPhoneNumber&&' · '+w.verifiedPhoneNumber}</Typography>
   <Typography variant="caption" color="text.secondary">Production setup requires a Meta Business account, registered phone, app approval and webhook configuration. Set WHATSAPP_ENCRYPTION_KEY on the API server before saving credentials.</Typography>
  </Stack></CardContent></Card>}
  <WhatsAppTemplatesPanel/>
  <WhatsAppMessagesPanel/>
 </Stack>
}