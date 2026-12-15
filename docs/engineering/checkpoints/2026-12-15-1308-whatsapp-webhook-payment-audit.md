# WhatsApp webhook and payment queue audit — 2026-12-15 13:08 IST

Branch: `audit/continuous-bugfix-loop-2026-11`
Base: `feat/phase-1-auth-access`
Repository: `projexasolutions/projexa-coaching-software`

## Repository state

GitHub compare reports the audit branch is 1,233 commits ahead and 0 behind the base. Merge base: `458fa5628e0cca60500046887c17be3011e731d4`. No branch ref was moved.

## Scope inspected

- `WhatsAppMessageQueueService.java`
- `WhatsAppMessageClaimService.java`
- `WhatsAppWebhookSignatureVerifier.java`
- `WhatsAppWebhookController.java`
- `WhatsAppSharedWebhookController.java`
- `WhatsAppWebhookService.java`
- `WhatsAppSharedWebhookService.java`
- Migrations V42, V52 and V56.

## Verified positive controls

1. Signature verifier calculates HMAC-SHA256 over the raw byte array and compares decoded signature bytes using `MessageDigest.isEqual`; it rejects missing/malformed headers and non-64-hex digests.
2. Both webhook controllers bound body reads to 256 KiB, including unknown Content-Length cases via `readNBytes(MAX_BODY_BYTES + 1)`.
3. Shared webhook validates the WhatsApp business-account object, bounded entry/change/event counts, WABA identifiers and phone-number identifiers before tenant routing.
4. Shared routing resolves active tenant settings by WABA ID and obtains candidate app secrets from tenant-encrypted settings. Tenant mapping is checked before processing.
5. Tenant webhook verification reads the tenant-scoped encrypted verify token and requires an active tenant.
6. V56 stores delivery event hashes/status metadata rather than raw bodies or phone numbers; uniqueness is tenant-scoped on (tenant_id,event_key), and event processing is bounded/retryable.
7. A pending webhook event produces a retryable 503 with Retry-After rather than acknowledging work that remains pending.

## Payment dispatch gap re-confirmed

The current queue request/SQL/lookup/idempotency fields carry invoice reminder and homework assignment linkage, but no payment or receipt identity. The worker claim SQL and ClaimedMessage likewise have no payment fields. V52's all-or-none reminder constraint must remain intact. A payment confirmation must be a distinct typed message purpose/metadata contract; do not weaken invoice reminder validation.

## Next implementation milestone (not started)

- Inspect every Finance payment/receipt writer and outbox transaction boundary.
- Define typed payment metadata and prevent incompatible reminder/homework/payment linkages.
- Add payment and receipt identity to queue persistence, lookup and idempotency equality.
- Propagate identity through claim SQL/DTO.
- Add tenant-scoped authoritative final-send verification with deterministic lock ordering.
- Add PostgreSQL regression coverage: duplicate payment event, different payment under reused key, partial/failed/reversed payment, mismatched receipt, cross-tenant links, changed guardian and revoked consent.
- Run Maven and relevant PostgreSQL tests before calling the milestone verified.

## Status

- Webhook signature and bounded-body controls: source-inspected; no test suite executed in this run.
- Shared WABA routing and tenant mapping: source-inspected; no live Meta verification.
- Payment confirmation metadata: missing / in progress.
- Provider integration: live credentials and Meta account approval not verified.
- No application code, migration, secret, production data, worker state, or provider configuration changed in this run.
- No Maven, PostgreSQL, frontend, or CI execution was performed.
