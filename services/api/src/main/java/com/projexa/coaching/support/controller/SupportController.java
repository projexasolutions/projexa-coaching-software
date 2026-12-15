package com.projexa.coaching.support.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@RestController
@RequestMapping("/api/v1/support")
public class SupportController {
    private static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    private static final Set<String> STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED", "ESCALATED");
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
        "OPEN", Set.of("IN_PROGRESS", "ESCALATED"),
        "IN_PROGRESS", Set.of("OPEN", "RESOLVED", "ESCALATED"),
        "ESCALATED", Set.of("IN_PROGRESS", "RESOLVED"),
        "RESOLVED", Set.of("OPEN", "CLOSED"),
        "CLOSED", Set.of()
    );

    private final JdbcTemplate db;
    public SupportController(JdbcTemplate db) { this.db = db; }

    @GetMapping("/tickets")
    public List<Map<String,Object>> list(Authentication auth) {
        UUID tenant = TenantContextHolder.getRequired();
        if (hasSupportManage(auth)) {
            return db.queryForList("select * from tickets where tenant_id=? order by created_at desc", tenant);
        }
        UUID user = authenticatedUser(auth);
        return db.queryForList("select * from tickets where tenant_id=? and created_by=? order by created_at desc", tenant, user);
    }

    @PostMapping("/tickets")
    public Map<String,Object> create(@RequestBody Ticket req, Authentication auth) {
        if (req == null || req.subject() == null || req.subject().isBlank() || req.subject().trim().length() > 200)
            throw badRequest("Subject is required and must be at most 200 characters.");
        if (req.description() == null || req.description().isBlank() || req.description().trim().length() > 5000)
            throw badRequest("Description is required and must be at most 5000 characters.");
        String priority = req.priority() == null || req.priority().isBlank() ? "NORMAL" : req.priority().trim().toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(priority)) throw badRequest("Priority must be LOW, NORMAL, HIGH or URGENT.");

        UUID tenant = TenantContextHolder.getRequired(), id = UUID.randomUUID(), creator = authenticatedUser(auth);
        db.update("insert into tickets(id,tenant_id,created_by,subject,description,priority,status) values(?,?,?,?,?,?,?)",
            id, tenant, creator, req.subject().trim(), req.description().trim(), priority, "OPEN");
        return Map.of("id", id);
    }

    @PostMapping("/tickets/{id}/status")
    @PreAuthorize("hasAuthority('support.manage')")
    @Transactional
    public Map<String,Object> status(@PathVariable UUID id, @RequestBody Map<String,String> body) {
        UUID tenant = TenantContextHolder.getRequired();
        String target = body == null || body.get("status") == null ? "" : body.get("status").trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(target)) throw badRequest("Unsupported ticket status.");
        String current;
        try {
            current = db.queryForObject("select status from tickets where id=? and tenant_id=? for update", String.class, id, tenant);
        } catch (EmptyResultDataAccessException missing) {
            return Map.of("updated", false);
        }
        if (target.equals(current)) return Map.of("updated", true, "status", target);
        if (!TRANSITIONS.getOrDefault(current, Set.of()).contains(target))
            throw badRequest("Ticket status transition is not allowed.");
        int updated = db.update("update tickets set status=?,updated_at=now() where id=? and tenant_id=?", target, id, tenant);
        return Map.of("updated", updated > 0, "status", target);
    }

    private UUID authenticatedUser(Authentication auth) {
        try { return UUID.fromString(auth.getName()); }
        catch (RuntimeException invalid) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated user identity is invalid."); }
    }
    private boolean hasSupportManage(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "support.manage".equals(a.getAuthority()));
    }
    private ResponseStatusException badRequest(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    public record Ticket(String subject, String description, String priority) {}
}
