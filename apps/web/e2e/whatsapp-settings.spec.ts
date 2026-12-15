import { expect, test, type Page } from '@playwright/test';

const ALL_WHATSAPP_PERMISSIONS = [
  'settings.manage',
  'whatsapp.settings.manage',
  'whatsapp.templates.manage',
  'whatsapp.messages.manage'
];

const CORS_HEADERS = {
  'access-control-allow-origin': 'http://127.0.0.1:4173',
  'access-control-allow-methods': 'GET,POST,PUT,DELETE,OPTIONS',
  'access-control-allow-headers': 'authorization,content-type',
  'access-control-max-age': '600'
};

function makeSession(
  tenantId: string,
  permissions: string[] = ALL_WHATSAPP_PERMISSIONS,
  roles: string[] = ['INSTITUTE_OWNER']
) {
  return {
    accessToken: 'token-' + tenantId,
    refreshToken: 'refresh-' + tenantId,
    userId: 'user-' + tenantId,
    tenantId,
    tenantName: 'Institute ' + tenantId,
    firstName: 'Test',
    lastName: 'Operator',
    roles,
    permissions
  };
}

async function seedSession(
  page: Page,
  tenantId: string,
  permissions: string[] = ALL_WHATSAPP_PERMISSIONS,
  roles: string[] = ['INSTITUTE_OWNER']
) {
  await page.goto('/login');
  const session = makeSession(tenantId, permissions, roles);
  await page.evaluate((value) => {
    localStorage.setItem('projexa-auth', JSON.stringify({ state: { session: value }, version: 2 }));
    localStorage.setItem('projexa_access_token', value.accessToken);
    localStorage.setItem('projexa_refresh_token', value.refreshToken);
  }, session);
  await page.goto('/owner/settings');
}

async function installApiMock(page: Page, options: { settingsFailures?: number; setupFailures?: number; phoneSignal?: boolean } = {}) {
  const requests: Array<{ path: string; method: string; authorization: string }> = [];
  let settingsFailuresRemaining = options.settingsFailures ?? 0;
  let setupFailuresRemaining = options.setupFailures ?? 0;

  await page.route('http://localhost:8080/api/v1/**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname.slice('/api/v1'.length);
    const method = request.method();

    if (method === 'OPTIONS') {
      await route.fulfill({ status: 204, headers: CORS_HEADERS });
      return;
    }

    const authorization = request.headers()['authorization'] ?? '';
    const tenantId = authorization.endsWith('token-tenant-b') ? 'tenant-b' : 'tenant-a';
    requests.push({ path, method, authorization });

    let payload: unknown = { data: {} };
    let status = 200;

    if (path === '/auth/login' && method === 'POST') {
      const body = request.postDataJSON() as { tenantSlug?: string };
      const loginTenant = body.tenantSlug === 'tenant-b' ? 'tenant-b' : 'tenant-a';
      payload = { data: makeSession(loginTenant) };
    } else if (path === '/auth/logout' && method === 'POST') {
      payload = { data: { success: true } };
    } else if (path === '/settings' && method === 'GET') {
      if (settingsFailuresRemaining > 0) {
        settingsFailuresRemaining -= 1;
        status = 503;
        payload = { message: 'Temporary settings outage' };
      } else {
        payload = {
          data: {
            instituteName: 'Institute ' + tenantId,
            supportEmail: 'support@' + tenantId + '.test',
            feeAttendanceRestriction: { enabled: false, overdueDays: 3 },
            ranking: { visibility: 'HIDDEN' }
          }
        };
      }
    } else if (path === '/whatsapp/settings' && method === 'GET') {
      payload = {
        data: {
          phoneNumberId: 'phone-' + tenantId,
          businessAccountId: 'waba-' + tenantId,
          graphApiVersion: 'v27.0',
          enabled: false,
          configured: true,
          connectionStatus: 'NOT_CONFIGURED',
          accessTokenConfigured: true,
          appSecretConfigured: true,
          webhookVerifyTokenConfigured: true,
          ...(options.phoneSignal ? {
            providerPhoneSignalEvent: 'THROUGHPUT_UPGRADE',
            providerMessagingLimitTier: 'TIER_2K',
            providerPhoneEventAt: '2026-12-02T20:00:00Z'
          } : {})
        }
      };
    } else if (path === '/whatsapp/templates' && method === 'GET') {
      payload = {
        data: [{
          id: 'template-' + tenantId,
          template_name: tenantId + '-template',
          template_language: 'en',
          category: 'UTILITY',
          provider_status: 'APPROVED',
          provider_template_id: 'provider-template-' + tenantId,
          expected_variable_count: 0,
          components_json: '[]',
          variable_mapping_json: '{}'
        }]
      };
    } else if (path === '/whatsapp/messages' && method === 'GET') {
      payload = {
        data: [{
          id: 'message-' + tenantId,
          template_name: tenantId + '-message',
          template_language: 'en',
          status: 'SENT',
          created_at: '2026-12-02T10:00:00Z',
          provider_delivery_status: 'DELIVERED',
          provider_delivery_status_at: '2026-12-02T10:01:00Z'
        }]
      };
    }

    if (path === '/institute-setup' && method === 'GET') {
      if (setupFailuresRemaining > 0) {
        setupFailuresRemaining -= 1;
        status = 503;
        payload = { message: 'Temporary setup outage' };
      } else {
        payload = {
          data: {
            profile: {
              institute_name: 'Institute ' + tenantId,
              slug: tenantId,
              institute_type: 'SCHOOL_COACHING',
              setup_status: 'CONFIGURING',
              current_step: 'INSTITUTE_PROFILE',
              completed_steps: '[]',
              timezone: 'Asia/Kolkata',
              contact_email: 'support@' + tenantId + '.test'
            },
            counts: { academicYears: 0, classes: 0, streams: 0, subjects: 0, programs: 0, batches: 0, teachers: 0, classrooms: 0, students: 0 },
            readiness: { ready: false, checks: [] }
          }
        };
      }
    } else if (path.startsWith('/institute-setup/') && method === 'PUT') {
      payload = { data: null };
    }

    await route.fulfill({
      status,
      headers: CORS_HEADERS,
      contentType: 'application/json',
      body: JSON.stringify(payload)
    });
  });

  return requests;
}

