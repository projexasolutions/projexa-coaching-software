package com.projexa.coaching.attendance.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/attendance")
public class AttendanceController {
  private static final Set<String> STATUSES = Set.of("UNMARKED","PRESENT","ABSENT","LATE","LEAVE");
  private final JdbcTemplate db;
  private final ResourceAccess access;
  private final DomainEventPublisher eventPublisher;

  public AttendanceController(JdbcTemplate db, ResourceAccess access, DomainEventPublisher eventPublisher){this.db=db;this.access=access;this.eventPublisher=eventPublisher;}

  @GetMapping("/sessions")
  @PreAuthorize("hasAuthority('attendance.manage') or hasAuthority('dashboard.read')")
  public List<Map<String,Object>> sessions(@RequestParam UUID batchId,@RequestParam LocalDate date){
    UUID t=TenantContextHolder.getRequired();
    requireBatch(t,batchId);
    return db.queryForList("select s.id,s.batch_id,s.subject_id,s.teacher_id,s.session_date,s.start_time,s.end_time,s.status,b.name batch_name,coalesce(sub.name,'General') subject_name from attendance_sessions s join batches b on b.id=s.batch_id left join subjects sub on sub.id=s.subject_id where s.tenant_id=? and s.batch_id=? and s.session_date=? order by s.start_time nulls last",t,batchId,date);
  }

  @PostMapping("/sessions")
  @PreAuthorize("hasAuthority('attendance.manage')")
  @org.springframework.transaction.annotation.Transactional
  public Map<String,Object> createSession(@RequestBody SessionRequest req){
    UUID t=TenantContextHolder.getRequired();
    validateSession(req);
    requireBatchLocked(t,req.batchId());
    if(req.subjectId()!=null && count("select count(*) from subjects where id=? and tenant_id=? and active=true",req.subjectId(),t)==0) throw new IllegalArgumentException("Subject is invalid for this institute");
    if(req.subjectId()!=null && count("select count(*) from batches b join class_subjects cs on cs.tenant_id=b.tenant_id and cs.academic_year_id=b.academic_year_id and cs.class_id=b.class_id and cs.subject_id=? where b.id=? and b.tenant_id=? and b.status='ACTIVE'",req.subjectId(),req.batchId(),t)==0) throw new IllegalArgumentException("Subject is not assigned to this batch's class and academic year");
    if(req.teacherId()!=null && count("select count(*) from teacher_batch_assignments tba join teachers te on te.id=tba.teacher_id and te.tenant_id=? join batches b on b.id=tba.batch_id and b.tenant_id=? where tba.teacher_id=? and tba.batch_id=? and te.status='ACTIVE' and b.status='ACTIVE'",t,t,req.teacherId(),req.batchId())==0) throw new IllegalArgumentException("Teacher is not assigned to this active batch");
    if(req.subjectId()!=null && req.teacherId()!=null && count("select count(*) from teacher_subjects ts join teachers te on te.id=ts.teacher_id and te.tenant_id=? join subjects sub on sub.id=ts.subject_id and sub.tenant_id=? where ts.teacher_id=? and ts.subject_id=? and te.status='ACTIVE' and sub.active=true",t,t,req.teacherId(),req.subjectId())==0) throw new IllegalArgumentException("Teacher is not assigned to this subject");
    if(count("select count(*) from attendance_sessions where tenant_id=? and batch_id=? and session_date=? and coalesce(subject_id,'00000000-0000-0000-0000-000000000000')=coalesce(?, '00000000-0000-0000-0000-000000000000') and coalesce(start_time,'00:00:00')=coalesce(?,'00:00:00')",t,req.batchId(),req.sessionDate(),req.subjectId(),req.startTime())>0)
      throw new IllegalArgumentException("An attendance session already exists for this batch, date, subject and start time");
    UUID id=UUID.randomUUID();
    db.update("insert into attendance_sessions(id,tenant_id,batch_id,subject_id,teacher_id,session_date,start_time,end_time,status) values(?,?,?,?,?,?,?,?,?)",id,t,req.batchId(),req.subjectId(),req.teacherId(),req.sessionDate(),req.startTime(),req.endTime(),"OPEN");
    return session(id,t);
  }

