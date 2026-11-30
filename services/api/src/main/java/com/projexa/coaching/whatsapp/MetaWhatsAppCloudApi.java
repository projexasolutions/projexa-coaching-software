package com.projexa.coaching.whatsapp;
public interface MetaWhatsAppCloudApi {
 ConnectionResult testConnection(String phoneNumberId,String accessToken,String graphApiVersion);
 record ConnectionResult(boolean connected,String verifiedPhoneNumber,String verifiedName,String error){
  public static ConnectionResult success(String number,String name){return new ConnectionResult(true,number,name,null);}
  public static ConnectionResult failure(String error){return new ConnectionResult(false,null,null,error);}
 }
}
