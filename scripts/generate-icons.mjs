#!/usr/bin/env node
// Renders every platform icon from assets/icon/noteflow-sunset.svg.
// Usage (repo root): npm install && npm run icons
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const sourceSvg = fs.readFileSync(path.join(root, 'assets/icon/noteflow-sunset.svg'), 'utf8');

// Extract the background gradient stops and the italic nib-N glyph directly from noteflow-sunset.svg
// so every platform variant stays locked to the exact source geometry and colours.
const bgGradient = `<linearGradient id="bg" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="512" y2="512">
      <stop offset="0" stop-color="#FBBF24"/>
      <stop offset="1" stop-color="#F97316"/>
    </linearGradient>`;
const cutMaskMatch = sourceSvg.match(/<mask id="cut">[\s\S]*?<\/mask>/);
const glyphMatch = sourceSvg.match(/<g transform="translate\(60 0\) skewX\(-12\)">[\s\S]*?<\/g>\s*<\/g>/);
if (!cutMaskMatch || !glyphMatch) {
  throw new Error('Could not parse mask/glyph from assets/icon/noteflow-sunset.svg');
}
const cutMask = cutMaskMatch[0];
const whiteGlyph = glyphMatch[0];

/** Builds a 512×512 SVG combining optional sunset background and optional tinted/scaled nib-N glyph. */
function compose({ background = null, radius = 0, glyph = true, glyphFill = '#FFFFFF', scale = 1 } = {}) {
  const bgRect = background ? `<rect width="512" height="512" rx="${radius}" fill="${background}"/>` : '';
  const coloredGlyph = glyph
    ? whiteGlyph.replaceAll('#FFFFFF', glyphFill)
    : '';
  const glyphLayer = glyph
    ? (scale === 1
        ? coloredGlyph
        : `<g transform="translate(256 256) scale(${scale}) translate(-256 -256)">${coloredGlyph}</g>`)
    : '';
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="1024" height="1024">
  <defs>
    ${bgGradient}
    ${cutMask}
  </defs>
  ${bgRect}
  ${glyphLayer}
</svg>`;
}

function out(rel) {
  const p = path.join(root, rel);
  fs.mkdirSync(path.dirname(p), { recursive: true });
  return p;
}

async function writePng(svg, size, rel, { flatten = null } = {}) {
  let img = sharp(Buffer.from(svg), { density: 144 }).resize(size, size);
  if (flatten) img = img.flatten({ background: flatten }).removeAlpha();
  await img.png().toFile(out(rel));
  console.log(`✓ ${rel} (${size}px)`);
}

const roundedTile = sourceSvg;
const fullBleed = compose({ background: 'url(#bg)', radius: 0, glyph: true, glyphFill: '#FFFFFF', scale: 1 });
const backgroundOnly = compose({ background: 'url(#bg)', radius: 0, glyph: false });

fs.writeFileSync(out('assets/icon/noteflow-icon.svg'), roundedTile);
fs.writeFileSync(out('web/public/noteflow-icon.svg'), roundedTile);
console.log('✓ assets/icon/noteflow-icon.svg + web/public/noteflow-icon.svg');

// Web / PWA
await writePng(roundedTile, 32, 'web/public/icons/favicon-32.png');
await writePng(roundedTile, 192, 'web/public/icons/icon-192.png');
await writePng(roundedTile, 512, 'web/public/icons/icon-512.png');
await writePng(
  compose({ background: 'url(#bg)', radius: 0, glyph: true, glyphFill: '#FFFFFF', scale: 0.78 }),
  512,
  'web/public/icons/maskable-512.png',
  { flatten: '#F97316' }
);
await writePng(fullBleed, 180, 'web/public/icons/apple-touch-icon.png', { flatten: '#F97316' });

// iOS: light (opaque full-bleed sunset), dark (sunset-gradient glyph on transparent so iOS adds dark glass), tinted (monochrome on black)
const iosIcons = 'ios/NoteFlow/Resources/Assets.xcassets/AppIcon.appiconset';
await writePng(fullBleed, 1024, `${iosIcons}/AppIcon.png`, { flatten: '#F97316' });
await writePng(
  compose({ background: null, glyph: true, glyphFill: 'url(#bg)', scale: 0.92 }),
  1024,
  `${iosIcons}/AppIcon-Dark.png`
);
await writePng(
  compose({ background: null, glyph: true, glyphFill: '#EDEDED', scale: 0.92 }),
  1024,
  `${iosIcons}/AppIcon-Tinted.png`,
  { flatten: '#000000' }
);
fs.writeFileSync(
  out(`${iosIcons}/Contents.json`),
  JSON.stringify(
    {
      images: [
        { filename: 'AppIcon.png', idiom: 'universal', platform: 'ios', size: '1024x1024' },
        { appearances: [{ appearance: 'luminosity', value: 'dark' }], filename: 'AppIcon-Dark.png', idiom: 'universal', platform: 'ios', size: '1024x1024' },
        { appearances: [{ appearance: 'luminosity', value: 'tinted' }], filename: 'AppIcon-Tinted.png', idiom: 'universal', platform: 'ios', size: '1024x1024' },
      ],
      info: { author: 'xcode', version: 1 },
    },
    null,
    2
  ) + '\n'
);
const legacyIos = path.join(root, iosIcons, 'AppIcon-1024.png');
if (fs.existsSync(legacyIos)) fs.rmSync(legacyIos);
await writePng(roundedTile, 512, 'ios/NoteFlow/Resources/Assets.xcassets/AppLogo.imageset/AppLogo.png');

// Android adaptive launcher icon: full-bleed sunset background layer + white nib-N foreground inside the 66dp safe circle + themed monochrome layer.
const densities = { mdpi: 108, hdpi: 162, xhdpi: 216, xxhdpi: 324, xxxhdpi: 432 };
for (const [density, size] of Object.entries(densities)) {
  const dir = `android/app/src/main/res/mipmap-${density}`;
  await writePng(backgroundOnly, size, `${dir}/ic_launcher_background.png`, { flatten: '#F97316' });
  await writePng(compose({ background: null, glyph: true, glyphFill: '#FFFFFF', scale: 0.54 }), size, `${dir}/ic_launcher_foreground.png`);
  await writePng(compose({ background: null, glyph: true, glyphFill: '#FFFFFF', scale: 0.54 }), size, `${dir}/ic_launcher_monochrome.png`);
}
const adaptive = `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
`;
for (const name of ['ic_launcher', 'ic_launcher_round']) {
  fs.writeFileSync(out(`android/app/src/main/res/mipmap-anydpi-v26/${name}.xml`), adaptive);
}
await writePng(roundedTile, 512, 'android/app/src/main/res/drawable-nodpi/noteflow_logo.png');

console.log('\nAll NoteFlow icons generated.');
