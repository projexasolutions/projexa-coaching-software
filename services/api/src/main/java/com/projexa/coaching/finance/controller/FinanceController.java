package com.projexa.coaching.finance.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.exceptions.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import com.projexa.coaching.common.security.ResourceAccess;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

@RestController @RequestMapping("/api/v1/finance")
public class FinanceController {
  private final JdbcTemplate db; private final ResourceAccess access; private final DomainEventPublisher eventPublisher;
  public FinanceController(JdbcTemplate db,ResourceAccess access,DomainEventPublisher eventPublisher){this.db=db;this.access=access;this.eventPublisher=eventPublisher;}

  @GetMapping("/invoices")
  @PreAuthorize("hasAnyAuthority('finance.manage','dashboard.read') or hasAnyRole('INSTITUTE_OWNER','INSTITUTE_ADMIN','STUDENT','PARENT')")
  public List<Map<String,Object>> invoices(@RequestParam(required=false) UUID studentId,Authentication auth){
    UUID t=TenantContextHolder.getRequired();
    boolean financeRead=canReadAllInvoices(auth);
    if(studentId==null&&!financeRead)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"studentId is required");
    if(studentId!=null&&!financeRead&&!access.canAccessStudent(t,studentId,auth))throw new org.springframework.security.access.AccessDeniedException("Student resource is not accessible");
    if(studentId==null)return db.queryForList("select i.*,s.first_name,s.last_name from invoices i join students s on s.id=i.student_id and s.tenant_id=i.tenant_id where i.tenant_id=? order by i.due_date desc",t);
    return db.queryForList("select * from invoices where tenant_id=? and student_id=? order by due_date desc",t,studentId);
  }

  @PostMapping("/invoices")
  @PreAuthorize("hasAuthority('finance.manage') or hasAnyRole('INSTITUTE_OWNER','INSTITUTE_ADMIN')")
  @Transactional
  public Map<String,Object> createInvoice(@RequestBody InvoiceRequest req){
    UUID t=TenantContextHolder.getRequired();
    if(req==null||req.studentId()==null)throw new ApiException("VALIDATION_ERROR","Student is required");
    BigDecimal amount=money(req.amount(),"Invoice amount");
    if(req.dueDate()==null)throw new ApiException("VALIDATION_ERROR","Due date is required");
    if(db.queryForObject("select count(*) from students where id=? and tenant_id=?",Integer.class,req.studentId(),t)==0)throw new ApiException("VALIDATION_ERROR","Student is invalid for this institute");
    if(req.installmentId()!=null&&db.queryForObject("select count(*) from fee_installments fi join fee_plans fp on fp.id=fi.fee_plan_id where fi.id=? and fi.tenant_id=? and fp.tenant_id=?",Integer.class,req.installmentId(),t,t)==0)throw new ApiException("VALIDATION_ERROR","Installment is invalid for this institute");
    UUID id=UUID.randomUUID();
    String number=req.invoiceNumber()==null||req.invoiceNumber().isBlank()?nextInvoiceNumber():req.invoiceNumber().trim();
    if(number.length()>100)throw new ApiException("VALIDATION_ERROR","Invoice number must not exceed 100 characters");
    int inserted=db.update("insert into invoices(id,tenant_id,student_id,installment_id,invoice_number,amount,paid_amount,due_date,status) values(?,?,?,?,?,?,0,?,?) on conflict(tenant_id,invoice_number) do nothing",id,t,req.studentId(),req.installmentId(),number,amount,req.dueDate(),"UNPAID");
    if(inserted!=1)throw new ApiException("INVOICE_NUMBER_CONFLICT","Invoice number already exists for this institute");
    Map<String,Object> payload=new LinkedHashMap<>();
    payload.put("invoiceId",id);payload.put("studentId",req.studentId());payload.put("installmentId",req.installmentId());
    payload.put("invoiceNumber",number);payload.put("amount",amount);payload.put("dueDate",req.dueDate().toString());payload.put("status","UNPAID");
    eventPublisher.publish(new DomainEvent(UUID.randomUUID().toString(),t,"INVOICE","finance.invoice.created",id,payload));
    return db.queryForMap("select * from invoices where id=? and tenant_id=?",id,t);
  }

  @PostMapping("/payments")
  @PreAuthorize("hasAuthority('finance.manage') or hasAnyRole('INSTITUTE_OWNER','INSTITUTE_ADMIN','STUDENT','PARENT')")
  @Transactional
  public Map<String,Object> pay(@RequestBody PaymentRequest req,Authentication auth){
    UUID t=TenantContextHolder.getRequired();
    if(req==null || req.invoiceId()==null) throw new ApiException("VALIDATION_ERROR","Invoice is required");
    BigDecimal amount=money(req.amount(),"Payment amount");
    Map<String,Object> inv=db.queryForMap("select id,student_id,amount,paid_amount,status from invoices where id=? and tenant_id=? for update",req.invoiceId(),t);
    UUID invoiceStudent=(UUID)inv.get("student_id");
    if(!isFinanceStaff(auth)&&!access.canAccessStudent(t,invoiceStudent,auth))throw new org.springframework.security.access.AccessDeniedException("Invoice is not accessible");
    String gateway=req.gateway()==null||req.gateway().isBlank()?"MANUAL":req.gateway().trim().toUpperCase(Locale.ROOT);
    if(!Set.of("MANUAL","UPI_QR","RAZORPAY").contains(gateway))throw new ApiException("VALIDATION_ERROR","Unsupported payment gateway");
    String idempotencyKey=req.idempotencyKey()==null?null:req.idempotencyKey().trim();
    if(idempotencyKey==null||idempotencyKey.isBlank())idempotencyKey=UUID.randomUUID().toString();
    if(idempotencyKey.length()>200)throw new ApiException("VALIDATION_ERROR","Idempotency key must not exceed 200 characters");

    List<Map<String,Object>> existing=db.queryForList("select p.id,p.invoice_id,p.status,p.amount,p.gateway,r.receipt_number from payments p left join receipts r on r.payment_id=p.id and r.tenant_id=p.tenant_id where p.tenant_id=? and p.idempotency_key=?",t,idempotencyKey);
    if(!existing.isEmpty())return existingPayment(existing.get(0),req.invoiceId(),amount,gateway);

    BigDecimal due=decimal(inv.get("amount")).subtract(decimal(inv.get("paid_amount")));
    if(amount.compareTo(BigDecimal.ZERO)<=0||amount.compareTo(due)>0)throw new ApiException("VALIDATION_ERROR","Invalid payment amount");
    UUID payment=UUID.randomUUID();
    List<UUID> inserted=db.query("insert into payments(id,tenant_id,invoice_id,amount,gateway,status,paid_at,idempotency_key) values(?,?,?,?,?,?,?,?) on conflict(tenant_id,idempotency_key) do nothing returning id",
      (rs,rowNum)->(UUID)rs.getObject(1),payment,t,req.invoiceId(),amount,gateway,"PENDING",null,idempotencyKey);
    if(inserted.isEmpty()){
      Map<String,Object> prior=db.queryForMap("select id,invoice_id,status,amount,gateway from payments where tenant_id=? and idempotency_key=?",t,idempotencyKey);
      return existingPayment(prior,req.invoiceId(),amount,gateway);
    }
    return Map.of("paymentId",payment,"invoiceId",req.invoiceId(),"status","PENDING","verified",false,"idempotent",false);
  }

  @PostMapping("/payments/{paymentId}/verify")
  @PreAuthorize("hasAuthority('finance.manage') or hasAnyRole('INSTITUTE_OWNER','INSTITUTE_ADMIN')")
  @Transactional
  public Map<String,Object> verifyPayment(@PathVariable UUID paymentId){
    UUID t=TenantContextHolder.getRequired();
    Map<String,Object> payment=db.queryForMap("select id,invoice_id,amount,status from payments where id=? and tenant_id=? for update",paymentId,t);
    UUID invoiceId=(UUID)payment.get("invoice_id");
    String status=String.valueOf(payment.get("status"));
    if("SUCCESS".equals(status)){
      String receiptNumber=ensureReceipt(t,paymentId);
      return Map.of("paymentId",paymentId,"invoiceId",invoiceId,"status","SUCCESS","verified",true,"idempotent",true,"receiptNumber",receiptNumber);
    }
    if(!"PENDING".equals(status))throw new ApiException("PAYMENT_STATE_ERROR","Only pending payments can be verified");
    Map<String,Object> inv=db.queryForMap("select student_id,amount,paid_amount,status from invoices where id=? and tenant_id=? for update",invoiceId,t);
    BigDecimal amount=decimal(payment.get("amount"));
    BigDecimal due=decimal(inv.get("amount")).subtract(decimal(inv.get("paid_amount")));
    if(amount.signum()<=0||amount.compareTo(due)>0)throw new ApiException("PAYMENT_BALANCE_ERROR","Payment exceeds invoice balance");
    if(db.update("update payments set status='SUCCESS',paid_at=? where id=? and tenant_id=? and status='PENDING'",LocalDateTime.now(),paymentId,t)!=1)throw new ApiException("PAYMENT_STATE_ERROR","Payment could not be verified");
    if(db.update("update invoices set paid_amount=paid_amount+?,status=case when paid_amount+?>=amount then 'PAID' else 'PARTIALLY_PAID' end where id=? and tenant_id=?",amount,amount,invoiceId,t)!=1)
      throw new ApiException("PAYMENT_STATE_ERROR","Invoice balance could not be updated");
    String receiptNumber=ensureReceipt(t,paymentId);
    BigDecimal newPaid=decimal(inv.get("paid_amount")).add(amount);
    BigDecimal invoiceTotal=decimal(inv.get("amount"));
    BigDecimal remaining=invoiceTotal.subtract(newPaid);
    String invoiceStatus=remaining.signum()<=0?"PAID":"PARTIALLY_PAID";
    Map<String,Object> payload=new LinkedHashMap<>();
    payload.put("paymentId",paymentId);payload.put("invoiceId",invoiceId);payload.put("studentId",inv.get("student_id"));
    payload.put("amount",amount);payload.put("receiptNumber",receiptNumber);payload.put("paidAmount",newPaid);
    payload.put("remainingBalance",remaining);payload.put("invoiceStatus",invoiceStatus);payload.put("verifiedAt",LocalDateTime.now().toString());
    eventPublisher.publish(new DomainEvent(UUID.randomUUID().toString(),t,"PAYMENT","finance.payment.confirmed",paymentId,payload));
    return Map.of("paymentId",paymentId,"invoiceId",invoiceId,"status","SUCCESS","verified",true,"idempotent",false,"receiptNumber",receiptNumber);
  }

  @GetMapping("/payments/pending")
  @PreAuthorize("hasAuthority('finance.manage') or hasAnyRole('INSTITUTE_OWNER','INSTITUTE_ADMIN')")
  public List<Map<String,Object>> pendingPayments(){
    UUID t=TenantContextHolder.getRequired();
    return db.queryForList("""
      select p.id,p.invoice_id,p.amount,p.gateway,p.status,p.created_at,
             i.invoice_number,s.id student_id,s.first_name,s.last_name,s.admission_number
      from payments p
      join invoices i on i.id=p.invoice_id and i.tenant_id=p.tenant_id
      join students s on s.id=i.student_id and s.tenant_id=p.tenant_id
      where p.tenant_id=? and p.status='PENDING'
      order by p.created_at asc
    """,t);
  }

  @GetMapping("/summary")
  @PreAuthorize("hasAnyAuthority('finance.manage','dashboard.read')")
  public Map<String,Object> summary(){
    UUID t=TenantContextHolder.getRequired();
    return db.queryForMap("select count(*) invoices,coalesce(sum(amount),0) billed,coalesce(sum(paid_amount),0) collected,coalesce(sum(amount-paid_amount),0) outstanding from invoices where tenant_id=?",t);
  }

  private Map<String,Object> existingPayment(Map<String,Object> prior,UUID invoiceId,BigDecimal amount,String gateway){
    UUID priorInvoice=(UUID)prior.get("invoice_id");
    BigDecimal priorAmount=decimal(prior.get("amount"));
    String priorGateway=String.valueOf(prior.get("gateway"));
    if(!invoiceId.equals(priorInvoice)||amount.compareTo(priorAmount)!=0||!gateway.equals(priorGateway))throw new ApiException("IDEMPOTENCY_CONFLICT","Idempotency key was already used for a different invoice, amount, or gateway.");
    Map<String,Object> result=new LinkedHashMap<>();
    result.put("paymentId",prior.get("id"));result.put("invoiceId",priorInvoice);result.put("status",prior.get("status"));
    result.put("verified","SUCCESS".equals(prior.get("status")));result.put("idempotent",true);
    if(prior.get("receipt_number")!=null)result.put("receiptNumber",prior.get("receipt_number"));
    return result;
  }

  private String ensureReceipt(UUID tenantId,UUID paymentId){
    String receiptNumber="RCPT-"+paymentId.toString().toUpperCase(Locale.ROOT);
    db.update("insert into receipts(tenant_id,payment_id,receipt_number) values(?,?,?) on conflict(payment_id) do nothing",tenantId,paymentId,receiptNumber);
    String stored=db.queryForObject("select receipt_number from receipts where tenant_id=? and payment_id=?",String.class,tenantId,paymentId);
    if(stored==null)throw new ApiException("RECEIPT_ERROR","Receipt could not be issued");
    return stored;
  }

  private boolean hasAuthority(Authentication auth,String authority){return auth.getAuthorities().stream().anyMatch(a->authority.equals(a.getAuthority()));}
  private boolean isFinanceStaff(Authentication auth){return access.isStaff(auth)||hasAuthority(auth,"finance.manage");}
  private boolean canReadAllInvoices(Authentication auth){return access.isStaff(auth)||hasAuthority(auth,"finance.manage")||hasAuthority(auth,"dashboard.read");}
  private BigDecimal money(BigDecimal value,String label){
    if(value==null||value.signum()<=0)throw new ApiException("VALIDATION_ERROR",label+" must be greater than zero");
    try{value=value.setScale(2,RoundingMode.UNNECESSARY);}catch(ArithmeticException e){throw new ApiException("VALIDATION_ERROR",label+" must have at most two decimal places");}
    if(value.precision()>12)throw new ApiException("VALIDATION_ERROR",label+" exceeds the supported maximum");
    return value;
  }
  private BigDecimal decimal(Object value){return value instanceof BigDecimal b?b:new BigDecimal(String.valueOf(value));}
  private String nextInvoiceNumber(){
    Long n=db.queryForObject("select nextval('invoice_number_seq')",Long.class);
    return "INV-"+LocalDate.now().getYear()+"-"+String.format(Locale.ROOT,"%08d",n);
  }
  public record InvoiceRequest(UUID studentId,UUID installmentId,String invoiceNumber,BigDecimal amount,LocalDate dueDate){}
  public record PaymentRequest(UUID invoiceId,BigDecimal amount,String gateway,String idempotencyKey){}
}
