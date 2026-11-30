package com.projexa.coaching.whatsapp;
import java.util.List;
public interface MetaWhatsAppCloudApi {
    ConnectionResult testConnection(String phoneNumberId, String accessToken, String graphApiVersion);
    TemplateSyncResult listTemplates(String businessAccountId, String accessToken, String graphApiVersion);
    record ConnectionResult(boolean connected, String verifiedPhoneNumber, String verifiedName, String error) {
        public static ConnectionResult success(String number, String name) { return new ConnectionResult(true, number, name, null); }
        public static ConnectionResult failure(String error) { return new ConnectionResult(false, null, null, error); }
    }
    record ProviderTemplate(String id, String name, String language, String category, String status,
                           int variableCount, String componentsJson) {}
    record TemplateSyncResult(boolean successful, List<ProviderTemplate> templates, String error) {
        public TemplateSyncResult { templates = templates == null ? List.of() : List.copyOf(templates); }
        public static TemplateSyncResult success(List<ProviderTemplate> templates) { return new TemplateSyncResult(true, templates, null); }
        public static TemplateSyncResult failure(String error) { return new TemplateSyncResult(false, List.of(), error); }
    }
}
