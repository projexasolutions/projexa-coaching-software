package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;

public interface MetaWhatsAppCloudApi {
    ConnectionResult testConnection(String phoneNumberId, String accessToken, String graphApiVersion);
    TemplateSyncResult listTemplates(String businessAccountId, String accessToken, String graphApiVersion);
    SendResult sendTemplate(String phoneNumberId, String accessToken, String graphApiVersion,
                            String recipientE164, String templateName, String language, JsonNode components);

    record ConnectionResult(boolean connected, String verifiedPhoneNumber, String verifiedName, String error) {
        public static ConnectionResult success(String number, String name) { return new ConnectionResult(true, number, name, null); }
        public static ConnectionResult failure(String error) { return new ConnectionResult(false, null, null, error); }
    }
    record ProviderTemplate(String id, String name, String language, String category, String status,
                           int variableCount, String componentsJson, Instant lastUpdatedAt) {
        public ProviderTemplate(String id, String name, String language, String category, String status,
                                int variableCount, String componentsJson) {
            this(id, name, language, category, status, variableCount, componentsJson, null);
        }
    }
    record TemplateSyncResult(boolean successful, List<ProviderTemplate> templates, String error) {
        public TemplateSyncResult { templates = templates == null ? List.of() : List.copyOf(templates); }
        public static TemplateSyncResult success(List<ProviderTemplate> templates) { return new TemplateSyncResult(true, templates, null); }
        public static TemplateSyncResult failure(String error) { return new TemplateSyncResult(false, List.of(), error); }
    }
    record SendResult(boolean successful, String providerMessageId, boolean retryable, boolean ambiguous,
                      String errorCode, String error) {
        public static SendResult success(String messageId) { return new SendResult(true, messageId, false, false, null, null); }
        public static SendResult failure(String error, boolean retryable, boolean ambiguous, String errorCode) {
            return new SendResult(false, null, retryable, ambiguous, errorCode, error);
        }
    }
}
