import { expect, test, type Page } from '@playwright/test';

const API_BASE = 'http://127.0.0.1:8080/api/v1';
const PASSWORD = 'Projexa-E2E-Only-2026!';
const TENANT_A = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
const TENANT_B = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
const MESSAGE_A = '10000000-0000-4000-8000-000000000101';
const MESSAGE_B = '20000000-0000-4000-8000-000000000101';

type Session = {
  accessToken: string;
  refreshToken: string;
  userId: string;
  tenantId: string;
  roles: string[];
  permissions: string[];
};

const MOCK_CORS_HEADERS = {
  'access-control-allow-origin': 'http://127.0.0.1:4173',
  'access-control-allow-methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
  'access-control-allow-headers': 'authorization,content-type,x-request-id',
  'access-control-allow-credentials': 'true'
};

async function installNonAuthPageMocks(page: Page) {
  await page.route('http://localhost:8080/api/v1/**', async (route) => {
    const request = route.request();
    const path = new URL(request.url()).pathname.replace('/api/v1', '');

    // Login, logout, refresh and identity checks must reach the real Spring API.
    if (path.startsWith('/auth/')) {
      await route.continue();
      return;
    }

    if (request.method() === 'OPTIONS') {
      await route.fulfill({ status: 204, headers: MOCK_CORS_HEADERS });
      return;
    }

    // Unrelated dashboard widgets are isolated; protected API assertions below use
    // page.context().request and therefore reach the actual backend.
    await route.fulfill({
      status: 200,
      headers: MOCK_CORS_HEADERS,
      contentType: 'application/json',
      body: JSON.stringify({ data: [] })
    });
  });
}

async function loginAs(page: Page, tenantSlug: string, email: string): Promise<Session> {
  if (page.url() !== 'about:blank') {
    const refreshToken = await page.evaluate(
      () => localStorage.getItem('projexa_refresh_token')
    );
    if (refreshToken) {
      await page.context().request.post(API_BASE + '/auth/logout', {
        data: { refreshToken }
      });
    }
    await page.evaluate(() => {
      localStorage.clear();
      sessionStorage.clear();
    });
  }

  await page.goto('/login');
  await page.getByLabel('Institute slug').fill(tenantSlug);
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/owner$/);

  const session = await page.evaluate(() => {
    const raw = localStorage.getItem('projexa-auth');
    if (!raw) return null;
    return JSON.parse(raw)?.state?.session ?? null;
  }) as Session | null;

  expect(session?.accessToken).toBeTruthy();
  expect(session?.refreshToken).toBeTruthy();
  return session as Session;
}

function authHeaders(session: Session) {
  return { Authorization: 'Bearer ' + session.accessToken };
}

async function getApi(page: Page, session: Session, path: string) {
  return page.context().request.get(API_BASE + path, {
    headers: authHeaders(session)
  });
}

async function postApi(page: Page, session: Session, path: string) {
  return page.context().request.post(API_BASE + path, {
    headers: authHeaders(session)
  });
}

