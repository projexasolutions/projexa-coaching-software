package com.projexa.coaching.automation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.automation.domain.AutomationEnums;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.*; import java.util.*;

@Service
public class AutomationExecutionService {
 private final JdbcTemplate db; private final ObjectMapper mapper; private final AutomationEngine conditionEngine;
 public AutomationExecutionService(JdbcTemplate db,ObjectMapper mapper,AutomationEngine conditionEngine){this.db=db;this.mapper=mapper;this.conditionEngine=conditionEngine;}

 @RabbitListener(queues="projexa.automation")
 public void consume(Map<String,Object> event){
   UUID tenant=UUID.fromString(String.valueOf(event.get("tenantId")));
   String type=String.valueOf(event.get("eventType")); String id=String.valueOf(event.get("id"));
   executeEvent(tenant,type,id,event.get("payload"));
 }

 public void executeEvent(UUID tenant,String eventType,String eventId,Object payload){
   List<Map<String,Object>> rules=db.queryForList("select id,name,cooldown_seconds,max_depth from automation_rules where tenant_id=? and active=true and trigger_event=?",tenant,eventType);
   OptionalInt parsedDepth=eventDepth(payload);
   if(parsedDepth.isEmpty()||parsedDepth.getAsInt()>=100)return;
   int depth=parsedDepth.getAsInt();
   for(Map<String,Object> rule:rules){
     UUID ruleId=(UUID)rule.get("id");
     int maxDepth=rule.get("max_depth")==null?0:((Number)rule.get("max_depth")).intValue();
     if(maxDepth>0 && depth>=maxDepth) continue;
     if(cooldownActive(tenant,ruleId))continue;
     List<Map<String,Object>> conditions=db.queryForList("select field_name,operator,comparison_value from automation_conditions where rule_id=? order by group_no",ruleId);
     if(!matches(conditions,payload))continue;
     Integer duplicateCount=db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=? and event_id=?",Integer.class,tenant,ruleId,eventId); if(duplicateCount!=null&&duplicateCount>0)continue;
     UUID run=UUID.randomUUID();
     try{
       db.update("insert into automation_runs(id,tenant_id,rule_id,event_id,status,attempt_count,started_at) values(?,?,?,?,?,?,now())",run,tenant,ruleId,eventId,"RUNNING",1);
       List<Map<String,Object>> actions=db.queryForList("select action_type,action_config from automation_actions where rule_id=? order by action_order",ruleId);
       for(Map<String,Object> a:actions)perform(tenant,String.valueOf(a.get("action_type")),a.get("action_config"),payload);
       db.update("update automation_runs set status='SUCCESS',completed_at=now() where id=?",run);
     }catch(org.springframework.dao.DuplicateKeyException duplicate){
       continue;
     }catch(Exception ex){db.update("update automation_runs set status='FAILED',error_message=?,completed_at=now() where id=?",ex.getMessage(),run);}
   }
 }

