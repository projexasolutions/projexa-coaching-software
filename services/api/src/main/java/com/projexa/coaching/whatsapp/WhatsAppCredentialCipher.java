package com.projexa.coaching.whatsapp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Base64;
import java.util.UUID;
@Component
public class WhatsAppCredentialCipher {
 private static final int IV_BYTES=12, TAG_BITS=128;
 private static final SecureRandom RANDOM=new SecureRandom();
 private final String encodedKey;
 public WhatsAppCredentialCipher(@Value("${app.whatsapp.encryption-key:}") String encodedKey){this.encodedKey=encodedKey;}
 public String encrypt(UUID tenantId,String plaintext){
  if(plaintext==null||plaintext.isBlank())return null;
  try{byte[] iv=new byte[IV_BYTES];RANDOM.nextBytes(iv);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
   c.init(Cipher.ENCRYPT_MODE,key(),new GCMParameterSpec(TAG_BITS,iv));c.updateAAD(aad(tenantId));
   byte[] data=c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));byte[] payload=new byte[iv.length+data.length];
   System.arraycopy(iv,0,payload,0,iv.length);System.arraycopy(data,0,payload,iv.length,data.length);
   return Base64.getEncoder().encodeToString(payload);
  }catch(Exception ex){if(ex instanceof IllegalStateException state)throw state;throw new IllegalStateException("Unable to encrypt WhatsApp credentials.");}
 }
 public String fingerprint(UUID tenantId,String value){
  if(value==null||value.isBlank())throw new IllegalArgumentException("Recipient fingerprint input is required.");
  try{Mac derive=Mac.getInstance("HmacSHA256");derive.init(new SecretKeySpec(key().getEncoded(),"HmacSHA256"));byte[] derived=derive.doFinal("whatsapp-recipient-fingerprint-v1".getBytes(StandardCharsets.UTF_8));
   Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(derived,"HmacSHA256"));mac.update(aad(tenantId));mac.update((byte)0);return HexFormat.of().formatHex(mac.doFinal(value.trim().getBytes(StandardCharsets.UTF_8)));
  }catch(Exception ex){throw new IllegalStateException("Unable to fingerprint WhatsApp recipient.");}
 }
 public String decrypt(UUID tenantId,String encrypted){
  if(encrypted==null||encrypted.isBlank())return null;
  try{byte[] payload=Base64.getDecoder().decode(encrypted);if(payload.length<=IV_BYTES+16)throw new IllegalArgumentException();
   byte[] iv=new byte[IV_BYTES],data=new byte[payload.length-IV_BYTES];System.arraycopy(payload,0,iv,0,IV_BYTES);System.arraycopy(payload,IV_BYTES,data,0,data.length);
   Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(TAG_BITS,iv));c.updateAAD(aad(tenantId));
   return new String(c.doFinal(data),StandardCharsets.UTF_8);
  }catch(Exception ex){if(ex instanceof IllegalStateException state)throw state;throw new IllegalStateException("Unable to decrypt WhatsApp credentials.");}
 }
 private SecretKeySpec key(){
  if(encodedKey==null||encodedKey.isBlank())throw new IllegalStateException("WhatsApp credential encryption is not configured.");
  try{byte[] bytes=Base64.getDecoder().decode(encodedKey);if(bytes.length!=32)throw new IllegalArgumentException();return new SecretKeySpec(bytes,"AES");}
  catch(IllegalArgumentException ex){throw new IllegalStateException("WhatsApp credential encryption key must be Base64-encoded 32-byte data.");}
 }
 private byte[] aad(UUID tenant){return tenant.toString().getBytes(StandardCharsets.UTF_8);}
}