  @GetMapping("/sessions/{sessionId}/records")
  @PreAuthorize("hasAuthority('attendance.manage') or hasAuthority('dashboard.read')")
  public List<Map<String,Object>> records(@PathVariable UUID sessionId){
    UUID t=TenantContextHolder.getRequired();
    UUID batchId=batchId(sessionId,t);
    return db.queryForList("select st.id student_id,st.admission_number,st.first_name,st.last_name,coalesce(ar.status,'UNMARKED') status,ar.marked_at from students st join enrollments e on e.student_id=st.id and e.tenant_id=st.tenant_id and e.status='ACTIVE' left join attendance_records ar on ar.student_id=st.id and ar.session_id=? and ar.tenant_id=st.tenant_id where st.tenant_id=? and st.status='ACTIVE' and e.batch_id=? order by st.first_name,st.last_name",sessionId,t,batchId);
  }

  @GetMapping("/sessions/{sessionId}/summary")
  @PreAuthorize("hasAuthority('attendance.manage') or hasAuthority('dashboard.read')")
  public Map<String,Object> summary(@PathVariable UUID sessionId){
    UUID t=TenantContextHolder.getRequired();
    UUID batchId=batchId(sessionId,t);
    Map<String,Object> r=db.queryForMap("select count(*) total,count(*) filter(where coalesce(ar.status,'UNMARKED')='PRESENT') present,count(*) filter(where coalesce(ar.status,'UNMARKED')='ABSENT') absent,count(*) filter(where coalesce(ar.status,'UNMARKED')='LATE') late,count(*) filter(where coalesce(ar.status,'UNMARKED')='LEAVE') leave,count(*) filter(where coalesce(ar.status,'UNMARKED')='UNMARKED') unmarked from enrollments e join students st on st.id=e.student_id and st.tenant_id=e.tenant_id left join attendance_records ar on ar.session_id=? and ar.student_id=st.id and ar.tenant_id=? where e.tenant_id=? and e.batch_id=? and e.status='ACTIVE' and st.status='ACTIVE'",sessionId,t,t,batchId);
    return r;
  }

  @GetMapping("/batch/{batchId}/summary")
  @PreAuthorize("hasAuthority('attendance.manage') or hasAuthority('dashboard.read')")
  public Map<String,Object> batchSummary(@PathVariable UUID batchId,@RequestParam(defaultValue="30") int days){
    UUID t=TenantContextHolder.getRequired(); requireBatch(t,batchId);
    int safeDays=Math.max(1,Math.min(days,366));
    return db.queryForMap("select count(distinct s.id) sessions,count(distinct st.id) students,count(st.id) total,count(ar.id) filter(where ar.status in ('PRESENT','ABSENT','LATE','LEAVE')) marked,count(ar.id) filter(where ar.status='PRESENT') present,count(ar.id) filter(where ar.status='ABSENT') absent,count(ar.id) filter(where ar.status='LATE') late,count(ar.id) filter(where ar.status='LEAVE') leave,coalesce(round(100.0*count(ar.id) filter(where ar.status in ('PRESENT','LATE'))/nullif(count(st.id),0),2),0) attendance_percentage from attendance_sessions s left join enrollments e on e.tenant_id=s.tenant_id and e.batch_id=s.batch_id and e.status='ACTIVE' left join students st on st.id=e.student_id and st.tenant_id=e.tenant_id and st.status='ACTIVE' left join attendance_records ar on ar.tenant_id=s.tenant_id and ar.session_id=s.id and ar.student_id=st.id where s.tenant_id=? and s.batch_id=? and s.session_date>=current_date-?::int",t,batchId,safeDays);
  }