 private OptionalInt eventDepth(Object payload){
  if(payload instanceof Map<?,?> m){
   Object d=m.get("_automationDepth");
   if(d==null)return OptionalInt.of(0);
   try{
    int depth=Integer.parseInt(String.valueOf(d));
    return depth>=0&&depth<100?OptionalInt.of(depth):OptionalInt.empty();
   }catch(Exception ignored){return OptionalInt.empty();}
  }
  return OptionalInt.of(0);
 }
 public Map<String,Object> previewRule(UUID tenant,UUID ruleId,Object payload){
  List<Map<String,Object>> ruleRows=db.queryForList("select id,name,trigger_event,active,cooldown_seconds,max_depth from automation_rules where id=? and tenant_id=?",ruleId,tenant);
  if(ruleRows.isEmpty())throw new IllegalArgumentException("Automation rule not found");
  Map<String,Object> rule=ruleRows.get(0);
  boolean active=Boolean.TRUE.equals(rule.get("active"));
  int maxDepth=rule.get("max_depth")==null?0:((Number)rule.get("max_depth")).intValue();
  OptionalInt parsedDepth=eventDepth(payload);
  boolean depthAllowed=parsedDepth.isPresent()&&parsedDepth.getAsInt()<100&&(maxDepth<=0||parsedDepth.getAsInt()<maxDepth);
  List<Map<String,Object>> conditions=db.queryForList("select field_name,operator,comparison_value from automation_conditions where rule_id=? order by group_no",ruleId);
  boolean conditionsMatched=matches(conditions,payload);
  boolean cooling=active&&cooldownActive(tenant,ruleId);
  List<Map<String,Object>> actions=db.queryForList("select action_type,action_config from automation_actions where rule_id=? order by action_order",ruleId);
  List<String> actionTypes=actions.stream().map(a->String.valueOf(a.get("action_type"))).toList();
  boolean wouldExecute=active&&depthAllowed&&!cooling&&conditionsMatched;
  String reason=!active?"Rule is inactive":!depthAllowed?"Recursion depth is invalid or limit reached":cooling?"Rule cooldown is active":!conditionsMatched?"Conditions do not match":"Ready";
  Map<String,Object> result=new LinkedHashMap<>();
  result.put("ruleId",ruleId);result.put("name",rule.get("name"));result.put("triggerEvent",rule.get("trigger_event"));
  result.put("active",active);result.put("conditionsMatched",conditionsMatched);result.put("depthAllowed",depthAllowed);
  result.put("cooldownActive",cooling);result.put("wouldExecute",wouldExecute);result.put("reason",reason);
  result.put("actionTypes",actionTypes);result.put("mode","DRY_RUN");
  return result;
 }
 private boolean cooldownActive(UUID tenant,UUID rule){Integer seconds=db.queryForObject("select coalesce(cooldown_seconds,0) from automation_rules where tenant_id=? and id=?",Integer.class,tenant,rule);if(seconds==null||seconds<=0)return false;Integer count=db.queryForObject("select count(*) from automation_runs where tenant_id=? and rule_id=? and status='SUCCESS' and started_at>?",Integer.class,tenant,rule,LocalDateTime.now().minusSeconds(seconds));return count!=null&&count>0;}
 private boolean matches(List<Map<String,Object>> cs,Object payload){
  if(cs.isEmpty())return true;
  Map<?,?> map=payload instanceof Map<?,?> m?m:Map.of("value",String.valueOf(payload));
  for(Map<String,Object> condition:cs){
    Object actual=map.get(String.valueOf(condition.get("field_name")));
    AutomationEnums.Operator operator;
    try{operator=AutomationEnums.Operator.valueOf(String.valueOf(condition.get("operator")));}
    catch(IllegalArgumentException invalidOperator){return false;}
    if(!conditionEngine.evaluate(operator,actual,condition.get("comparison_value")))return false;
  }
  return true;
 }
 private void perform(UUID tenant,String type,Object raw,Object payload){
   Map<String,Object> cfg=new HashMap<>();try{if(raw!=null)cfg=mapper.readValue(String.valueOf(raw),Map.class);}catch(Exception ignored){}
   UUID user=uuid(cfg.get("userId")); UUID student=uuid(cfg.get("studentId")); UUID lead=uuid(cfg.get("leadId")); UUID ticket=uuid(cfg.get("ticketId")); UUID assignee=uuid(cfg.get("assignedUserId"));
   String title=String.valueOf(cfg.getOrDefault("title","Automation")); String body=String.valueOf(cfg.getOrDefault("body",String.valueOf(payload)));
   if(type.equals("SEND_WHATSAPP")) throw new UnsupportedOperationException("WhatsApp delivery is not configured; action is intentionally disabled");
   if(type.startsWith("SEND_")||type.equals("CREATE_ALERT")||type.equals("GENERATE_REPORT")||type.equals("SEND_REPORT")){
     if(user!=null&&!userBelongsToTenant(tenant,user)) user=null;
     if(student!=null&&!studentBelongsToTenant(tenant,student)) student=null;
     if(lead!=null&&!leadBelongsToTenant(tenant,lead)) lead=null;
     if(ticket!=null&&!ticketBelongsToTenant(tenant,ticket)) ticket=null;
     if(assignee!=null&&!userBelongsToTenant(tenant,assignee)) assignee=null;
     if(user==null)user=studentUser(tenant,student); if(user!=null)db.update("insert into notifications(id,tenant_id,user_id,type,title,body) values(?,?,?,?,?,?)",UUID.randomUUID(),tenant,user,type,title,body); return;
   }
   if(type.equals("ADD_TO_WATCHLIST")&&student!=null&&studentBelongsToTenant(tenant,student)){db.update("insert into student_watchlist(id,tenant_id,student_id,reason,active) values(?,?,?,?,true) on conflict(tenant_id,student_id) do update set reason=excluded.reason,active=true",UUID.randomUUID(),tenant,student,body);return;}
   if(type.equals("APPLY_ATTENDANCE_RESTRICTION")&&student!=null&&studentBelongsToTenant(tenant,student)){db.update("insert into student_attendance_restrictions(id,tenant_id,student_id,reason,active) values(?,?,?,?,true) on conflict(tenant_id,student_id) do update set reason=excluded.reason,active=true",UUID.randomUUID(),tenant,student,body);return;}
   if(type.equals("REMOVE_ATTENDANCE_RESTRICTION")&&student!=null&&studentBelongsToTenant(tenant,student)){db.update("update student_attendance_restrictions set active=false where tenant_id=? and student_id=?",tenant,student);return;}
   if(type.equals("CREATE_FOLLOW_UP")&&lead!=null&&leadBelongsToTenant(tenant,lead)){db.update("insert into follow_ups(id,tenant_id,lead_id,assigned_user_id,due_at,status,notes) values(?,?,?,?,?,'PENDING',?)",UUID.randomUUID(),tenant,lead,assignee,LocalDateTime.now().plusDays(1),body);return;}
   if(type.equals("ASSIGN_LEAD")&&lead!=null&&assignee!=null&&leadBelongsToTenant(tenant,lead)&&userBelongsToTenant(tenant,assignee)){db.update("update leads set counsellor_user_id=?,updated_at=now() where id=? and tenant_id=?",assignee,lead,tenant);return;}
   if(type.equals("MOVE_PIPELINE_STAGE")&&lead!=null&&leadBelongsToTenant(tenant,lead)){db.update("update leads set stage=?,updated_at=now() where id=? and tenant_id=?",String.valueOf(cfg.getOrDefault("stage","FOLLOW_UP")),lead,tenant);return;}
   if(type.equals("CREATE_TICKET")&&(user==null||userBelongsToTenant(tenant,user))&&(assignee==null||userBelongsToTenant(tenant,assignee))){db.update("insert into tickets(id,tenant_id,created_by,assigned_to,subject,description,priority,status) values(?,?,?,?,?,?,?,?)",UUID.randomUUID(),tenant,user,assignee,title,body,String.valueOf(cfg.getOrDefault("priority","NORMAL")),"OPEN");return;}
   if(type.equals("ASSIGN_TICKET")&&ticket!=null&&assignee!=null&&ticketBelongsToTenant(tenant,ticket)&&userBelongsToTenant(tenant,assignee)){db.update("update tickets set assigned_to=?,updated_at=now() where id=? and tenant_id=?",assignee,ticket,tenant);return;}
   if(type.equals("ESCALATE_TICKET")&&ticket!=null&&ticketBelongsToTenant(tenant,ticket)){db.update("update tickets set priority='HIGH',status='ESCALATED',updated_at=now() where id=? and tenant_id=?",ticket,tenant);return;}
   if(type.equals("ASSIGN_TASK")&&(assignee==null||userBelongsToTenant(tenant,assignee))&&(student==null||studentBelongsToTenant(tenant,student))&&(lead==null||leadBelongsToTenant(tenant,lead))){db.update("insert into staff_tasks(id,tenant_id,assigned_to,student_id,lead_id,title,due_at,status) values(?,?,?,?,?,?,?,'OPEN')",UUID.randomUUID(),tenant,assignee,student,lead,title,LocalDateTime.now().plusDays(1));}
 }
 private boolean userBelongsToTenant(UUID t,UUID u){return count("select count(*) from users where id=? and tenant_id=? and active=true",u,t)>0;}
 private boolean studentBelongsToTenant(UUID t,UUID s){return count("select count(*) from students where id=? and tenant_id=?",s,t)>0;}
 private boolean leadBelongsToTenant(UUID t,UUID l){return count("select count(*) from leads where id=? and tenant_id=?",l,t)>0;}
 private boolean ticketBelongsToTenant(UUID t,UUID x){return count("select count(*) from tickets where id=? and tenant_id=?",x,t)>0;}
 private int count(String sql,Object... args){Integer n=db.queryForObject(sql,Integer.class,args);return n==null?0:n;}
 private UUID uuid(Object x){try{return x==null?null:UUID.fromString(String.valueOf(x));}catch(Exception e){return null;}}
 private UUID studentUser(UUID tenant,UUID student){if(student==null)return null;try{return db.queryForObject("select user_id from students where id=? and tenant_id=?",UUID.class,student,tenant);}catch(Exception e){return null;}}
}
