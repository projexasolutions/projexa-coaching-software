package com.projexa.coaching.communication.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/video")
public class VideoController {
  private final JdbcTemplate db;
  public VideoController(JdbcTemplate db){this.db=db;}

  @PostMapping("/sessions")
  @PreAuthorize("hasAuthority('communication.send')")
  @Transactional
  public Map<String,Object> create(@RequestBody Session req,Authentication auth){
    UUID t=TenantContextHolder.getRequired(),host=UUID.fromString(auth.getName()),id=UUID.randomUUID();
    requireActiveUser(t,host);
    if(req==null||req.startsAt()==null) throw new IllegalArgumentException("Start time is required");
    if(req.endsAt()!=null&&!req.endsAt().isAfter(req.startsAt())) throw new IllegalArgumentException("End time must be after start time");
    String title=clean(req.title());if(title!=null&&title.length()>200)throw new IllegalArgumentException("Video title is too long");
    String provider=req.provider()==null?"LOCAL":req.provider().trim().toUpperCase(Locale.ROOT);
    if(!Set.of("LOCAL","ABSTRACT").contains(provider)) throw new IllegalArgumentException("Unsupported video provider");
    String room="projexa-"+UUID.randomUUID();
    db.update("insert into video_sessions(id,tenant_id,host_user_id,title,provider,external_room_id,starts_at,ends_at,status) values(?,?,?,?,?,?,?,?,?)",id,t,host,title,provider,room,req.startsAt(),req.endsAt(),"SCHEDULED");
    return Map.of("id",id,"roomId",room,"provider",provider);
  }

  @GetMapping("/sessions")
  public List<Map<String,Object>> list(Authentication auth){
    UUID t=TenantContextHolder.getRequired(),u=UUID.fromString(auth.getName());requireActiveUser(t,u);
    return db.queryForList("""
      select vs.* from video_sessions vs
      where vs.tenant_id=? and (vs.host_user_id=? or exists(select 1 from video_participants vp where vp.session_id=vs.id and vp.user_id=?))
      order by vs.starts_at desc
      """,t,u,u);
  }

  @PostMapping("/sessions/{id}/participants")
  @PreAuthorize("hasAuthority('communication.send')")
  @Transactional
  public Map<String,Object> participant(@PathVariable UUID id,@RequestBody Map<String,String> req,Authentication auth){
    UUID t=TenantContextHolder.getRequired(),caller=UUID.fromString(auth.getName());
    Map<String,Object> session=requireHost(t,id,caller);
    String sessionStatus=String.valueOf(session.get("status")).toUpperCase(Locale.ROOT);
    if(!Set.of("SCHEDULED","LIVE").contains(sessionStatus))
      throw new IllegalArgumentException("Participants cannot be added to a closed video session");
    requireActiveUser(t,caller);
    if(req==null||req.get("userId")==null||req.get("userId").isBlank())throw new IllegalArgumentException("Participant user ID is required");
    UUID u=UUID.fromString(req.get("userId"));requireActiveUser(t,u);
    String role=clean(req.get("role"));if(role==null)role="PARTICIPANT";
    if(!"PARTICIPANT".equals(role.toUpperCase(Locale.ROOT)))throw new IllegalArgumentException("Unsupported participant role");
    db.update("insert into video_participants(session_id,user_id,role) values(?,?,?) on conflict(session_id,user_id) do update set role=excluded.role",id,u,"PARTICIPANT");
    return Map.of("added",true);
  }

  @PostMapping("/sessions/{id}/status")
  @PreAuthorize("hasAuthority('communication.send')")
  @Transactional
  public Map<String,Object> status(@PathVariable UUID id,@RequestBody Map<String,String> req,Authentication auth){
    UUID t=TenantContextHolder.getRequired(),caller=UUID.fromString(auth.getName());
    Map<String,Object> session=requireHost(t,id,caller);requireActiveUser(t,caller);
    if(req==null||req.get("status")==null)throw new IllegalArgumentException("Video status is required");
    String s=req.get("status").trim().toUpperCase(Locale.ROOT);
    if(!Set.of("SCHEDULED","LIVE","ENDED","CANCELLED").contains(s)) throw new IllegalArgumentException("Invalid video status");
    String current=String.valueOf(session.get("status")).toUpperCase(Locale.ROOT);
    if(current.equals(s))return Map.of("updated",true);
    boolean allowed=("SCHEDULED".equals(current)&&Set.of("LIVE","CANCELLED").contains(s))||("LIVE".equals(current)&&Set.of("ENDED","CANCELLED").contains(s));
    if(!allowed)throw new IllegalArgumentException("Invalid video session status transition");
    db.update("update video_sessions set status=?,ends_at=case when ?='ENDED' then coalesce(ends_at,now()) else ends_at end where id=? and tenant_id=?",s,s,id,t);
    return Map.of("updated",true);
  }

  private Map<String,Object> requireHost(UUID t,UUID id,UUID caller){
    if(count("select count(*) from video_sessions where id=? and tenant_id=?",id,t)==0)throw new IllegalArgumentException("Video session not found");
    Map<String,Object> row=db.queryForMap("select host_user_id,status from video_sessions where id=? and tenant_id=? for update",id,t);
    UUID host=UUID.fromString(String.valueOf(row.get("host_user_id")));
    if(!host.equals(caller))throw new AccessDeniedException("Only the session host can manage this video session");
    return row;
  }
  private void requireActiveUser(UUID t,UUID id){if(count("select count(*) from users where id=? and tenant_id=? and status='ACTIVE'",id,t)==0)throw new AccessDeniedException("User is not active in this institute");}
  private String clean(String s){return s==null||s.isBlank()?null:s.trim();}
  private int count(String q,Object... a){Integer n=db.queryForObject(q,Integer.class,a);return n==null?0:n;}
  public record Session(String title,String provider,LocalDateTime startsAt,LocalDateTime endsAt){}
}
