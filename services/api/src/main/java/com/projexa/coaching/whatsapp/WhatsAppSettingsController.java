package com.projexa.coaching.whatsapp;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/v1/whatsapp/settings") @PreAuthorize("hasAuthority('whatsapp.settings.manage')")
public class WhatsAppSettingsController {
 private final WhatsAppSettingsService service;public WhatsAppSettingsController(WhatsAppSettingsService service){this.service=service;}
 @GetMapping public Map<String,Object> get(){return service.get(TenantContextHolder.getRequired());}
 @PutMapping public Map<String,Object> save(@Valid @RequestBody UpdateRequest r){return service.save(TenantContextHolder.getRequired(),new WhatsAppSettingsService.SettingsRequest(r.phoneNumberId(),r.businessAccountId(),r.graphApiVersion(),r.accessToken(),r.appSecret(),r.webhookVerifyToken(),r.enabled()));}
 @PostMapping("/test-connection") public Map<String,Object> test(){return service.testConnection(TenantContextHolder.getRequired());}
 public record UpdateRequest(@NotBlank @Pattern(regexp="[0-9]{5,32}") String phoneNumberId,@NotBlank @Pattern(regexp="[0-9]{5,32}") String businessAccountId,@NotBlank @Pattern(regexp="v[0-9]{1,3}\\.[0-9]{1,2}") String graphApiVersion,@Size(max=4096) String accessToken,@Size(max=1024) String appSecret,@Size(max=256) String webhookVerifyToken,boolean enabled){}
}
