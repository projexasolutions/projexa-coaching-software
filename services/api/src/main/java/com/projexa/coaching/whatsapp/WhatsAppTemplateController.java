package com.projexa.coaching.whatsapp;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/whatsapp/templates") @PreAuthorize("hasAuthority('whatsapp.templates.manage')")
public class WhatsAppTemplateController {
    private final WhatsAppTemplateService service;private final WhatsAppTemplateSyncService syncService;
    public WhatsAppTemplateController(WhatsAppTemplateService service,WhatsAppTemplateSyncService syncService){this.service=service;this.syncService=syncService;}
    @GetMapping public List<Map<String,Object>> list(){return service.list(TenantContextHolder.getRequired());}
    @PostMapping public Map<String,Object> register(@Valid @RequestBody TemplateRequest request){return service.register(TenantContextHolder.getRequired(),new WhatsAppTemplateService.TemplateRequest(request.templateName(),request.language(),request.category(),request.expectedVariableCount()));}
    @PostMapping("/sync") public WhatsAppTemplateService.SyncSummary sync(){return syncService.synchronize(TenantContextHolder.getRequired());}
    @PutMapping("/{templateId}/mapping") public Map<String,Object> saveMapping(@PathVariable UUID templateId,@RequestBody VariableMappingRequest request){
        return service.saveVariableMapping(TenantContextHolder.getRequired(),templateId,request==null?Map.of():request.variableMapping());
    }
    public record VariableMappingRequest(Map<String,String> variableMapping){}
    public record TemplateRequest(@NotBlank @Pattern(regexp="[a-z0-9_]{1,128}") String templateName,
        @NotBlank @Pattern(regexp="[a-z]{2,3}([_-][A-Za-z]{2,8})?") String language,
        @NotBlank @Pattern(regexp="UTILITY|MARKETING|AUTHENTICATION") String category,@Min(0) @Max(20) int expectedVariableCount){}
}