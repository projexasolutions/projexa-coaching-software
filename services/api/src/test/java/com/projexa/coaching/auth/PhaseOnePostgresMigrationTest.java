package com.projexa.coaching.auth;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import java.sql.DriverManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
class PhaseOnePostgresMigrationTest {
 @Test void allMigrationsIncludingPhaseOneAuthMigrationsApplyToFreshPostgres()throws Exception{
  String url=System.getenv("PHASE1_TEST_DATABASE_URL");assumeTrue(url!=null&&!url.isBlank(),"PostgreSQL integration service is configured in CI.");
  String username=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_USERNAME","projexa"),password=System.getenv().getOrDefault("PHASE1_TEST_DATABASE_PASSWORD","integration-test-only");
  Flyway flyway=Flyway.configure().dataSource(url,username,password).locations("classpath:db/migration").cleanDisabled(true).load();var result=flyway.migrate();assertTrue(result.success);assertTrue(flyway.info().applied().length>=57);assertEquals("57",flyway.info().current().getVersion().getVersion());
  try(var connection=DriverManager.getConnection(url,username,password);var statement=connection.createStatement()){
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='institute_signup_verifications')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='account_invitations')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='password_reset_tokens')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='account_invitations' and column_name='revoked_at')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='users.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='roles.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='homework.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='uq_attempt_answers_attempt_question')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='outbox_events' and column_name='claimed_at')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='outbox_events' and column_name='last_error')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_outbox_stale_claims')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='automation_runs' and column_name='event_payload')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='automation_runs' and column_name='action_snapshot')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='automation_runs' and column_name='next_attempt_at')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='automation_run_actions')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_automation_retry_due')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='automation_runs' and column_name='claim_token')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='outbox_events' and column_name='claim_token')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='tenant_whatsapp_settings')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='whatsapp.settings.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from role_permissions rp join roles r on r.id=rp.role_id join permissions p on p.id=rp.permission_id where r.code='INSTITUTE_OWNER' and p.code='whatsapp.settings.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_messages')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_whatsapp_messages_due')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='claim_token')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='parameters_ciphertext')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='parameters_digest')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_whatsapp_parameters_pair_strict')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_templates')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_templates' and column_name='components_json')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_whatsapp_template_components_json')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_templates' and column_name='variable_mapping_json')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_whatsapp_template_variable_mapping_json')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_consents')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_consent_events')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='whatsapp.templates.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='whatsapp.consent.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='recipient_hash')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='recipient_ciphertext')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_whatsapp_recipient_protection')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_dispatch_rate_limits')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_dispatch_rate_limit_reservations')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_whatsapp_dispatch_rate_count')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_whatsapp_rate_reservations_reserved_at')"));
   assertTrue(exists(statement,"select exists(select 1 from permissions where code='whatsapp.messages.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from role_permissions rp join roles r on r.id=rp.role_id join permissions p on p.id=rp.permission_id where r.code='INSTITUTE_OWNER' and p.code='whatsapp.messages.manage')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='finance_invoice_reminder_events')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_finance_invoice_reminder_date')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='uq_finance_invoice_reminder')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='invoice_id')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_whatsapp_invoice_reminder_metadata')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_whatsapp_messages_invoice')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='student_parents' and column_name='tenant_id')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='recipient_owner_type')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='uq_student_parents_one_primary')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='fk_student_parents_tenant_student')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='fk_whatsapp_message_recipient_student')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='assignment_id')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='assignment_batch_id')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='assignment_due_at')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='fk_whatsapp_message_homework_assignment')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='fk_assignments_tenant_batch')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_whatsapp_messages_homework_assignment')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_trigger where tgname='trg_assignments_clear_whatsapp_linkage_after_batch_change' and not tgisinternal)"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='homework_reminder_events')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='uq_homework_reminder_event_snapshot')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='fk_homework_reminder_tenant_student')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='fk_homework_reminder_tenant_batch')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='chk_homework_reminder_offset')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_homework_reminder_events_tenant_created')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_webhook_events')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='provider_delivery_status')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.columns where table_schema='public' and table_name='whatsapp_messages' and column_name='provider_delivery_status_at')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='uq_whatsapp_webhook_tenant_event')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_whatsapp_webhook_tenant_message_time')"));
   assertTrue(exists(statement,"select exists(select 1 from information_schema.tables where table_schema='public' and table_name='whatsapp_inbound_events')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='uq_whatsapp_inbound_tenant_provider_message')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_indexes where schemaname='public' and indexname='idx_whatsapp_inbound_tenant_sender_time')"));
   assertTrue(exists(statement,"select exists(select 1 from pg_constraint where conname='whatsapp_inbound_events_tenant_id_fkey' and confdeltype='a')"));
   // The fresh bootstrap seeds INSTITUTE_OWNER only; the V50 admin grant applies if that role exists.

  }
 }
 private boolean exists(java.sql.Statement statement,String sql)throws Exception{try(var result=statement.executeQuery(sql)){assertTrue(result.next());return result.getBoolean(1);}}
}