  @PostMapping("/sessions/{sessionId}/close")
  @PreAuthorize("hasAuthority('attendance.manage')")
  @org.springframework.transaction.annotation.Transactional
  public Map<String,Object> close(@PathVariable UUID sessionId){
    UUID t=TenantContextHolder.getRequired();
    UUID batch=batchId(sessionId,t);
    int updated=db.update("update attendance_sessions set status='CLOSED' where id=? and tenant_id=? and status='OPEN'",sessionId,t);
    if(updated==0) throw new IllegalArgumentException("Attendance session is not open or was not found");

    Map<String,Object> closed=session(sessionId,t);
    Map<String,Object> counts=db.queryForMap(
      "select count(*) total,count(*) filter(where coalesce(ar.status,'UNMARKED')='PRESENT') present,"+
      "count(*) filter(where coalesce(ar.status,'UNMARKED')='ABSENT') absent,"+
      "count(*) filter(where coalesce(ar.status,'UNMARKED')='LATE') late,"+
      "count(*) filter(where coalesce(ar.status,'UNMARKED')='LEAVE') leave,"+
      "count(*) filter(where coalesce(ar.status,'UNMARKED')='UNMARKED') unmarked "+
      "from enrollments e join students st on st.id=e.student_id and st.tenant_id=e.tenant_id "+
      "left join attendance_records ar on ar.tenant_id=e.tenant_id and ar.session_id=? and ar.student_id=st.id "+
      "where e.tenant_id=? and e.batch_id=? and e.status='ACTIVE' and st.status='ACTIVE'",sessionId,t,batch);
    Map<String,Object> sessionPayload=new LinkedHashMap<>();
    sessionPayload.put("sessionId",sessionId);
    sessionPayload.put("batchId",batch);
    sessionPayload.put("subjectId",closed.get("subject_id"));
    sessionPayload.put("sessionDate",String.valueOf(closed.get("session_date")));
    sessionPayload.put("status","CLOSED");
    sessionPayload.put("counts",counts);
    eventPublisher.publish(new DomainEvent(UUID.randomUUID().toString(),t,"ATTENDANCE_SESSION","attendance.session.closed",sessionId,sessionPayload));

    List<Map<String,Object>> marked=db.queryForList(
      "select ar.id attendance_record_id,ar.student_id,ar.status from attendance_records ar "+
      "join enrollments e on e.tenant_id=ar.tenant_id and e.student_id=ar.student_id and e.batch_id=? and e.status='ACTIVE' "+
      "join students st on st.id=ar.student_id and st.tenant_id=ar.tenant_id and st.status='ACTIVE' "+
      "where ar.tenant_id=? and ar.session_id=? and ar.status in ('ABSENT','LATE') order by ar.student_id",batch,t,sessionId);
    for(Map<String,Object> record:marked){
      String status=String.valueOf(record.get("status"));
      Map<String,Object> payload=new LinkedHashMap<>();
      payload.put("attendanceRecordId",record.get("attendance_record_id"));
      payload.put("sessionId",sessionId);
      payload.put("batchId",batch);
      payload.put("studentId",record.get("student_id"));
      payload.put("subjectId",closed.get("subject_id"));
      payload.put("sessionDate",String.valueOf(closed.get("session_date")));
      payload.put("status",status);
      String eventType="ABSENT".equals(status)?"attendance.absent":"attendance.late";
      eventPublisher.publish(new DomainEvent(UUID.randomUUID().toString(),t,"ATTENDANCE_RECORD",eventType,(UUID)record.get("attendance_record_id"),payload));
    }
    return closed;
  }

