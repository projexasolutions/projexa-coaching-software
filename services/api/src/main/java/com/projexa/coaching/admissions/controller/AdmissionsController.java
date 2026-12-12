package com.projexa.coaching.admissions.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admissions")
public class AdmissionsController {
  private static final Set<String> STAGES=Set.of("ENQUIRY","COUNSELLING","DEMO","FOLLOW_UP","ADMITTED","LOST");
  private final JdbcTemplate db;
  public AdmissionsController(JdbcTemplate db){this.db=db;}

  @GetMapping("/leads")
  @PreAuthorize("hasAuthority('admissions.manage')")
  public List<Map<String,Object>> list(@RequestParam(required=false) String stage,@RequestParam(required=false) String search){
    UUID t=TenantContextHolder.getRequired(); String s=search==null?null:search.trim().toLowerCase(Locale.ROOT);
    String stageFilter=stage==null?null:stage(stage);
    return db.queryForList("""
      select l.*,u.email counsellor_email,
      (select count(*) from lead_activities a where a.tenant_id=l.tenant_id and a.lead_id=l.id) activity_count,
      (select min(f.due_at) from follow_ups f where f.tenant_id=l.tenant_id and f.lead_id=l.id and f.status='PENDING') next_follow_up
      from leads l left join users u on u.id=l.counsellor_user_id and u.tenant_id=l.tenant_id
      where l.tenant_id=? and (? is null or l.stage=?) and
      (? is null or lower(l.name) like ? or lower(coalesce(l.phone,'')) like ? or lower(coalesce(l.email,'')) like ?)
      order by l.updated_at desc
      """,t,stageFilter,stageFilter,s,s==null?null:"%"+s+"%",s==null?null:"%"+s+"%",s==null?null:"%"+s+"%");
  }

  @GetMapping("/funnel")
  @PreAuthorize("hasAuthority('admissions.manage') or hasAuthority('reports.read')")
  public Map<String,Object> funnel(){
    UUID t=TenantContextHolder.getRequired();
    return Map.of("stages",db.queryForList("select stage,count(*) count from leads where tenant_id=? group by stage order by stage",t),
      "sources",db.queryForList("select coalesce(source,'Unknown') source,count(*) count from leads where tenant_id=? group by source order by count desc",t),
      "conversion",db.queryForMap("select count(*) total,count(*) filter(where stage='ADMITTED') admitted,count(*) filter(where stage='LOST') lost from leads where tenant_id=?",t));
  }

  @GetMapping("/leads/{id}")
  @PreAuthorize("hasAuthority('admissions.manage')")
  public Map<String,Object> get(@PathVariable UUID id){
    UUID t=TenantContextHolder.getRequired(); return detail(t,id);
  }

  private Map<String,Object> detail(UUID t,UUID id){
    requireLead(t,id);
    return Map.of("lead",db.queryForMap("select * from leads where id=? and tenant_id=?",id,t),
      "activities",db.queryForList("select * from lead_activities where tenant_id=? and lead_id=? order by created_at desc",t,id),
      "followUps",db.queryForList("select * from follow_ups where tenant_id=? and lead_id=? order by due_at asc",t,id));
  }

  @PostMapping("/leads")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> create(@RequestBody Lead r){
    UUID t=TenantContextHolder.getRequired(); validate(r); UUID id=UUID.randomUUID();
    validateCounsellor(t,r.counsellorUserId());
    String next=stage(r.stage()); validateManualStage(next); validateLostReason(next,clean(r.lostReason()));
    db.update("insert into leads(id,tenant_id,name,phone,email,source,stage,counsellor_user_id,lost_reason) values(?,?,?,?,?,?,?,?,?)",
      id,t,r.name().trim(),clean(r.phone()),clean(r.email()),clean(r.source()),next,r.counsellorUserId(),clean(r.lostReason()));
    addActivity(t,id,r.counsellorUserId(),"CREATED","Lead created"); return detail(t,id);
  }

  @PutMapping("/leads/{id}")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> update(@PathVariable UUID id,@RequestBody Lead r){
    UUID t=TenantContextHolder.getRequired(); Map<String,Object> current=requireLeadForUpdate(t,id); validate(r); validateCounsellor(t,r.counsellorUserId());
    if("ADMITTED".equals(String.valueOf(current.get("stage")))) throw new IllegalArgumentException("Converted leads cannot be edited in Admissions");
    String next=stage(r.stage()); validateManualStage(next); validateLostReason(next,clean(r.lostReason()));
    db.update("update leads set name=?,phone=?,email=?,source=?,stage=?,counsellor_user_id=?,lost_reason=?,updated_at=now() where id=? and tenant_id=?",
      r.name().trim(),clean(r.phone()),clean(r.email()),clean(r.source()),next,r.counsellorUserId(),clean(r.lostReason()),id,t);
    addActivity(t,id,r.counsellorUserId(),"UPDATED","Lead details updated"); return detail(t,id);
  }

