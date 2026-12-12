package com.projexa.coaching.whatsapp;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class WhatsAppCredentialCipherTest {
 private final String key=Base64.getEncoder().encodeToString(new byte[32]);
 @Test void roundTripAndTenantBinding(){UUID tenant=UUID.randomUUID();var cipher=new WhatsAppCredentialCipher(key);String secret="sample-access-token-not-a-real-credential";String encrypted=cipher.encrypt(tenant,secret);assertNotEquals(secret,encrypted);assertEquals(secret,cipher.decrypt(tenant,encrypted));assertThrows(IllegalStateException.class,()->cipher.decrypt(UUID.randomUUID(),encrypted));}
 @Test void recipientFingerprintIsStableAndTenantScoped(){UUID tenant=UUID.randomUUID();var cipher=new WhatsAppCredentialCipher(key);String a=cipher.fingerprint(tenant,"+919876543210");assertEquals(a,cipher.fingerprint(tenant,"+919876543210"));assertNotEquals(a,cipher.fingerprint(UUID.randomUUID(),"+919876543210"));assertNotEquals("+919876543210",a);}
 @Test void missingOrInvalidKeyFailsClosed(){assertThrows(IllegalStateException.class,()->new WhatsAppCredentialCipher("").encrypt(UUID.randomUUID(),"secret"));assertThrows(IllegalStateException.class,()->new WhatsAppCredentialCipher("bad-key").encrypt(UUID.randomUUID(),"secret"));assertNull(new WhatsAppCredentialCipher(key).encrypt(UUID.randomUUID()," "));}
}