  @PostMapping("/sessions/{sessionId}/records/bulk")
  @PreAuthorize("hasAuthority('attendance.manage')")
  @org.springframework.transaction.annotation.Transactional
  public Map<String,Object> bulk(@PathVariable UUID sessionId,@RequestBody BulkRequest req){
    UUID t=TenantContextHolder.getRequired(); UUID batchId=batchId(sessionId,t); ensureOpen(sessionId,t);
    if(req==null || req.records()==null || req.records().isEmpty()) throw new IllegalArgumentException("Attendance records are required");
    Set<UUID> seen=new HashSet<>();
    for(RecordItem item:req.records()){
      if(item!=null && item.studentId()!=null && !seen.add(item.studentId()))
        throw new IllegalArgumentException("Duplicate student in attendance payload: "+item.studentId());
      if(item==null || item.studentId()==null) throw new IllegalArgumentException("Student id is required");
      String status=normalizeStatus(item.status());
      if(count("select count(*) from enrollments e join students s on s.id=e.student_id and s.tenant_id=e.tenant_id and s.status='ACTIVE' where e.tenant_id=? and e.student_id=? and e.batch_id=? and e.status='ACTIVE'",t,item.studentId(),batchId)==0)
        throw new IllegalArgumentException("Student is not actively enrolled in this batch: "+item.studentId());
      int written=db.update("insert into attendance_records(id,tenant_id,session_id,student_id,status,marked_at) values(?,?,?,?,?,now()) on conflict(session_id,student_id) do update set status=excluded.status,marked_at=now() where attendance_records.tenant_id=excluded.tenant_id",UUID.randomUUID(),t,sessionId,item.studentId(),status);
      if(written==0) throw new IllegalArgumentException("Attendance record is not in this institute: "+item.studentId());
    }
    return Map.of("updated",req.records().size());
  }

  @PostMapping("/sessions/{sessionId}/check-in")
  @PreAuthorize("hasRole('STUDENT') or hasRole('INSTITUTE_OWNER') or hasRole('INSTITUTE_ADMIN')")
  @org.springframework.transaction.annotation.Transactional
  public Map<String,Object> checkIn(@PathVariable UUID sessionId,@RequestBody CheckIn req,Authentication auth){
    UUID t=TenantContextHolder.getRequired(); UUID batchId=batchId(sessionId,t); ensureOpen(sessionId,t);
    if(req==null || req.studentId()==null) throw new IllegalArgumentException("Student id is required");
    access.requireOwnStudent(t,req.studentId(),auth);
    if(count("select count(*) from enrollments e join students s on s.id=e.student_id and s.tenant_id=e.tenant_id and s.status='ACTIVE' where e.tenant_id=? and e.student_id=? and e.batch_id=? and e.status='ACTIVE'",t,req.studentId(),batchId)==0) throw new IllegalArgumentException("Student is not enrolled in this batch");
    if(isRestricted(req.studentId(),t)) return Map.of("allowed",false,"code","FEE_OVERDUE","message","Attendance self check-in is restricted until outstanding fees are cleared");
    int written=db.update("insert into attendance_records(id,tenant_id,session_id,student_id,status,marked_at) values(?,?,?,?,?,now()) on conflict(session_id,student_id) do update set status=excluded.status,marked_at=now() where attendance_records.tenant_id=excluded.tenant_id and attendance_records.status in ('UNMARKED','PRESENT')",UUID.randomUUID(),t,sessionId,req.studentId(),"PRESENT");
    if(written==0) throw new IllegalArgumentException("Attendance check-in was not accepted for this record");
    return Map.of("allowed",true,"status","PRESENT");
  }