test('unauthenticated visitors are redirected away from institute settings', async ({ page }) => {
  await installApiMock(page);
  await page.goto('/owner/settings');
  await expect(page).toHaveURL(/\/login$/);
});

test('institute owners can manage institute settings and all WhatsApp panels', async ({ page }) => {
  await installApiMock(page);
  await seedSession(page, 'tenant-a', ALL_WHATSAPP_PERMISSIONS, ['INSTITUTE_OWNER']);

  await expect(page.getByText('Institute Settings', { exact: true })).toBeVisible();
  await expect(page.getByText('WhatsApp Business Cloud API', { exact: true })).toBeVisible();
  await expect(page.getByText('WhatsApp Templates', { exact: true }).first()).toBeVisible();
  await expect(page.getByText('WhatsApp Message History', { exact: true })).toBeVisible();
  await expect(page.getByLabel('Institute display name')).toHaveValue('Institute tenant-a');
  await expect(page.getByLabel('Access token')).toHaveValue('');
  await expect(page.getByLabel('Meta app secret')).toHaveValue('');
  await expect(page.locator('body')).not.toContainText('mock-secret');
});

test('institute owner role retains settings access when a legacy session omits the redundant permission', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', [
    'whatsapp.settings.manage',
    'whatsapp.templates.manage',
    'whatsapp.messages.manage'
  ], ['INSTITUTE_OWNER']);

  await expect(page.getByText('Institute Settings', { exact: true })).toBeVisible();
  await expect(page.getByLabel('Institute display name')).toHaveValue('Institute tenant-a');
  expect(requests.some((request) => request.path === '/settings' && request.method === 'GET')).toBe(true);
});

test('institute admins receive the WhatsApp permissions granted by the role migrations', async ({ page }) => {
  await installApiMock(page);
  await seedSession(page, 'tenant-a', [
    'whatsapp.settings.manage',
    'whatsapp.templates.manage',
    'whatsapp.messages.manage'
  ], ['INSTITUTE_ADMIN']);

  await expect(page.getByText('WhatsApp Business Cloud API', { exact: true })).toBeVisible();
  await expect(page.getByText('WhatsApp Templates', { exact: true }).first()).toBeVisible();
  await expect(page.getByText('WhatsApp Message History', { exact: true })).toBeVisible();
  await expect(page.getByText('Institute Settings', { exact: true })).toHaveCount(0);
  await expect(page.getByLabel('Access token')).toHaveValue('');
});

