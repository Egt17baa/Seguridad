const { chromium } = require('playwright');
(async () => {
  const dir = process.argv[2];
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  await p.goto('file://' + dir + '/historias.html');
  await p.evaluate(() => document.fonts.ready);
  for (const id of ['h1','h2','h3']) {
    await p.locator('#' + id).screenshot({ path: `${dir}/clavero-historia-${id.slice(1)}.png` });
  }
  await b.close();
})();