  private void validateSession(SessionRequest r){
    if(r==null || r.batchId()==null || r.sessionDate()==null) throw new IllegalArgumentException("Batch and session date are required");
    if(r.startTime()!=null && r.endTime()!=null && !r.endTime().isAfter(r.startTime())) throw new IllegalArgumentException("End time must be after start time");
  }
  private String normalizeStatus(String s){if(s==null)throw new IllegalArgumentException("Invalid attendance status");String normalized=s.trim().toUpperCase(Locale.ROOT);if(!STATUSES.contains(normalized))throw new IllegalArgumentException("Invalid attendance status");return normalized;}
  private void requireBatch(UUID t,UUID batchId){if(batchId==null || count("select count(*) from batches where id=? and tenant_id=? and status='ACTIVE'",batchId,t)==0) throw new IllegalArgumentException("Batch is invalid for this institute");}
  private void requireBatchLocked(UUID t,UUID batchId){
    UUID locked=db.query("""
      select b.id from batches b
      join academic_years ay on ay.id=b.academic_year_id and ay.tenant_id=b.tenant_id
      join classes c on c.id=b.class_id and c.tenant_id=b.tenant_id
      left join streams st on st.id=b.stream_id and st.tenant_id=b.tenant_id
      where b.id=? and b.tenant_id=? and b.status='ACTIVE' and ay.status='ACTIVE' and c.active=true
        and (b.stream_id is null or st.active=true)
      for update of b, ay, c
      """,rs->rs.next()?rs.getObject(1,UUID.class):null,batchId,t);
    if(locked==null)throw new IllegalArgumentException("Batch or academic resources are inactive");

    // Stream is on the nullable side of the LEFT JOIN above, so PostgreSQL
    // cannot include it in that FOR UPDATE clause. Lock it separately after
    // the batch/academic rows; StreamService uses the same stream-row lock.
    UUID streamId=db.query("select stream_id from batches where id=? and tenant_id=?",
      rs->rs.next()?rs.getObject(1,UUID.class):null,batchId,t);
    if(streamId!=null){
      UUID lockedStream=db.query("""
        select id from streams
        where id=? and tenant_id=? and active=true
        for update
        """,rs->rs.next()?rs.getObject(1,UUID.class):null,streamId,t);
      if(lockedStream==null)throw new IllegalArgumentException("Batch or academic resources are inactive");
    }
  }
  private int count(String sql,Object... args){Integer n=db.queryForObject(sql,Integer.class,args);return n==null?0:n;}
  private UUID batchId(UUID sessionId,UUID t){try{return db.queryForObject("select batch_id from attendance_sessions where id=? and tenant_id=?",UUID.class,sessionId,t);}catch(Exception e){throw new IllegalArgumentException("Attendance session not found");}}
  private Map<String,Object> session(UUID id,UUID t){return db.queryForMap("select id,batch_id,subject_id,teacher_id,session_date,start_time,end_time,status from attendance_sessions where id=? and tenant_id=?",id,t);}
  private void ensureOpen(UUID id,UUID t){String status=db.queryForObject("select status from attendance_sessions where id=? and tenant_id=? for update",String.class,id,t);if(!"OPEN".equalsIgnoreCase(status))throw new IllegalArgumentException("Attendance session is closed");}
  private boolean isRestricted(UUID student,UUID t){
    try{
      Boolean enabled=db.query("select coalesce((settings->'feeAttendanceRestriction'->>'enabled')::boolean,false) from tenant_settings where tenant_id=?",rs -> rs.next()?rs.getBoolean(1):false,t);
      if(!Boolean.TRUE.equals(enabled)) return false;
      Integer manual=db.queryForObject("select count(*) from student_attendance_restrictions where tenant_id=? and student_id=? and active=true",Integer.class,t,student);
      if(manual!=null&&manual>0)return true;
      Integer overdue=db.queryForObject("select count(*) from invoices where tenant_id=? and student_id=? and status in ('UNPAID','PARTIALLY_PAID') and due_date<current_date",Integer.class,t,student);
      return overdue!=null&&overdue>0;
    }catch(Exception e){throw new IllegalStateException("Unable to verify attendance restriction policy",e);}
  }
  public record SessionRequest(UUID batchId,UUID subjectId,UUID teacherId,LocalDate sessionDate,LocalTime startTime,LocalTime endTime){}
  public record RecordItem(UUID studentId,String status){}
  public record BulkRequest(List<RecordItem> records){}
  public record CheckIn(UUID studentId){}
}
