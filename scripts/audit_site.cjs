// Mobile browser network comparison. Set PLAYWRIGHT_MODULE_PATH if playwright-core is not local.
const { chromium } = require(process.env.PLAYWRIGHT_MODULE_PATH || 'playwright');
const fs = require('fs');
const path = require('path');
const folder = path.resolve('app/build/site-audit');
fs.mkdirSync(folder, { recursive: true });
const mode = process.argv[2] || 'baseline';
const domainFile = process.argv[3];
const domains = new Set(domainFile ? fs.readFileSync(domainFile, 'utf8').split(/\r?\n/).filter(x => x && !x.startsWith('#')) : []);
function blocked(host) {
  for (let suffix = host.toLowerCase(); suffix; suffix = suffix.includes('.') ? suffix.slice(suffix.indexOf('.') + 1) : '') {
    if (domains.has(suffix)) return true;
  }
  return false;
}
(async () => {
  const browser = await chromium.launch({ headless: true });
  try {
    const context = await browser.newContext({
      viewport: { width: 412, height: 915 }, deviceScaleFactor: 1, isMobile: true, hasTouch: true,
      userAgent: 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36',
      locale: 'ko-KR',
    });
    const requests = [], responses = [], rejected = [], failures = [];
    if (domainFile) await context.route('**/*', route => {
      const host = new URL(route.request().url()).hostname;
      if (blocked(host)) { rejected.push(route.request().url()); return route.abort('blockedbyclient'); }
      return route.continue();
    });
    context.on('request', req => requests.push({ url: req.url(), type: req.resourceType() }));
    context.on('response', response => responses.push({ url: response.url(), status: response.status() }));
    context.on('requestfailed', req => failures.push({ url: req.url(), reason: req.failure()?.errorText }));
    const page = await context.newPage();
    const pages = [];
    for (const name of process.env.AUDIT_HOME_ONLY ? ['home'] : ['home', 'article']) {
      const url = name === 'home' ? 'https://aagag.com/' : await page.locator('a[href*="/issue/?idx="]').first().getAttribute('href').then(href => new URL(href, 'https://aagag.com/').href);
      const offset = requests.length;
      await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 45000 });
      await page.waitForTimeout(8000);
      await page.screenshot({ path: path.join(folder, `${mode}-${name}.png`), fullPage: false });
      await page.screenshot({ path: path.join(folder, `${mode}-${name}-top.png`), clip: { x: 0, y: 0, width: 412, height: 180 } });
      fs.writeFileSync(path.join(folder, `${mode}-${name}.html`), await page.content());
      pages.push({ name, url, title: await page.title(), requests: requests.slice(offset),
        frames: page.frames().map(f => f.url()),
        adElements: await page.locator('.la, ins.adsbygoogle, iframe').evaluateAll(nodes => nodes.map(n => ({
          tag: n.tagName, id: n.id, className: n.className, src: n.getAttribute('src'),
          text: (n.innerText || '').slice(0, 100), children: n.childElementCount,
        }))),
      });
      console.log(`${mode} ${name}: ${pages.at(-1).requests.length} requests, ${pages.at(-1).frames.length} frames`);
    }
    const counts = {};
    requests.forEach(r => { const host = new URL(r.url).hostname; counts[host] = (counts[host] || 0) + 1; });
    fs.writeFileSync(path.join(folder, `${mode}.json`), JSON.stringify({ mode, pages, counts, rejected, responses, failures }, null, 2));
    console.log(JSON.stringify({ mode, hosts: counts, blocked: rejected.length, failures: failures.length }, null, 2));
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