  @PostMapping("/leads/{id}/stage")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> move(@PathVariable UUID id,@RequestBody Map<String,String> req){
    UUID t=TenantContextHolder.getRequired(); Map<String,Object> current=requireLeadForUpdate(t,id);
    if("ADMITTED".equals(String.valueOf(current.get("stage")))) throw new IllegalArgumentException("Converted leads cannot be moved in Admissions");
    if(req==null||req.get("stage")==null) throw new IllegalArgumentException("Lead stage is required");
    String next=stage(req.get("stage")); validateManualStage(next);
    String reason=clean(req==null?null:req.get("lostReason")); validateLostReason(next,reason);
    db.update("update leads set stage=?,lost_reason=?,updated_at=now() where id=? and tenant_id=?",next,reason,id,t);
    addActivity(t,id,null,"STAGE_CHANGED","Moved to "+next); return detail(t,id);
  }

  @PostMapping("/leads/{id}/activities")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> activity(@PathVariable UUID id,@RequestBody Activity r){
    UUID t=TenantContextHolder.getRequired(); requireLead(t,id);
    if(r==null||r.type()==null||r.type().isBlank()) throw new IllegalArgumentException("Activity type is required");
    String type=r.type().trim().toUpperCase(Locale.ROOT); requireMax(type,50,"Activity type"); validateCounsellor(t,r.userId());
    addActivity(t,id,r.userId(),type,r.notes()); return Map.of("created",true);
  }

  @PostMapping("/leads/{id}/follow-ups")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> followUp(@PathVariable UUID id,@RequestBody FollowUp r){
    UUID t=TenantContextHolder.getRequired(); requireLead(t,id);
    if(r==null||r.dueAt()==null||!r.dueAt().isAfter(LocalDateTime.now())) throw new IllegalArgumentException("Follow-up must be scheduled in the future");
    validateCounsellor(t,r.assignedUserId()); UUID fid=UUID.randomUUID();
    db.update("insert into follow_ups(id,tenant_id,lead_id,assigned_user_id,due_at,status,notes) values(?,?,?,?,?,'PENDING',?)",fid,t,id,r.assignedUserId(),r.dueAt(),r.notes());
    return Map.of("id",fid,"created",true);
  }

  @PostMapping("/leads/{id}/convert")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> convert(@PathVariable UUID id,@RequestBody ConvertRequest r){
    UUID t=TenantContextHolder.getRequired();
    Map<String,Object> lead=requireLeadForUpdate(t,id);
    if("ADMITTED".equals(String.valueOf(lead.get("stage")))) throw new IllegalArgumentException("Lead is already converted");
    if("LOST".equals(String.valueOf(lead.get("stage")))) throw new IllegalArgumentException("Reopen a lost lead before converting");
    if(r==null||r.batchId()==null||r.admissionNumber()==null||r.admissionNumber().isBlank()) throw new IllegalArgumentException("Admission number and batch are required");
    String admission=r.admissionNumber().trim(); requireMax(admission,100,"Admission number");

    Map<String,Object> batch=db.queryForMap("""
      select b.id,b.academic_year_id,b.class_id,b.stream_id,b.capacity,b.program_id,b.status,
             ay.status academic_year_status,c.active class_active
      from batches b
      join academic_years ay on ay.id=b.academic_year_id and ay.tenant_id=b.tenant_id
      join classes c on c.id=b.class_id and c.tenant_id=b.tenant_id
      where b.id=? and b.tenant_id=?
      for update of b,ay,c
      """,r.batchId(),t);
    if(!"ACTIVE".equalsIgnoreCase(String.valueOf(batch.get("status")))) throw new IllegalArgumentException("Selected batch is not active");
    if(!"ACTIVE".equalsIgnoreCase(String.valueOf(batch.get("academic_year_status")))) throw new IllegalArgumentException("Selected academic year is not active");
    if(!Boolean.TRUE.equals(batch.get("class_active"))) throw new IllegalArgumentException("Selected class is not active");

    UUID streamId=uuidValue(batch.get("stream_id"));
    if(streamId!=null){
      Boolean streamActive=db.queryForObject("select active from streams where id=? and tenant_id=? for share",Boolean.class,streamId,t);
      if(!Boolean.TRUE.equals(streamActive)) throw new IllegalArgumentException("Selected stream is not active");
      if(count("select count(*) from class_streams where tenant_id=? and academic_year_id=? and class_id=? and stream_id=?",t,batch.get("academic_year_id"),batch.get("class_id"),streamId)==0)
        throw new IllegalArgumentException("Selected stream is not configured for this class and academic year");
    }

    UUID programId=uuidValue(batch.get("program_id"));
    if(programId!=null){
      if(count("select count(*) from programs where id=? and tenant_id=? and active=true",programId,t)==0) throw new IllegalArgumentException("Selected program is not active");
      if(count("select count(*) from program_subjects where tenant_id=? and program_id=? and active=true",t,programId)==0) throw new IllegalArgumentException("Selected program has no active subjects configured");
    }
    int capacity=batch.get("capacity")==null?0:((Number)batch.get("capacity")).intValue();
    if(capacity>0&&count("select count(distinct student_id) from enrollments where tenant_id=? and batch_id=? and status='ACTIVE'",t,r.batchId())>=capacity)
      throw new IllegalArgumentException("Selected batch has reached its capacity");
    if(count("select count(*) from students where tenant_id=? and admission_number=?",t,admission)>0) throw new IllegalArgumentException("Admission number already exists");

    UUID student=UUID.randomUUID();
    try{
      db.update("insert into students(id,tenant_id,admission_number,first_name,last_name,email,phone,status) values(?,?,?,?,?,?,?,'ACTIVE')",
        student,t,admission,String.valueOf(lead.get("name")),null,lead.get("email"),lead.get("phone"));
      db.update("insert into enrollments(id,tenant_id,student_id,academic_year_id,class_id,stream_id,batch_id,program_id,status) values(?,?,?,?,?,?,?,?, 'ACTIVE')",
        UUID.randomUUID(),t,student,batch.get("academic_year_id"),batch.get("class_id"),streamId,r.batchId(),programId);
    }catch(DataIntegrityViolationException e){
      throw new IllegalArgumentException("Admission number or enrollment already exists");
    }
    db.update("update leads set stage='ADMITTED',updated_at=now() where id=? and tenant_id=?",id,t);
    addActivity(t,id,null,"CONVERTED","Converted to student "+admission);
    return Map.of("leadId",id,"studentId",student,"admissionNumber",admission,"batchId",r.batchId());
  }

