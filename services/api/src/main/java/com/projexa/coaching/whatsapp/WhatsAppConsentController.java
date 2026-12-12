package com.projexa.coaching.whatsapp;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/whatsapp/consents")
@PreAuthorize("hasAuthority('whatsapp.consent.manage')")
public class WhatsAppConsentController {
    private final WhatsAppConsentService service;
    public WhatsAppConsentController(WhatsAppConsentService service){this.service=service;}
    @PostMapping("/opt-in")
    public Map<String,Object> optIn(@Valid @RequestBody ConsentRequest request){return service.optIn(TenantContextHolder.getRequired(),request.recipientE164(),request.source(),request.reference());}
    @PostMapping("/opt-out")
    public Map<String,Object> optOut(@Valid @RequestBody ConsentRequest request){return service.optOut(TenantContextHolder.getRequired(),request.recipientE164(),request.source(),request.reference());}
    @GetMapping("/status")
    public Map<String,Object> status(@RequestParam @NotBlank @Pattern(regexp="\\+[1-9][0-9]{7,14}") String recipientE164){return service.status(TenantContextHolder.getRequired(),recipientE164);}
    public record ConsentRequest(@NotBlank @Pattern(regexp="\\+[1-9][0-9]{7,14}") String recipientE164,
        @NotBlank @Pattern(regexp="[A-Z_]{3,32}") String source,@Size(max=128) String reference){}
}