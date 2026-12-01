import {useCallback,useEffect,useReducer} from 'react';
import {Alert,Button,Card,CardContent,Stack,Table,TableBody,TableCell,TableHead,TableRow,Typography} from '@mui/material';
import {api} from '../services';
import {createReportsInitialState,reportsLoadReducer,unwrapReportsResponse} from './reportsLoadState.js';

export default function ReportsPage(){
  const [state,dispatch]=useReducer(reportsLoadReducer,undefined,createReportsInitialState);
  const loadDashboard=useCallback(()=>{
    dispatch({type:'dashboard-start'});
    api.get('/reports/dashboard')
      .then(response=>dispatch({type:'dashboard-success',data:unwrapReportsResponse(response,null)}))
      .catch(error=>dispatch({type:'dashboard-failure',error}));
  },[]);
  const loadAttendance=useCallback(()=>{
    dispatch({type:'attendance-start'});
    api.get('/reports/attendance')
      .then(response=>dispatch({type:'attendance-success',data:unwrapReportsResponse(response,[])}))
      .catch(error=>dispatch({type:'attendance-failure',error}));
  },[]);
  useEffect(()=>{loadDashboard();loadAttendance();},[loadDashboard,loadAttendance]);

  const d=state.dashboard;
  const a=state.attendance;
  const cards=d?[
    ['Students',d.students?.active??0],
    ['Billed','₹'+Number(d.fees?.billed||0).toLocaleString('en-IN')],
    ['Collected','₹'+Number(d.fees?.collected||0).toLocaleString('en-IN')],
    ['Outstanding','₹'+Number(d.fees?.outstanding||0).toLocaleString('en-IN')],
    ['Admissions',d.admissions?.converted??0],
  ]:[];

  return <Stack spacing={2.5}>
    <Typography variant="h5" sx={{fontWeight:900}}>Reports</Typography>
    <Card variant="outlined"><CardContent>
      <Typography sx={{fontWeight:900,mb:1}}>Dashboard Report</Typography>
      {state.dashboardLoading&&<Alert severity="info">Loading dashboard report…</Alert>}
      {state.dashboardError&&<Alert severity="error" action={<Button size="small" onClick={loadDashboard}>Retry</Button>}>{state.dashboardError}</Alert>}
      {d&&<div style={{display:'grid',gridTemplateColumns:'repeat(auto-fit,minmax(180px,1fr))',gap:16}}>
        {cards.map(([label,value])=><Card variant="outlined" key={String(label)}><CardContent>
          <Typography sx={{fontSize:12,color:'#64748b'}}>{label}</Typography>
          <Typography sx={{fontSize:24,fontWeight:900}}>{value}</Typography>
        </CardContent></Card>)}
      </div>}
    </CardContent></Card>
    <Card variant="outlined"><CardContent>
      <Typography sx={{fontWeight:900,mb:1}}>Attendance Report</Typography>
      {state.attendanceLoading&&<Alert severity="info">Loading attendance report…</Alert>}
      {state.attendanceError&&<Alert severity="error" action={<Button size="small" onClick={loadAttendance}>Retry</Button>}>{state.attendanceError}</Alert>}
      {!state.attendanceLoading&&!state.attendanceError&&a.length===0&&<Alert severity="info">No attendance records for closed sessions yet.</Alert>}
      {!state.attendanceLoading&&!state.attendanceError&&a.length>0&&<Table size="small">
        <TableHead><TableRow><TableCell>Student</TableCell><TableCell>Admission No.</TableCell><TableCell>Present + Late</TableCell><TableCell>Total</TableCell><TableCell>Rate</TableCell></TableRow></TableHead>
        <TableBody>{a.map(x=>{const total=Number(x.total||0);const present=Number(x.present||0);const rate=total?Math.round(present/total*100):0;return <TableRow key={x.id}>
          <TableCell>{x.first_name} {x.last_name||''}</TableCell><TableCell>{x.admission_number}</TableCell><TableCell>{present}</TableCell><TableCell>{total}</TableCell><TableCell>{rate}%</TableCell>
        </TableRow>})}</TableBody>
      </Table>}
    </CardContent></Card>
  </Stack>;
}
