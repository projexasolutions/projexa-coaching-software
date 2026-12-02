package com.projexa.coaching.whatsapp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
@Service
public class WhatsAppSettingsService {
 private final JdbcTemplate db;private final WhatsAppCredentialCipher cipher;private final MetaWhatsAppCloudApi provider;
 public WhatsAppSettingsService(JdbcTemplate db,WhatsAppCredentialCipher cipher,MetaWhatsAppCloudApi provider){this.db=db;this.cipher=cipher;this.provider=provider;}
 public record SettingsRequest(String phoneNumberId,String businessAccountId,String graphApiVersion,String accessToken,String appSecret,String webhookVerifyToken,boolean enabled){}
 @Transactional(readOnly=true) public Map<String,Object> get(UUID tenant){List<Map<String,Object>> rows=db.queryForList("""
   select s.* from tenant_whatsapp_settings s
   join tenants t on t.id=s.tenant_id and t.status='ACTIVE'
   where s.tenant_id=?
  """,tenant);if(rows.isEmpty())return emptySummary();
  Map<String,Object> out=summary(rows.get(0));
  addPhoneSignalSummary(out,tenant,value(rows.get(0),"business_account_id"),value(rows.get(0),"verified_phone_number"));
  return out;
 }
 @Transactional public Map<String,Object> save(UUID tenant,SettingsRequest r){
  validate(r);
  // Match the final-send lock order: tenant lifecycle first, then tenant WhatsApp settings.
  List<Map<String,Object>> tenantRows=db.queryForList("select status from tenants where id=? for update",tenant);
  if(tenantRows.isEmpty()||!"ACTIVE".equals(tenantRows.get(0).get("status")))
   throw new IllegalArgumentException("WhatsApp settings cannot be changed for an inactive tenant.");
  List<Map<String,Object>> rows=db.queryForList("select * from tenant_whatsapp_settings where tenant_id=? for update",tenant);Map<String,Object> current=rows.isEmpty()?null:rows.get(0);boolean initial=current==null;
  if(initial&&(blank(r.accessToken())||blank(r.appSecret())||blank(r.webhookVerifyToken())))throw new IllegalArgumentException("All three credentials are required for initial configuration.");
  boolean changed=initial||!Objects.equals(r.phoneNumberId(),value(current,"phone_number_id"))||!Objects.equals(r.businessAccountId(),value(current,"business_account_id"))||!Objects.equals(r.graphApiVersion(),value(current,"graph_api_version"))||!blank(r.accessToken())||!blank(r.appSecret())||!blank(r.webhookVerifyToken());
  if(changed&&r.enabled())throw new IllegalArgumentException("Test the updated configuration before enabling it.");
  String status=changed?"NOT_TESTED":value(current,"connection_status");if(status==null)status="NOT_TESTED";
  if(!changed&&r.enabled()&&!"CONNECTED".equals(status))throw new IllegalArgumentException("A successful connection test is required before enabling WhatsApp.");
  String tokenCipher=blank(r.accessToken())?value(current,"access_token_ciphertext"):cipher.encrypt(tenant,r.accessToken().trim());
  String appCipher=blank(r.appSecret())?value(current,"app_secret_ciphertext"):cipher.encrypt(tenant,r.appSecret().trim());
  String verifyCipher=blank(r.webhookVerifyToken())?value(current,"webhook_verify_token_ciphertext"):cipher.encrypt(tenant,r.webhookVerifyToken().trim());
  if(tokenCipher==null||appCipher==null||verifyCipher==null)throw new IllegalArgumentException("WhatsApp credentials are incomplete.");
  boolean enabled=!changed&&r.enabled();String phone=changed?null:value(current,"verified_phone_number"),name=changed?null:value(current,"verified_name"),error=changed?null:value(current,"connection_error");Object checked=changed?null:current.get("last_checked_at");
  db.update("""
   insert into tenant_whatsapp_settings(tenant_id,phone_number_id,business_account_id,graph_api_version,access_token_ciphertext,app_secret_ciphertext,webhook_verify_token_ciphertext,enabled,connection_status,verified_phone_number,verified_name,connection_error,last_checked_at)
   values(?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict(tenant_id) do update set
   phone_number_id=excluded.phone_number_id,business_account_id=excluded.business_account_id,graph_api_version=excluded.graph_api_version,
   access_token_ciphertext=excluded.access_token_ciphertext,app_secret_ciphertext=excluded.app_secret_ciphertext,
   webhook_verify_token_ciphertext=excluded.webhook_verify_token_ciphertext,enabled=excluded.enabled,connection_status=excluded.connection_status,
   verified_phone_number=excluded.verified_phone_number,verified_name=excluded.verified_name,connection_error=excluded.connection_error,
   last_checked_at=excluded.last_checked_at,updated_at=now()
  """,tenant,r.phoneNumberId(),r.businessAccountId(),r.graphApiVersion(),tokenCipher,appCipher,verifyCipher,enabled,status,phone,name,error,checked);
  Map<String,Object> saved=new HashMap<>();saved.put("phone_number_id",r.phoneNumberId());saved.put("business_account_id",r.businessAccountId());saved.put("graph_api_version",r.graphApiVersion());saved.put("enabled",enabled);saved.put("connection_status",status);saved.put("verified_phone_number",phone);saved.put("verified_name",name);saved.put("connection_error",error);saved.put("last_checked_at",checked);saved.put("access_token_ciphertext",tokenCipher);saved.put("app_secret_ciphertext",appCipher);saved.put("webhook_verify_token_ciphertext",verifyCipher);Map<String,Object> out=summary(saved);addPhoneSignalSummary(out,tenant,r.businessAccountId(),phone);return out;
 }
 public Map<String,Object> testConnection(UUID tenant){
  List<Map<String,Object>> rows=db.queryForList("""
   select s.* from tenant_whatsapp_settings s
   join tenants t on t.id=s.tenant_id and t.status='ACTIVE'
   where s.tenant_id=?
  """,tenant);
  if(rows.isEmpty())throw new IllegalArgumentException("WhatsApp is not configured.");
  Map<String,Object> current=rows.get(0);
  String token=cipher.decrypt(tenant,value(current,"access_token_ciphertext"));
  MetaWhatsAppCloudApi.ConnectionResult result=provider.testConnection(value(current,"phone_number_id"),token,value(current,"graph_api_version"));
  String status=result.connected()?"CONNECTED":"FAILED";
  boolean enabled=result.connected()&&Boolean.TRUE.equals(current.get("enabled"));
  int updated=db.update("""
   update tenant_whatsapp_settings set connection_status=?,enabled=?,verified_phone_number=?,verified_name=?,connection_error=?,last_checked_at=now(),updated_at=now()
   where tenant_id=? and phone_number_id=? and business_account_id=? and graph_api_version=?
     and access_token_ciphertext=? and app_secret_ciphertext=? and webhook_verify_token_ciphertext=?
     and enabled=? and connection_status=? and last_checked_at is not distinct from ?
     and exists(select 1 from tenants t where t.id=tenant_whatsapp_settings.tenant_id and t.status='ACTIVE')
  """,status,enabled,result.verifiedPhoneNumber(),result.verifiedName(),result.error(),tenant,
   value(current,"phone_number_id"),value(current,"business_account_id"),value(current,"graph_api_version"),
   value(current,"access_token_ciphertext"),value(current,"app_secret_ciphertext"),value(current,"webhook_verify_token_ciphertext"),
   Boolean.TRUE.equals(current.get("enabled")),value(current,"connection_status"),current.get("last_checked_at"));
  if(updated==0)throw new IllegalStateException("WhatsApp settings changed during the connection check. Reload and test the current configuration.");
  Map<String,Object> tested=new HashMap<>(current);tested.put("connection_status",status);tested.put("enabled",enabled);tested.put("verified_phone_number",result.verifiedPhoneNumber());tested.put("verified_name",result.verifiedName());tested.put("connection_error",result.error());tested.put("last_checked_at",Instant.now().toString());Map<String,Object> out=summary(tested);addPhoneSignalSummary(out,tenant,value(current,"business_account_id"),result.verifiedPhoneNumber());return out;
 }
 private void validate(SettingsRequest r){
  if(r==null||r.phoneNumberId()==null||!r.phoneNumberId().matches("[0-9]{5,32}"))throw new IllegalArgumentException("Phone-number ID must contain 5 to 32 digits.");
  if(r.businessAccountId()==null||!r.businessAccountId().matches("[0-9]{5,32}"))throw new IllegalArgumentException("WhatsApp Business Account ID must contain 5 to 32 digits.");
  if(r.graphApiVersion()==null||!r.graphApiVersion().matches("v[0-9]{1,3}\\.[0-9]{1,2}"))throw new IllegalArgumentException("Graph API version must be in the form vNN.N.");
  if(!blank(r.accessToken())&&(r.accessToken().trim().length()<20||r.accessToken().trim().length()>4096))throw new IllegalArgumentException("Access token length is invalid.");
  if(!blank(r.appSecret())&&(r.appSecret().trim().length()<32||r.appSecret().trim().length()>1024))throw new IllegalArgumentException("App secret length is invalid.");
  if(!blank(r.webhookVerifyToken())&&(r.webhookVerifyToken().trim().length()<8||r.webhookVerifyToken().trim().length()>256))throw new IllegalArgumentException("Webhook verify token length is invalid.");
 }
 private void addPhoneSignalSummary(Map<String,Object> out,UUID tenant,String businessAccountId,String verifiedPhone){
  String normalized=WhatsAppPhoneNumberIdentity.normalizeDisplayPhone(verifiedPhone);
  if(normalized==null||businessAccountId==null||businessAccountId.isBlank())return;
  String fingerprint=cipher.fingerprint(tenant,businessAccountId+"\n+"+normalized);
  List<Map<String,Object>> signals=db.queryForList("""
   select event_type,limit_tier,provider_timestamp
   from whatsapp_phone_signal_webhook_events
   where tenant_id=? and phone_fingerprint=? and processing_status='PROCESSED'
   order by provider_timestamp desc limit 1
  """,tenant,fingerprint);
  if(signals.isEmpty())return;
  Map<String,Object> signal=signals.get(0);
  out.put("providerPhoneSignalEvent",value(signal,"event_type"));
  out.put("providerMessagingLimitTier",value(signal,"limit_tier"));
  out.put("providerPhoneEventAt",signal.get("provider_timestamp")==null?null:signal.get("provider_timestamp").toString());
 }
 private Map<String,Object> emptySummary(){return Map.of("configured",false,"enabled",false,"connectionStatus","NOT_CONFIGURED","accessTokenConfigured",false,"appSecretConfigured",false,"webhookVerifyTokenConfigured",false);}
 private Map<String,Object> summary(Map<String,Object> row){Map<String,Object> out=new LinkedHashMap<>();out.put("configured",true);out.put("phoneNumberId",value(row,"phone_number_id"));out.put("businessAccountId",value(row,"business_account_id"));out.put("graphApiVersion",value(row,"graph_api_version"));out.put("enabled",Boolean.TRUE.equals(row.get("enabled")));out.put("connectionStatus",value(row,"connection_status"));out.put("verifiedPhoneNumber",value(row,"verified_phone_number"));out.put("verifiedName",value(row,"verified_name"));out.put("connectionError",value(row,"connection_error"));out.put("lastCheckedAt",row.get("last_checked_at")==null?null:row.get("last_checked_at").toString());out.put("accessTokenConfigured",!blank(value(row,"access_token_ciphertext")));out.put("appSecretConfigured",!blank(value(row,"app_secret_ciphertext")));out.put("webhookVerifyTokenConfigured",!blank(value(row,"webhook_verify_token_ciphertext")));return out;}
 private String value(Map<String,Object> row,String key){if(row==null)return null;Object v=row.get(key);return v==null?null:v.toString();}
 private boolean blank(String s){return s==null||s.isBlank();}
}
