/**
 * E2E tests for Chip P2P login flow - diagnoses 500 Internal Server Error
 * App URL: https://localhost/ (HTTPS, port 443)
 * Test credentials from chip.sql admin table: admin/123456, neal/Barbot123, test1/123456
 */
import { test, expect } from '@playwright/test';

const BASE_URL = 'https://localhost';
const LOGIN_URL = BASE_URL + '/login';
const AUTH_API = BASE_URL + '/api/admin/authentication';

test.describe('Chip P2P - Login Flow E2E', () => {
  test('login page loads and screenshot', async ({ page }) => {
    const response = await page.goto(LOGIN_URL, {
      waitUntil: 'domcontentloaded',
      timeout: 15000,
    });
    const status = response?.status();
    await page.screenshot({
      path: 'artifacts/e2e-login-page.png',
      fullPage: true,
    });
    const bodyText = await page.locator('body').textContent() || '';
    const hasWhitelabel = bodyText.includes('Whitelabel Error Page');
    const has500 = bodyText.includes('500');
    console.log('[login-page] Status:', status, 'Whitelabel:', hasWhitelabel, '500:', has500);
    expect(status).toBe(200);
  });

  test('login attempt captures 500 request and response', async ({ page }) => {
    const failedRequests: Array<{ url: string; status?: number; failure?: string }> = [];
    const responses: Array<{ url: string; status: number; ok: boolean }> = [];

    page.on('requestfailed', (req) => {
      failedRequests.push({
        url: req.url(),
        failure: req.failure()?.errorText,
      });
    });
    page.on('response', async (res) => {
      const url = res.url();
      if (url.includes('authentication') || url.includes('api/admin')) {
        responses.push({
          url,
          status: res.status(),
          ok: res.ok(),
        });
        if (res.status() >= 400) {
          try {
            const body = await res.text();
            console.log('[AUTH RESPONSE]', url, res.status(), body.substring(0, 500));
          } catch {
            console.log('[AUTH RESPONSE]', url, res.status(), '(no body)');
          }
        }
      }
    });
    page.on('console', (msg) => {
      if (msg.type() === 'error') console.log('[CONSOLE]', msg.text());
    });

    await page.goto(LOGIN_URL, { waitUntil: 'networkidle', timeout: 15000 });

    const usernameInput = page.locator('#username');
    const passwordInput = page.locator('#password');
    const form = page.locator('#loginForm');

    await usernameInput.fill('admin');
    await passwordInput.fill('123456');

    const authResponsePromise = page.waitForResponse(
      (res) => res.url().includes('/api/admin/authentication'),
      { timeout: 15000 }
    ).catch(() => null);

    await form.evaluate((el: HTMLFormElement) => el.requestSubmit());

    const authRes = await authResponsePromise;
    if (authRes) {
      const status = authRes.status();
      let body = '';
      try {
        body = await authRes.text();
      } catch {
        body = '(unable to read body)';
      }
      console.log('[AUTH API] Status:', status, 'Body:', body.substring(0, 600));

      if (status === 500) {
        await page.screenshot({
          path: 'artifacts/e2e-login-500-error.png',
          fullPage: true,
        });
      }
    }

    await page.waitForTimeout(2000);
    await page.screenshot({
      path: 'artifacts/e2e-login-after-submit.png',
      fullPage: true,
    });

    const bodyText = await page.locator('body').textContent() || '';
    const hasWhitelabel = bodyText.includes('Whitelabel Error Page');
    const has500 = bodyText.includes('500');
    console.log('[after-login] Whitelabel:', hasWhitelabel, '500 in body:', has500);
    console.log('[responses]', JSON.stringify(responses, null, 2));
    console.log('[failed]', JSON.stringify(failedRequests, null, 2));
  });

  test('direct POST to auth API (plain credentials) to isolate backend', async ({
    request,
  }) => {
    const res = await request.post(AUTH_API, {
      ignoreHTTPSErrors: true,
      form: {
        username: 'admin',
        password: '123456',
      },
      timeout: 10000,
    });
    const status = res.status();
    const body = await res.text();
    console.log('[DIRECT POST] Status:', status, 'Body:', body.substring(0, 800));
  });
});
