package com.projexa.coaching.whatsapp;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/whatsapp/messages")
@PreAuthorize("hasAuthority('whatsapp.messages.manage')")
public class WhatsAppMessageController {
    private final WhatsAppMessageManagementService service;

    public WhatsAppMessageController(WhatsAppMessageManagementService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String,Object>> list() {
        return service.list(TenantContextHolder.getRequired());
    }

    @PostMapping("/{messageId}/cancel")
    public ResponseEntity<WhatsAppMessageManagementService.CancelResult> cancel(@PathVariable UUID messageId) {
        var result = service.cancel(TenantContextHolder.getRequired(), messageId);
        if ("NOT_FOUND".equals(result.status())) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(result);
    }
}
