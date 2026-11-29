package com.projexa.coaching.finance.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.GrantedAuthority;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FinanceControllerTest {
  private final UUID tenant=UUID.randomUUID();
  private final JdbcTemplate db=mock(JdbcTemplate.class);
  private final ResourceAccess access=mock(ResourceAccess.class);
  private final FinanceController controller=new FinanceController(db,access);

  @AfterEach void clearTenant(){TenantContextHolder.clear();}

  private Authentication auth(String authority){
    Authentication a=mock(Authentication.class);
    when(a.getAuthorities()).thenReturn(List.of((GrantedAuthority)new SimpleGrantedAuthority(authority)));
    return a;
  }

  @Test void financeManageCanListAllInvoicesWithoutStudentId(){
    TenantContextHolder.set(tenant);
    Authentication finance=auth("finance.manage");
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
    assertNotNull(controller.invoices(null,finance));
    verify(access,never()).canAccessStudent(any(UUID.class),any(UUID.class),any(Authentication.class));
  }

  @Test void dashboardReadCanListAllInvoicesWithoutStudentId(){
    TenantContextHolder.set(tenant);
    Authentication reader=auth("dashboard.read");
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());
    assertNotNull(controller.invoices(null,reader));
  }

  @Test void idempotencyKeyCannotBeReusedForDifferentInvoice(){
    TenantContextHolder.set(tenant);
    Authentication finance=auth("finance.manage");
    UUID invoiceId=UUID.randomUUID(),otherInvoice=UUID.randomUUID(),student=UUID.randomUUID(),priorId=UUID.randomUUID();
    Map<String,Object> invoice=Map.of("id",invoiceId,"student_id",student,"amount",new BigDecimal("500.00"),"paid_amount",BigDecimal.ZERO,"status","UNPAID");
    Map<String,Object> prior=Map.of("id",priorId,"invoice_id",otherInvoice,"status","PENDING","amount",new BigDecimal("500.00"),"gateway","MANUAL");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(invoice);
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(prior));
    assertThrows(RuntimeException.class,()->controller.pay(new FinanceController.PaymentRequest(invoiceId,new BigDecimal("500.00"),"MANUAL","same-key"),finance));
    verify(access,never()).canAccessStudent(any(UUID.class),any(UUID.class),any(Authentication.class));
  }

  @Test void idempotencyKeyCannotBeReusedForDifferentGateway(){
    TenantContextHolder.set(tenant);
    Authentication finance=auth("finance.manage");
    UUID invoiceId=UUID.randomUUID(),student=UUID.randomUUID(),priorId=UUID.randomUUID();
    Map<String,Object> invoice=Map.of("id",invoiceId,"student_id",student,"amount",new BigDecimal("500.00"),"paid_amount",BigDecimal.ZERO,"status","UNPAID");
    Map<String,Object> prior=Map.of("id",priorId,"invoice_id",invoiceId,"status","PENDING","amount",new BigDecimal("500.00"),"gateway","UPI_QR");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(invoice);
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(prior));
    assertThrows(RuntimeException.class,()->controller.pay(new FinanceController.PaymentRequest(invoiceId,new BigDecimal("500.00"),"MANUAL","same-key"),finance));
  }

  @Test void verificationIssuesReceiptAndUpdatesInvoice(){
    TenantContextHolder.set(tenant);
    UUID paymentId=UUID.randomUUID(),invoiceId=UUID.randomUUID();
    Map<String,Object> payment=Map.of("id",paymentId,"invoice_id",invoiceId,"amount",new BigDecimal("125.50"),"status","PENDING");
    Map<String,Object> invoice=Map.of("amount",new BigDecimal("500.00"),"paid_amount",BigDecimal.ZERO,"status","UNPAID");
    String receipt="RCPT-"+paymentId.toString().toUpperCase(Locale.ROOT);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(payment).thenReturn(invoice);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn(receipt);
    Map<String,Object> result=controller.verifyPayment(paymentId);
    assertEquals("SUCCESS",result.get("status"));
    assertEquals(receipt,result.get("receiptNumber"));
    assertEquals(false,result.get("idempotent"));
    verify(db,times(3)).update(anyString(),any(Object[].class));
  }

  @Test void repeatedVerificationReturnsExistingReceiptWithoutReapplyingBalance(){
    TenantContextHolder.set(tenant);
    UUID paymentId=UUID.randomUUID(),invoiceId=UUID.randomUUID();
    Map<String,Object> payment=Map.of("id",paymentId,"invoice_id",invoiceId,"amount",new BigDecimal("125.50"),"status","SUCCESS");
    String receipt="RCPT-"+paymentId.toString().toUpperCase(Locale.ROOT);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(payment);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn(receipt);
    Map<String,Object> result=controller.verifyPayment(paymentId);
    assertEquals(receipt,result.get("receiptNumber"));
    assertEquals(true,result.get("idempotent"));
    verify(db,times(1)).update(anyString(),any(Object[].class));
  }

  @Test void invoiceAmountWithUnrepresentableFractionIsRejectedBeforeWrites(){
    TenantContextHolder.set(tenant);
    var request=new FinanceController.InvoiceRequest(UUID.randomUUID(),null,null,new BigDecimal("0.001"),LocalDate.now());
    assertThrows(RuntimeException.class,()->controller.createInvoice(request));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
}
