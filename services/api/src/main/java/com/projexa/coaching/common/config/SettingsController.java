package com.projexa.coaching.common.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/settings")
public class SettingsController {
    private static final int MAX_SETTINGS_JSON_BYTES = 32 * 1024;
    private static final TypeReference<Map<String,Object>> SETTINGS_TYPE = new TypeReference<>() {};

    private final JdbcTemplate db;
    private final ObjectMapper mapper = new ObjectMapper();

    public SettingsController(JdbcTemplate db) { this.db = db; }

    @GetMapping
    @PreAuthorize("hasRole('INSTITUTE_OWNER') or hasAuthority('settings.manage')")
    public Map<String,Object> get() {
        UUID tenant = TenantContextHolder.getRequired();
        String json;
        try {
            json = db.queryForObject(
                    "select settings::text from tenant_settings where tenant_id=?",
                    String.class, tenant);
        } catch (EmptyResultDataAccessException missing) {
            return Map.of();
        }
        try {
            Map<String,Object> settings = mapper.readValue(json, SETTINGS_TYPE);
            if (settings == null) throw new IllegalStateException("Stored institute settings must be a JSON object.");
            return settings;
        } catch (JsonProcessingException invalidJson) {
            throw new IllegalStateException("Stored institute settings could not be read.", invalidJson);
        }
    }

    @PutMapping
    @PreAuthorize("hasRole('INSTITUTE_OWNER') or hasAuthority('settings.manage')")
    public Map<String,Object> put(@RequestBody Map<String,Object> settings) {
        if (settings == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Settings must be a JSON object.");
        UUID tenant = TenantContextHolder.getRequired();
        final String json;
        try {
            json = mapper.writeValueAsString(settings);
        } catch (JsonProcessingException invalidJson) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Settings payload is invalid.");
        }
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_SETTINGS_JSON_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Settings payload exceeds the storage limit.");
        }
        db.update("insert into tenant_settings(tenant_id,settings) values(?,cast(? as jsonb)) "
                + "on conflict(tenant_id) do update set settings=excluded.settings", tenant, json);
        return settings;
    }
}