test.describe('real Spring Security browser authentication and tenant isolation', () => {
  test.skip(
    process.env.E2E_BACKEND_AUTH !== '1',
    'Runs only in the isolated PostgreSQL + Redis backend-browser CI job.'
  );

  test('real login enforces roles, tenant-scoped WhatsApp data and cross-tenant message isolation', async ({ page }) => {
    test.setTimeout(120_000);
    await installNonAuthPageMocks(page);

    const ownerA = await loginAs(page, 'e2e-tenant-a', 'owner-a@e2e.projexa.test');
    expect(ownerA.tenantId).toBe(TENANT_A);
    expect(ownerA.roles).toContain('INSTITUTE_OWNER');

    const ownerIdentity = await getApi(page, ownerA, '/auth/me');
    expect(ownerIdentity.status()).toBe(200);
    const ownerIdentityBody = await ownerIdentity.json();
    expect(ownerIdentityBody.data.userId).toBe(ownerA.userId);
    expect(ownerIdentityBody.data.authorities).toContain('ROLE_INSTITUTE_OWNER');

    const ownerSettings = await getApi(page, ownerA, '/settings');
    expect(ownerSettings.status()).toBe(200);

    const ownerSetup = await getApi(page, ownerA, '/institute-setup');
    expect(ownerSetup.status()).toBe(200);
    expect((await ownerSetup.json()).data.profile.tenant_id).toBe(TENANT_A);

    const ownerWhatsAppSettings = await getApi(page, ownerA, '/whatsapp/settings');
    expect(ownerWhatsAppSettings.status()).toBe(200);
    expect((await ownerWhatsAppSettings.json()).configured).toBe(false);

    const ownerTemplatesResponse = await getApi(page, ownerA, '/whatsapp/templates');
    expect(ownerTemplatesResponse.status()).toBe(200);
    const ownerTemplates = await ownerTemplatesResponse.json();
    expect(ownerTemplates.map((item: { template_name: string }) => item.template_name))
      .toEqual(['e2e_owner_a']);

    const ownerMessagesResponse = await getApi(page, ownerA, '/whatsapp/messages');
    expect(ownerMessagesResponse.status()).toBe(200);
    const ownerMessages = await ownerMessagesResponse.json();
    expect(ownerMessages.map((item: { id: string }) => item.id)).toEqual([MESSAGE_A]);

    const crossTenantCancel = await postApi(
      page,
      ownerA,
      '/whatsapp/messages/' + MESSAGE_B + '/cancel'
    );
    expect(crossTenantCancel.status()).toBe(404);

    const ownCancel = await postApi(page, ownerA, '/whatsapp/messages/' + MESSAGE_A + '/cancel');
    expect(ownCancel.status()).toBe(200);
    expect((await ownCancel.json()).status).toBe('CANCELLED');

    const adminA = await loginAs(page, 'e2e-tenant-a', 'admin-a@e2e.projexa.test');
    expect(adminA.tenantId).toBe(TENANT_A);
    expect(adminA.roles).toContain('INSTITUTE_ADMIN');
    expect((await getApi(page, adminA, '/auth/me')).status()).toBe(200);
    expect((await getApi(page, adminA, '/settings')).status()).toBe(200);
    expect((await getApi(page, adminA, '/whatsapp/settings')).status()).toBe(200);
    expect((await getApi(page, adminA, '/whatsapp/templates')).status()).toBe(200);
    expect((await getApi(page, adminA, '/whatsapp/messages')).status()).toBe(200);

    const deniedA = await loginAs(page, 'e2e-tenant-a', 'teacher-a@e2e.projexa.test');
    expect(deniedA.tenantId).toBe(TENANT_A);
    expect(deniedA.roles).toContain('TEACHER');
    expect((await getApi(page, deniedA, '/auth/me')).status()).toBe(200);
    expect((await getApi(page, deniedA, '/institute-setup')).status()).toBe(200);
    expect((await getApi(page, deniedA, '/settings')).status()).toBe(403);
    expect((await getApi(page, deniedA, '/whatsapp/settings')).status()).toBe(403);
    expect((await getApi(page, deniedA, '/whatsapp/templates')).status()).toBe(403);
    expect((await getApi(page, deniedA, '/whatsapp/messages')).status()).toBe(403);

    const ownerB = await loginAs(page, 'e2e-tenant-b', 'owner-b@e2e.projexa.test');
    expect(ownerB.tenantId).toBe(TENANT_B);
    expect(ownerB.roles).toContain('INSTITUTE_OWNER');

    const ownerBTemplatesResponse = await getApi(page, ownerB, '/whatsapp/templates');
    expect(ownerBTemplatesResponse.status()).toBe(200);
    const ownerBTemplates = await ownerBTemplatesResponse.json();
    expect(ownerBTemplates.map((item: { template_name: string }) => item.template_name))
      .toEqual(['e2e_owner_b']);

    const ownerBMessagesResponse = await getApi(page, ownerB, '/whatsapp/messages');
    expect(ownerBMessagesResponse.status()).toBe(200);
    const ownerBMessages = await ownerBMessagesResponse.json();
    expect(ownerBMessages.map((item: { id: string; status: string }) => ({
      id: item.id,
      status: item.status
    }))).toEqual([{ id: MESSAGE_B, status: 'PENDING_POLICY' }]);

    // Four real form logins have already used this IP/window. Sixteen further
    // failures reach the configured limit; the next attempt must be throttled.
    const loginStatuses = await page.evaluate(async () => {
      const statuses: number[] = [];
      for (let index = 0; index < 17; index += 1) {
        const response = await fetch('http://localhost:8080/api/v1/auth/login', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            tenantSlug: 'e2e-tenant-a',
            email: 'missing-user@e2e.projexa.test',
            password: 'invalid-password'
          })
        });
        statuses.push(response.status);
      }
      return statuses;
    });
    expect(loginStatuses[16]).toBe(429);
  });
});
