// Renders graphics.html into the dApp Store icon, banner and feature graphic.
// Run from the repository root: node dapp-store/graphics/make_graphics.js
const path = require("path");
const { chromium } = require("playwright");

(async () => {
  const page = path.resolve(__dirname, "graphics.html");
  const out = path.resolve(__dirname, "..", "media");
  const browser = await chromium.launch();
  for (const [id, w, h, file] of [
    ["icon", 512, 512, "icon-512.png"],
    ["banner", 1200, 600, "banner-1200x600.png"],
    ["feature", 1200, 1200, "feature-1200x1200.png"],
  ]) {
    const p = await browser.newPage({ viewport: { width: w, height: h } });
    await p.goto(`file://${page}#${id}`);
    await p.evaluate(() => document.fonts.ready);
    await p.screenshot({ path: path.join(out, file), clip: { x: 0, y: 0, width: w, height: h } });
    await p.close();
  }
  await browser.close();
})();
