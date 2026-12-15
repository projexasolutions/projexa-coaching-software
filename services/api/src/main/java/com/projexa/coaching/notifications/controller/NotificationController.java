package com.projexa.coaching.notifications.controller;
import com.projexa.coaching.common.tenant.TenantContextHolder; import org.springframework.jdbc.core.JdbcTemplate; import org.springframework.security.access.AccessDeniedException; import org.springframework.security.access.prepost.PreAuthorize; import org.springframework.security.core.Authentication; import org.springframework.transaction.annotation.Transactional; import org.springframework.web.bind.annotation.*; import java.time.LocalDateTime; import java.util.*;
@RestController @RequestMapping("/api/v1/notifications") public class NotificationController {private final JdbcTemplate db;public NotificationController(JdbcTemplate db){this.db=db;}
 @GetMapping public List<Map<String,Object>> list(@RequestParam(defaultValue="false") boolean unreadOnly,Authentication auth){
 UUID t=TenantContextHolder.getRequired(); UUID u=UUID.fromString(auth.getName());requireActiveUser(t,u);
 return db.queryForList("select * from notifications where tenant_id=? and user_id=? and (?=false or read_at is null) order by created_at desc limit 100",t,u,unreadOnly);
}
@GetMapping("/unread-count") public Map<String,Object> unreadCount(Authentication auth){
 UUID t=TenantContextHolder.getRequired(); UUID u=UUID.fromString(auth.getName());requireActiveUser(t,u);
 Integer n=db.queryForObject("select count(*) from notifications where tenant_id=? and user_id=? and read_at is null",Integer.class,t,u);
 return Map.of("count",n==null?0:n);
}
 @PostMapping("/{id}/read") public Map<String,Object> read(@PathVariable UUID id, Authentication auth){UUID t=TenantContextHolder.getRequired(),u=UUID.fromString(auth.getName());requireActiveUser(t,u);int n=db.update("update notifications set read_at=? where id=? and tenant_id=? and user_id=?",LocalDateTime.now(),id,t,u);return Map.of("updated",n>0);}
 @PostMapping("/broadcast") @PreAuthorize("hasAuthority('communication.send')") @Transactional public Map<String,Object> broadcast(@RequestBody Broadcast req){
 if(req==null||req.userIds()==null||req.userIds().isEmpty()) throw new IllegalArgumentException("At least one notification recipient is required");
 if(req.userIds().size()>500)throw new IllegalArgumentException("Too many notification recipients");
 if(req.userIds().stream().anyMatch(Objects::isNull)||new HashSet<>(req.userIds()).size()!=req.userIds().size()) throw new IllegalArgumentException("Duplicate or empty notification recipients are not allowed");
 if(req.type()==null||req.type().isBlank()||req.type().trim().length()>50)throw new IllegalArgumentException("Notification type is required and must be at most 50 characters");
 if(req.title()==null||req.title().isBlank()||req.title().trim().length()>200) throw new IllegalArgumentException("Notification title is required and must be at most 200 characters");
 if(req.body()==null||req.body().isBlank()||req.body().trim().length()>10000) throw new IllegalArgumentException("Notification body is required and must be at most 10000 characters");
 UUID t=TenantContextHolder.getRequired();
 for(UUID u:req.userIds())requireActiveUser(t,u);
 int n=0;for(UUID u:req.userIds()){db.update("insert into notifications(id,tenant_id,user_id,type,title,body) values(?,?,?,?,?,?)",UUID.randomUUID(),t,u,req.type().trim(),req.title().trim(),req.body().trim());n++;}
 return Map.of("queued",n);}
 private void requireActiveUser(UUID t,UUID u){Integer ok=db.queryForObject("select count(*) from users where id=? and tenant_id=? and status='ACTIVE'",Integer.class,u,t);if(ok==null||ok==0)throw new AccessDeniedException("Notification user is not active in this institute");}
 public record Broadcast(List<UUID> userIds,String type,String title,String body){}
}
