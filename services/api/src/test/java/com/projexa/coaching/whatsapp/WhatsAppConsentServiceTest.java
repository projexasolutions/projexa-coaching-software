package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppConsentServiceTest {
    private final UUID tenant=UUID.randomUUID();
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final WhatsAppCredentialCipher cipher=new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private final WhatsAppConsentService service=new WhatsAppConsentService(db,cipher);
    @Test void optInStoresEncryptedNumberAndEvidenceEvent(){
        String recipient="+919876543210";service.optIn(tenant,recipient,"WEB_FORM","form-1234");
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);verify(db,times(2)).update(sql.capture(),args.capture());
        Object[] current=args.getAllValues().get(0);assertEquals(tenant,current[0]);assertEquals(cipher.fingerprint(tenant,recipient),current[1]);
        assertEquals(recipient,cipher.decrypt(tenant,String.valueOf(current[2])));assertEquals("WEB_FORM",current[3]);assertEquals("form-1234",current[4]);
        assertTrue(sql.getAllValues().get(1).contains("'OPT_IN'"));assertEquals("WEB_FORM",args.getAllValues().get(1)[2]);
    }
    @Test void optOutWritesRevocationAndEvent(){
        service.optOut(tenant,"+919876543210","USER_REQUEST","request-123");
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);verify(db,times(2)).update(sql.capture(),args.capture());
        assertTrue(sql.getAllValues().get(0).contains("'REVOKED'"));assertTrue(sql.getAllValues().get(1).contains("'OPT_OUT'"));assertEquals("USER_REQUEST",args.getAllValues().get(1)[2]);
    }
    @Test void invalidEvidenceAndSourceAreRejectedBeforeDatabaseWrite(){
        assertThrows(IllegalArgumentException.class,()->service.optIn(tenant,"+919876543210","WEB_FORM",""));
        assertThrows(IllegalArgumentException.class,()->service.optOut(tenant,"+919876543210","UNKNOWN",""));
        verify(db,never()).update(anyString(),any(Object[].class));
    }
}