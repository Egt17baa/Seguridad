const { chromium } = require('playwright');
(async () => {
  const [dir, fps, dur, only] = [process.argv[2], +process.argv[3], +process.argv[4], process.argv[5]];
  const b = await chromium.launch();
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  await p.goto('file://' + dir + '/' + (process.env.HTML || 'video.html') + '');
  await p.evaluate(() => document.fonts.ready);
  await p.evaluate(() => document.getAnimations().forEach(a => a.pause()));
  const times = only ? only.split(',').map(Number) : [...Array(Math.round(fps*dur)).keys()].map(i => i / fps);
  let i = 0;
  for (const t of times) {
    await p.evaluate(ms => document.getAnimations().forEach(a => { a.currentTime = ms; }), t * 1000);
    const name = only ? `prev-${t}.png` : `fl/${String(i).padStart(4,'0')}.png`;
    await p.screenshot({ path: `${dir}/${name}` });
    i++;
  }
  await b.close();
})();