test('template-only operators do not request or see general settings or message history', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['whatsapp.templates.manage'], ['INSTITUTE_ADMIN']);

  await expect(page.getByText('WhatsApp Templates', { exact: true }).first()).toBeVisible();
  await expect(page.getByText('Institute Settings', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Business Cloud API', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Message History', { exact: true })).toHaveCount(0);
  expect([...new Set(requests.map((request) => request.path))].sort()).toEqual(['/whatsapp/templates']);
});

test('message-history operators cannot load template or connection settings', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['whatsapp.messages.manage'], ['INSTITUTE_ADMIN']);

  await expect(page.getByText('WhatsApp Message History', { exact: true })).toBeVisible();
  await expect(page.getByText('Institute Settings', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Business Cloud API', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Templates', { exact: true })).toHaveCount(0);
  expect([...new Set(requests.map((request) => request.path))].sort()).toEqual(['/whatsapp/messages']);
});

test('WhatsApp settings operators do not request unrelated institute settings or message data', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['whatsapp.settings.manage'], ['INSTITUTE_ADMIN']);

  await expect(page.getByText('WhatsApp Business Cloud API', { exact: true })).toBeVisible();
  await expect(page.getByText('Institute Settings', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Templates', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Message History', { exact: true })).toHaveCount(0);
  expect([...new Set(requests.map((request) => request.path))].sort()).toEqual(['/whatsapp/settings']);
});

test('settings-only operators do not request WhatsApp resources', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['settings.manage'], ['INSTITUTE_ADMIN']);

  await expect(page.getByText('Institute Settings', { exact: true })).toBeVisible();
  await expect(page.getByText('WhatsApp Business Cloud API', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Templates', { exact: true })).toHaveCount(0);
  await expect(page.getByText('WhatsApp Message History', { exact: true })).toHaveCount(0);
  expect([...new Set(requests.map((request) => request.path))].sort()).toEqual(['/settings']);
});

test('users without settings or WhatsApp permissions cannot open or navigate to settings', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', [], ['TEACHER']);

  await expect(page).toHaveURL(/\/owner$/);
  await expect(page.getByRole('link', { name: 'Settings' })).toHaveCount(0);
  expect(requests.some((request) => ['/settings', '/whatsapp/settings', '/whatsapp/templates', '/whatsapp/messages'].includes(request.path))).toBe(false);
});

test('settings load failures expose retry and never expose a premature save action', async ({ page }) => {
  const requests = await installApiMock(page, { settingsFailures: 2 });
  await seedSession(page, 'tenant-a', ['settings.manage'], ['INSTITUTE_OWNER']);

  await expect(page.getByText('Temporary settings outage')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Save Settings' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Retry' }).click();
  await expect(page.getByLabel('Institute display name')).toHaveValue('Institute tenant-a');
  await expect(page.getByRole('button', { name: 'Save Settings' })).toBeEnabled();
  expect(requests.filter((request) => request.path === '/settings' && request.method === 'GET').length).toBeGreaterThanOrEqual(3);
});

test('signing out of one tenant and into another never carries the previous tenant panels forward', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a');

  await expect(page.getByLabel('Institute display name')).toHaveValue('Institute tenant-a');
  await expect(page.getByText('tenant-a-template', { exact: true })).toBeVisible();
  await expect(page.getByText('tenant-a-message', { exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'Open account menu' }).click();
  await page.getByRole('menuitem', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/login$/);

  await page.getByLabel('Institute slug').fill('tenant-b');
  await page.getByLabel('Email').fill('owner@tenant-b.test');
  await page.getByLabel('Password').fill('test-password');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/owner$/);

  await page.goto('/owner/settings');
  await expect(page.getByLabel('Institute display name')).toHaveValue('Institute tenant-b');
  await expect(page.getByText('tenant-b-template', { exact: true })).toBeVisible();
  await expect(page.getByText('tenant-b-message', { exact: true })).toBeVisible();
  await expect(page.getByText('tenant-a-template', { exact: true })).toHaveCount(0);
  await expect(page.getByText('tenant-a-message', { exact: true })).toHaveCount(0);
  expect(requests.some((request) => request.path === '/settings' && request.authorization === 'Bearer token-tenant-b')).toBe(true);
  expect(requests.some((request) => request.path === '/whatsapp/templates' && request.authorization === 'Bearer token-tenant-b')).toBe(true);
  expect(requests.some((request) => request.path === '/whatsapp/messages' && request.authorization === 'Bearer token-tenant-b')).toBe(true);
});

