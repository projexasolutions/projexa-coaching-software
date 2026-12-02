package com.projexa.coaching.timetable.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/timetable")
public class TimetableController {
  private static final String RESOURCE_LOCK_SQL = "select pg_advisory_xact_lock(hashtext(?),hashtext(?))";
  private final JdbcTemplate db;

  public TimetableController(JdbcTemplate db){this.db=db;}

  @GetMapping
  @PreAuthorize("hasAuthority('timetable.manage') or hasAuthority('dashboard.read')")
  public List<Map<String,Object>> list(@RequestParam(required=false) UUID batchId,
                                        @RequestParam(required=false) Integer dayOfWeek){
    UUID t=TenantContextHolder.getRequired();
    StringBuilder sql=new StringBuilder("""
      select te.id,te.batch_id,te.subject_id,te.teacher_id,te.classroom_id,
             te.day_of_week,te.start_time,te.end_time,
             b.name batch_name,coalesce(s.name,'General') subject_name,
             concat_ws(' ',th.first_name,th.last_name) teacher_name,
             c.name classroom_name
      from timetable_entries te
      join batches b on b.id=te.batch_id and b.tenant_id=te.tenant_id
      left join subjects s on s.id=te.subject_id and s.tenant_id=te.tenant_id
      left join teachers th on th.id=te.teacher_id and th.tenant_id=te.tenant_id
      left join classrooms c on c.id=te.classroom_id and c.tenant_id=te.tenant_id
      where te.tenant_id=?
      """);
    List<Object> args=new ArrayList<>(); args.add(t);
    if(batchId!=null){sql.append(" and te.batch_id=?");args.add(batchId);}
    if(dayOfWeek!=null){validateDay(dayOfWeek);sql.append(" and te.day_of_week=?");args.add(dayOfWeek);}
    sql.append(" order by te.day_of_week,te.start_time");
    return db.queryForList(sql.toString(),args.toArray());
  }

  @GetMapping("/resources")
  @PreAuthorize("hasAuthority('timetable.manage') or hasAuthority('dashboard.read')")
  public Map<String,Object> resources(){
    UUID t=TenantContextHolder.getRequired();
    return Map.of(
      "batches",db.queryForList("select id,name from batches where tenant_id=? and status='ACTIVE' order by name",t),
      "subjects",db.queryForList("select id,name from subjects where tenant_id=? and active=true order by name",t),
      "teachers",db.queryForList("select id,concat_ws(' ',first_name,last_name) name from teachers where tenant_id=? and status='ACTIVE' order by first_name,last_name",t),
      "classrooms",db.queryForList("select id,name from classrooms where tenant_id=? and active=true order by name",t)
    );
  }

  @GetMapping("/week")
  @PreAuthorize("hasAuthority('timetable.manage') or hasAuthority('dashboard.read')")
  public List<Map<String,Object>> week(@RequestParam UUID batchId){
    UUID t=TenantContextHolder.getRequired(); requireBatch(t,batchId);
    return list(batchId,null);
  }

