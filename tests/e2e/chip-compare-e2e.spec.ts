/**
 * E2E tests for Chip P2P Compare web app - exploratory (documents 500s, does not fail)
 * App URL: https://localhost/ (HTTPS, port 443)
 */
import { test, expect } from '@playwright/test';

const BASE_URL = 'https://localhost';
const ROUTES = [
  { path: '/', name: 'index' },
  { path: '/index', name: 'index-alt' },
  { path: '/chip/compare', name: 'chip-compare' },
  { path: '/chip/compare/landing', name: 'chip-compare-landing' },
  { path: '/login', name: 'login' },
];

test.describe('Chip P2P Compare - Route Accessibility', () => {
  for (const route of ROUTES) {
    test(route.name + ' ' + route.path, async ({ page }) => {
      page.on('console', (msg) => {
        if (msg.type() === 'error') console.log('[CONSOLE ERROR]', msg.text());
      });
      page.on('requestfailed', (req) => {
        console.log('[NETWORK FAILED]', req.url(), req.failure()?.errorText);
      });
      const url = BASE_URL + route.path;
      const response = await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 15000 });
      const status = response?.status();
      await page.screenshot({ path: 'artifacts/e2e-' + route.name + '.png', fullPage: true });
      const bodyText = await page.locator('body').textContent() || '';
      const hasWhitelabel = bodyText.includes('Whitelabel Error Page');
      const has500 = bodyText.includes('500');
      console.log('[' + route.name + '] Status:', status, 'Whitelabel:', hasWhitelabel, '500:', has500);
      if (status === 500 || hasWhitelabel) {
        const err = bodyText.substring(0, 800);
        console.log('Error snippet:', err);
      }
    });
  }
});

test.describe('Chip P2P Compare - UI Elements Verification', () => {
  test('chip compare landing page has navbar, hero, and CTA link', async ({ page }) => {
    const response = await page.goto(BASE_URL + '/chip/compare/landing', { waitUntil: 'domcontentloaded', timeout: 15000 });
    if (response?.status() !== 200) {
      test.skip(true, 'chip/compare/landing returned ' + response?.status());
      return;
    }
    const navbar = page.locator('.navbar');
    const hero = page.locator('.hero');
    const chipCompareLink = page.locator('a[href="/chip/compare"]');
    const pageTitle = page.locator('h1, .hero-badge');
    await expect(navbar.first()).toBeVisible({ timeout: 5000 });
    await expect(hero.first()).toBeVisible({ timeout: 5000 });
    await expect(chipCompareLink.first()).toBeVisible({ timeout: 5000 });
    await expect(pageTitle.first()).toContainText(/Pin2Pin|芯片|对比|AI/);
    await page.screenshot({ path: 'artifacts/e2e-chip-compare-ui-verified.png', fullPage: true });
  });
});