test('dashboard readers can view institute setup without write controls', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['dashboard.read'], ['INSTITUTE_ADMIN']);
  await page.goto('/owner/setup');

  await expect(page.getByText('Institute Setup Center', { exact: true }).first()).toBeVisible();
  await expect(page.getByLabel('Institute name')).toBeDisabled();
  await expect(page.getByRole('button', { name: 'Save profile' })).toBeDisabled();
  await expect(page.getByRole('button', { name: 'Save & continue' }).first()).toBeDisabled();
  await expect(page.getByText(/Read-only setup view/)).toBeVisible();
  expect(requests.some((request) => request.path === '/institute-setup' && request.method === 'GET')).toBe(true);
  expect(requests.some((request) => request.path.startsWith('/institute-setup/') && request.method === 'PUT')).toBe(false);
});

test('setup managers can update the institute profile', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['setup.manage'], ['INSTITUTE_ADMIN']);
  await page.goto('/owner/setup');

  await expect(page.getByLabel('Institute name')).toHaveValue('Institute tenant-a');
  await expect(page.getByRole('button', { name: 'Save profile' })).toBeEnabled();
  await page.getByLabel('Institute name').fill('Updated Institute A');
  await page.getByRole('button', { name: 'Save profile' }).click();
  await expect.poll(() => requests.some((request) => request.path === '/institute-setup/profile' && request.method === 'PUT')).toBe(true);
});

test('users without institute setup read permissions cannot open or navigate to setup', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', [], ['TEACHER']);
  await page.goto('/owner/setup');

  await expect(page).toHaveURL(/\/owner$/);
  await expect(page.getByRole('link', { name: 'Setup Center' })).toHaveCount(0);
  expect(requests.some((request) => request.path === '/institute-setup')).toBe(false);
});

test('setup load failures show retry instead of an indefinite progress indicator', async ({ page }) => {
  const requests = await installApiMock(page, { setupFailures: 2 });
  await seedSession(page, 'tenant-a', ['dashboard.read'], ['INSTITUTE_ADMIN']);
  await page.goto('/owner/setup');

  await expect(page.getByText('Temporary setup outage')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Retry' })).toBeVisible();
  await page.getByRole('button', { name: 'Retry' }).click();
  await expect(page.getByLabel('Institute name')).toHaveValue('Institute tenant-a');
  expect(requests.filter((request) => request.path === '/institute-setup' && request.method === 'GET').length).toBeGreaterThanOrEqual(3);
});

test('setup profile is reloaded for the next tenant after sign-out and sign-in', async ({ page }) => {
  const requests = await installApiMock(page);
  await seedSession(page, 'tenant-a', ['dashboard.read'], ['INSTITUTE_ADMIN']);
  await page.goto('/owner/setup');
  await expect(page.getByLabel('Institute name')).toHaveValue('Institute tenant-a');

  await page.getByRole('button', { name: 'Open account menu' }).click();
  await page.getByRole('menuitem', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/login$/);
  await page.getByLabel('Institute slug').fill('tenant-b');
  await page.getByLabel('Email').fill('owner@tenant-b.test');
  await page.getByLabel('Password').fill('test-password');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/owner$/);
  await page.goto('/owner/setup');

  await expect(page.getByLabel('Institute name')).toHaveValue('Institute tenant-b');
  expect(requests.some((request) => request.path === '/institute-setup' && request.authorization === 'Bearer token-tenant-b')).toBe(true);
});


test('verified Meta messaging-limit tier is visible from the settings API contract', async ({ page }) => {
  await installApiMock(page, { phoneSignal: true });
  await seedSession(page, 'tenant-a', ['whatsapp.settings.manage'], ['INSTITUTE_ADMIN']);

  await expect(page.getByText(
    'Meta business messaging limit: TIER_2K · THROUGHPUT_UPGRADE · 2026-12-02T20:00:00Z',
    { exact: true }
  )).toBeVisible();
});