  @PostMapping
  @PreAuthorize("hasAuthority('timetable.manage')")
  @org.springframework.transaction.annotation.Transactional
  public Map<String,Object> create(@RequestBody EntryRequest r){
    UUID t=TenantContextHolder.getRequired();
    validate(r);
    requireBatchLocked(t,r.batchId());
    validateReferences(t,r);
    lockConflictResources(t,r);
    ensureNoConflict(t,r,null);
    UUID id=UUID.randomUUID();
    db.update("""
      insert into timetable_entries
      (id,tenant_id,batch_id,subject_id,teacher_id,classroom_id,day_of_week,start_time,end_time)
      values(?,?,?,?,?,?,?,?,?)
      """,id,t,r.batchId(),r.subjectId(),r.teacherId(),r.classroomId(),r.dayOfWeek(),r.startTime(),r.endTime());
    return get(id,t);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAuthority('timetable.manage')")
  @org.springframework.transaction.annotation.Transactional
  public Map<String,Object> update(@PathVariable UUID id,@RequestBody EntryRequest r){
    UUID t=TenantContextHolder.getRequired();
    if(db.queryForList("select id from timetable_entries where id=? and tenant_id=? for update",UUID.class,id,t).isEmpty())
      throw new IllegalArgumentException("Timetable entry not found");
    validate(r);
    requireBatchLocked(t,r.batchId());
    validateReferences(t,r);
    lockConflictResources(t,r);
    ensureNoConflict(t,r,id);
    db.update("""
      update timetable_entries set batch_id=?,subject_id=?,teacher_id=?,classroom_id=?,
      day_of_week=?,start_time=?,end_time=? where id=? and tenant_id=?
      """,r.batchId(),r.subjectId(),r.teacherId(),r.classroomId(),r.dayOfWeek(),r.startTime(),r.endTime(),id,t);
    return get(id,t);
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("hasAuthority('timetable.manage')")
  public Map<String,Object> delete(@PathVariable UUID id){
    UUID t=TenantContextHolder.getRequired();
    int deleted=db.update("delete from timetable_entries where id=? and tenant_id=?",id,t);
    if(deleted!=1) throw new IllegalArgumentException("Timetable entry not found");
    return Map.of("deleted",true);
  }

  private void validate(EntryRequest r){
    if(r==null||r.batchId()==null||r.dayOfWeek()==null||r.startTime()==null||r.endTime()==null)
      throw new IllegalArgumentException("Batch, day, start time and end time are required");
    validateDay(r.dayOfWeek());
    if(!r.endTime().isAfter(r.startTime())) throw new IllegalArgumentException("End time must be after start time");
    if(r.subjectId()==null && r.teacherId()==null && r.classroomId()==null)
      throw new IllegalArgumentException("At least one of subject, teacher or classroom is required");
  }

  private void validateReferences(UUID t,EntryRequest r){
    if(r.subjectId()!=null){
      if(db.queryForList("select id from subjects where id=? and tenant_id=? and active=true for share",UUID.class,r.subjectId(),t).isEmpty())
        throw new IllegalArgumentException("Subject is invalid for this institute");
      if(db.queryForList("""
        select cs.id from class_subjects cs
        join batches b on b.tenant_id=cs.tenant_id and b.academic_year_id=cs.academic_year_id and b.class_id=cs.class_id
        where b.id=? and b.tenant_id=? and b.status='ACTIVE' and cs.subject_id=?
        for share of cs
        """,UUID.class,r.batchId(),t,r.subjectId()).isEmpty())
        throw new IllegalArgumentException("Subject is not assigned to this batch's class and academic year");
    }
    if(r.teacherId()!=null){
      if(db.queryForList("select id from teachers where id=? and tenant_id=? and status='ACTIVE' for share",UUID.class,r.teacherId(),t).isEmpty())
        throw new IllegalArgumentException("Teacher is not active for this institute");
      if(db.queryForList("""
        select teacher_id from teacher_batch_assignments
        where teacher_id=? and batch_id=? for share
        """,UUID.class,r.teacherId(),r.batchId()).isEmpty())
        throw new IllegalArgumentException("Teacher is not assigned to this active batch");
    }
    if(r.teacherId()!=null && r.subjectId()!=null
        && db.queryForList("""
          select teacher_id from teacher_subjects where teacher_id=? and subject_id=? for share
          """,UUID.class,r.teacherId(),r.subjectId()).isEmpty())
      throw new IllegalArgumentException("Teacher is not assigned to this subject");
    if(r.classroomId()!=null
        && db.queryForList("select id from classrooms where id=? and tenant_id=? and active=true for share",UUID.class,r.classroomId(),t).isEmpty())
      throw new IllegalArgumentException("Classroom is invalid for this institute");
  }

  private void lockConflictResources(UUID t,EntryRequest r){
    List<String> keys=new ArrayList<>();
    keys.add("BATCH:"+r.batchId());
    if(r.teacherId()!=null) keys.add("TEACHER:"+r.teacherId());
    if(r.classroomId()!=null) keys.add("CLASSROOM:"+r.classroomId());
    keys.sort(String::compareTo);
    for(String key:keys)
      db.query(RESOURCE_LOCK_SQL,(RowCallbackHandler)rs->{},t.toString(),key);
  }

  private void ensureNoConflict(UUID t,EntryRequest r,UUID currentId){
    String exclusion=currentId==null?"":" and te.id<>?";
    if(r.teacherId()!=null){
      List<Object> a=new ArrayList<>(List.of(t,r.teacherId(),r.dayOfWeek(),r.endTime(),r.startTime()));
      if(currentId!=null)a.add(currentId);
      if(count("select count(*) from timetable_entries te where te.tenant_id=? and te.teacher_id=? and te.day_of_week=? and te.start_time < ? and te.end_time > ?"+exclusion,a.toArray())>0)
        throw new IllegalArgumentException("Teacher has a timetable conflict");
    }
    List<Object> b=new ArrayList<>(List.of(t,r.batchId(),r.dayOfWeek(),r.endTime(),r.startTime()));
    if(currentId!=null)b.add(currentId);
    if(count("select count(*) from timetable_entries te where te.tenant_id=? and te.batch_id=? and te.day_of_week=? and te.start_time < ? and te.end_time > ?"+exclusion,b.toArray())>0)
      throw new IllegalArgumentException("Batch has a timetable conflict");
    if(r.classroomId()!=null){
      List<Object> a=new ArrayList<>(List.of(t,r.classroomId(),r.dayOfWeek(),r.endTime(),r.startTime()));
      if(currentId!=null)a.add(currentId);
      if(count("select count(*) from timetable_entries te where te.tenant_id=? and te.classroom_id=? and te.day_of_week=? and te.start_time < ? and te.end_time > ?"+exclusion,a.toArray())>0)
        throw new IllegalArgumentException("Classroom has a timetable conflict");
    }
  }

  private void requireBatch(UUID t,UUID id){
    if(count("select count(*) from batches where id=? and tenant_id=? and status='ACTIVE'",id,t)==0)
      throw new IllegalArgumentException("Batch is invalid for this institute");
  }

  private void requireBatchLocked(UUID t,UUID id){
    List<Map<String,Object>> rows=db.queryForList("""
      select b.id,b.academic_year_id,b.class_id,b.stream_id
      from batches b join academic_years ay on ay.id=b.academic_year_id and ay.tenant_id=b.tenant_id
      join classes c on c.id=b.class_id and c.tenant_id=b.tenant_id
      where b.id=? and b.tenant_id=? and b.status='ACTIVE' and ay.status='ACTIVE' and c.active=true
        and (b.stream_id is null or exists(select 1 from streams st where st.id=b.stream_id and st.tenant_id=b.tenant_id and st.active=true))
        and (b.stream_id is null or exists(select 1 from class_streams cs where cs.tenant_id=b.tenant_id and cs.academic_year_id=b.academic_year_id and cs.class_id=b.class_id and cs.stream_id=b.stream_id))
      for update of b,ay,c
      """,id,t);
    if(rows.isEmpty()) throw new IllegalArgumentException("Batch or its academic resources are inactive or invalid for this institute");
    UUID streamId=(UUID)rows.get(0).get("stream_id");
    if(streamId!=null){
      if(db.queryForList("select id from streams where id=? and tenant_id=? and active=true for update",UUID.class,streamId,t).isEmpty())
        throw new IllegalArgumentException("Batch stream is inactive or invalid for this institute");
      if(db.queryForList("select id from class_streams where tenant_id=? and academic_year_id=? and class_id=? and stream_id=? for update",UUID.class,t,rows.get(0).get("academic_year_id"),rows.get(0).get("class_id"),streamId).isEmpty())
        throw new IllegalArgumentException("Batch stream is not configured for its class and academic year");
    }
  }

  private void validateDay(int d){if(d<1||d>7)throw new IllegalArgumentException("dayOfWeek must be between 1 and 7");}
  private int count(String sql,Object...args){Integer n=db.queryForObject(sql,Integer.class,args);return n==null?0:n;}
  private boolean exists(UUID id,UUID t){return count("select count(*) from timetable_entries where id=? and tenant_id=?",id,t)>0;}
  private Map<String,Object> get(UUID id,UUID t){
    return db.queryForMap("""
      select te.id,te.batch_id,te.subject_id,te.teacher_id,te.classroom_id,
      te.day_of_week,te.start_time,te.end_time,b.name batch_name,
      coalesce(s.name,'General') subject_name,concat_ws(' ',th.first_name,th.last_name) teacher_name,
      c.name classroom_name from timetable_entries te
      join batches b on b.id=te.batch_id and b.tenant_id=te.tenant_id
      left join subjects s on s.id=te.subject_id and s.tenant_id=te.tenant_id
      left join teachers th on th.id=te.teacher_id and th.tenant_id=te.tenant_id
      left join classrooms c on c.id=te.classroom_id and c.tenant_id=te.tenant_id
      where te.id=? and te.tenant_id=?
      """,id,t);
  }

  public record EntryRequest(UUID batchId,UUID subjectId,UUID teacherId,UUID classroomId,
                             Integer dayOfWeek,LocalTime startTime,LocalTime endTime){}
}