  @PostMapping("/follow-ups/{id}/complete")
  @PreAuthorize("hasAuthority('admissions.manage')")
  @Transactional
  public Map<String,Object> complete(@PathVariable UUID id){
    UUID t=TenantContextHolder.getRequired();
    int n=db.update("update follow_ups set status='COMPLETED' where id=? and tenant_id=? and status='PENDING'",id,t);
    if(n==0) throw new IllegalArgumentException("Follow-up not found or already completed");
    return Map.of("completed",true);
  }

  private UUID uuidValue(Object value){if(value==null)return null;if(value instanceof UUID u)return u;return UUID.fromString(String.valueOf(value));}
  private Map<String,Object> requireLeadForUpdate(UUID t,UUID id){
    try{return db.queryForMap("select * from leads where id=? and tenant_id=? for update",id,t);}
    catch(EmptyResultDataAccessException e){throw new IllegalArgumentException("Lead not found");}
  }
  private void addActivity(UUID t,UUID leadId,UUID userId,String type,String notes){db.update("insert into lead_activities(id,tenant_id,lead_id,user_id,type,notes) values(?,?,?,?,?,?)",UUID.randomUUID(),t,leadId,userId,type,notes);}
  private void requireLead(UUID t,UUID id){if(count("select count(*) from leads where id=? and tenant_id=?",id,t)==0)throw new IllegalArgumentException("Lead not found");}
  private void validate(Lead r){
    if(r==null||r.name()==null||r.name().trim().isEmpty())throw new IllegalArgumentException("Lead name is required");
    requireMax(r.name().trim(),100,"Lead name");
    requireMax(clean(r.phone()),30,"Phone"); requireMax(clean(r.email()),255,"Email");
    requireMax(clean(r.source()),100,"Source"); requireMax(clean(r.lostReason()),200,"Lost reason");
    String email=clean(r.email()); if(email!=null&&!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))throw new IllegalArgumentException("Email format is invalid");
  }
  private void validateManualStage(String s){if("ADMITTED".equals(s))throw new IllegalArgumentException("Use lead conversion to mark a lead as admitted");}
  private void validateLostReason(String s,String reason){if("LOST".equals(s)&&reason==null)throw new IllegalArgumentException("Lost reason is required");}
  private void validateCounsellor(UUID t,UUID id){if(id!=null&&count("select count(*) from users where id=? and tenant_id=? and status='ACTIVE'",id,t)==0)throw new IllegalArgumentException("Assigned user is invalid");}
  private String stage(String s){String v=s==null?"ENQUIRY":s.trim().toUpperCase(Locale.ROOT);if(!validStage(v))throw new IllegalArgumentException("Invalid lead stage");return v;}
  private boolean validStage(String s){return s!=null&&STAGES.contains(s.trim().toUpperCase(Locale.ROOT));}
  private String clean(String s){return s==null||s.isBlank()?null:s.trim();}
  private void requireMax(String s,int max,String field){if(s!=null&&s.length()>max)throw new IllegalArgumentException(field+" cannot exceed "+max+" characters");}
  private int count(String sql,Object... args){Integer n=db.queryForObject(sql,Integer.class,args);return n==null?0:n;}
  public record Lead(String name,String phone,String email,String source,String stage,UUID counsellorUserId,String lostReason){}
  public record Activity(UUID userId,String type,String notes){}
  public record FollowUp(UUID assignedUserId,LocalDateTime dueAt,String notes){}
  public record ConvertRequest(String admissionNumber,UUID batchId){}
}
