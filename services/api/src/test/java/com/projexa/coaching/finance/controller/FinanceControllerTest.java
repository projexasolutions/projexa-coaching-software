package com.projexa.coaching.finance.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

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
  private final DomainEventPublisher eventPublisher=mock(DomainEventPublisher.class);
  private final FinanceController controller=new FinanceController(db,access,eventPublisher);

  @AfterEach void clearTenant(){TenantContextHolder.clear();}

  private Authentication auth(String authority){
    Authentication a=mock(Authentication.class);
    doReturn(List.of(new SimpleGrantedAuthority(authority))).when(a).getAuthorities();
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

  @Test void idempotentRetryOfVerifiedPaymentReturnsReceiptNumber(){
    TenantContextHolder.set(tenant);
    Authentication finance=auth("finance.manage");
    UUID invoiceId=UUID.randomUUID(),student=UUID.randomUUID(),paymentId=UUID.randomUUID();
    Map<String,Object> invoice=Map.of("id",invoiceId,"student_id",student,"amount",new BigDecimal("500.00"),"paid_amount",new BigDecimal("125.00"),"status","PARTIALLY_PAID");
    Map<String,Object> prior=Map.of("id",paymentId,"invoice_id",invoiceId,"status","SUCCESS","amount",new BigDecimal("125.00"),"gateway","MANUAL","receipt_number","RCPT-TEST");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(invoice);
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(prior));
    Map<String,Object> result=controller.pay(new FinanceController.PaymentRequest(invoiceId,new BigDecimal("125.00"),"MANUAL","same-key-123"),finance);
    assertEquals("SUCCESS",result.get("status"));
    assertEquals(paymentId,result.get("paymentId"));
    assertEquals("RCPT-TEST",result.get("receiptNumber"));
    assertEquals(true,result.get("verified"));
    assertEquals(true,result.get("idempotent"));
    verify(db,never()).update(anyString(),any(Object[].class));
    verify(eventPublisher,never()).publish(any(DomainEvent.class));
  }

  @Test void verificationIssuesReceiptAndUpdatesInvoice(){
    TenantContextHolder.set(tenant);
    UUID paymentId=UUID.randomUUID(),invoiceId=UUID.randomUUID(),student=UUID.randomUUID();
    Map<String,Object> payment=Map.of("id",paymentId,"invoice_id",invoiceId,"amount",new BigDecimal("125.50"),"status","PENDING");
    Map<String,Object> invoice=Map.of("student_id",student,"amount",new BigDecimal("500.00"),"paid_amount",BigDecimal.ZERO,"status","UNPAID");
    String receipt="RCPT-"+paymentId.toString().toUpperCase(Locale.ROOT);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(payment).thenReturn(invoice);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    when(db.queryForObject(anyString(),eq(String.class),any(Object[].class))).thenReturn(receipt);
    Map<String,Object> result=controller.verifyPayment(paymentId);
    assertEquals("SUCCESS",result.get("status"));
    assertEquals(receipt,result.get("receiptNumber"));
    assertEquals(false,result.get("idempotent"));
    verify(db,times(3)).update(anyString(),any(Object[].class));
    var event=org.mockito.ArgumentCaptor.forClass(DomainEvent.class);
    verify(eventPublisher).publish(event.capture());
    assertEquals("finance.payment.confirmed",event.getValue().eventType());
    assertEquals(paymentId,event.getValue().aggregateId());
    assertEquals(student,event.getValue().payload() instanceof Map<?,?> p ? p.get("studentId") : null);
    assertEquals(new BigDecimal("374.50"),event.getValue().payload() instanceof Map<?,?> p ? p.get("remainingBalance") : null);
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
    verify(eventPublisher,never()).publish(any(DomainEvent.class));
  }

  @Test void invoiceAmountWithUnrepresentableFractionIsRejectedBeforeWrites(){
    TenantContextHolder.set(tenant);
    var request=new FinanceController.InvoiceRequest(UUID.randomUUID(),null,null,new BigDecimal("0.001"),LocalDate.now());
    assertThrows(RuntimeException.class,()->controller.createInvoice(request));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
  @Test void duplicateInvoiceNumberDoesNotPublishInvoiceCreatedEvent(){
    TenantContextHolder.set(tenant);
    UUID student=UUID.randomUUID();
    when(db.queryForObject(eq("select count(*) from students where id=? and tenant_id=?"),eq(Integer.class),eq(student),eq(tenant))).thenReturn(1);
    when(db.update(anyString(),any(Object[].class))).thenReturn(0);
    var request=new FinanceController.InvoiceRequest(student,null,"DUPLICATE-INV",new BigDecimal("500.00"),LocalDate.of(2026,12,1));
    var error=assertThrows(com.projexa.coaching.common.exceptions.ApiException.class,()->controller.createInvoice(request));
    assertEquals("INVOICE_NUMBER_CONFLICT",error.getCode());
    ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
    verify(db).update(sql.capture(),any(Object[].class));
    assertTrue(sql.getValue().contains("on conflict(tenant_id,invoice_number) do nothing"));
    verify(db,never()).queryForMap(anyString(),any(Object[].class));
    verify(eventPublisher,never()).publish(any(DomainEvent.class));
  }

  @Test void invoiceCreationPublishesTransactionalEvent(){
    TenantContextHolder.set(tenant);
    UUID student=UUID.randomUUID(),invoiceId=UUID.randomUUID();
    Map<String,Object> saved=Map.of("id",invoiceId,"student_id",student,"invoice_number","INV-TEST","amount",new BigDecimal("500.00"));
    when(db.queryForObject(eq("select count(*) from students where id=? and tenant_id=?"),eq(Integer.class),eq(student),eq(tenant))).thenReturn(1);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1);
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(saved);
    controller.createInvoice(new FinanceController.InvoiceRequest(student,null,"INV-TEST",new BigDecimal("500.00"),LocalDate.of(2026,12,1)));
    var event=org.mockito.ArgumentCaptor.forClass(DomainEvent.class);
    verify(eventPublisher).publish(event.capture());
    assertEquals("finance.invoice.created",event.getValue().eventType());
    assertNotNull(event.getValue().aggregateId());
    assertEquals(event.getValue().aggregateId(),event.getValue().payload() instanceof Map<?,?> p ? p.get("invoiceId") : null);
  }

  @Test void invoiceBalanceUpdateFailureRejectsPaymentVerification(){
    TenantContextHolder.set(tenant);
    UUID paymentId=UUID.randomUUID(),invoiceId=UUID.randomUUID(),studentId=UUID.randomUUID();
    Map<String,Object> payment=Map.of("id",paymentId,"invoice_id",invoiceId,"amount",new BigDecimal("125.50"),"status","PENDING");
    Map<String,Object> invoice=Map.of("student_id",studentId,"amount",new BigDecimal("500.00"),"paid_amount",BigDecimal.ZERO,"status","UNPAID");
    when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(payment).thenReturn(invoice);
    when(db.update(anyString(),any(Object[].class))).thenReturn(1,0);
    assertThrows(RuntimeException.class,()->controller.verifyPayment(paymentId));
    verify(db,times(2)).update(anyString(),any(Object[].class));
    verify(eventPublisher,never()).publish(any(DomainEvent.class));
    verify(db,never()).queryForObject(anyString(),eq(String.class),any(Object[].class));
  }

}
