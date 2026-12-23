#!/usr/bin/env node
// Renders every platform icon from assets/icon/noteflow-mark.svg (+ -mono and -on-blue variants).
// The mark has no background tile: icons are transparent wherever the platform allows it, and only
// platforms that require an opaque icon (iOS light icon, apple-touch, PWA maskable) get the NoteFlow blue tile.
// Usage (repo root): npm install && npm run icons
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const inner = file => {
  const svg = fs.readFileSync(path.join(root, 'assets/icon', file), 'utf8');
  return svg.replace(/^[\s\S]*?<svg[^>]*>/, '').replace(/<\/svg>\s*$/, '');
};
const mark = inner('noteflow-mark.svg');
const mono = inner('noteflow-mark-mono.svg');
const onBlue = inner('noteflow-mark-on-blue.svg');

const BLUE_TILE = 'url(#nfTile)';
const tileDefs = `<defs><linearGradient id="nfTile" x1=".15" y1="0" x2=".85" y2="1"><stop stop-color="#4D90FF"/><stop offset="1" stop-color="#2563EB"/></linearGradient></defs>`;

/** Wraps the mark in a 64×64 canvas: optional background, mark scaled about the centre. */
function compose({ art = mark, background = null, scale = 1, fill = null } = {}) {
  const bg = background ? `<rect width="64" height="64" fill="${background}"/>` : '';
  const tinted = fill ? `<g fill="${fill}" stroke="${fill}">${art.replace(/(fill|stroke)="white"/g, '')}</g>` : art;
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64" width="1024" height="1024">${tileDefs}${bg}<g transform="translate(32 32) scale(${scale}) translate(-32 -32)">${tinted}</g></svg>`;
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

const bare = compose();
const blueSquare = compose({ art: onBlue, background: BLUE_TILE });

fs.writeFileSync(out('assets/icon/noteflow-icon.svg'), bare);
fs.writeFileSync(out('web/public/noteflow-icon.svg'), bare);
console.log('✓ assets/icon/noteflow-icon.svg + web/public/noteflow-icon.svg');

// Web / PWA (transparent; the maskable and apple-touch icons must be opaque, so they use the blue tile)
await writePng(compose({ scale: 1.15 }), 32, 'web/public/icons/favicon-32.png');
await writePng(compose({ scale: 1.1 }), 192, 'web/public/icons/icon-192.png');
await writePng(compose({ scale: 1.1 }), 512, 'web/public/icons/icon-512.png');
await writePng(compose({ art: onBlue, background: BLUE_TILE, scale: 0.8 }), 512, 'web/public/icons/maskable-512.png', { flatten: '#2563EB' });
await writePng(blueSquare, 180, 'web/public/icons/apple-touch-icon.png', { flatten: '#2563EB' });

// iOS: light must be opaque (blue tile), dark is transparent so iOS supplies its dark backdrop, tinted is grayscale on black
const iosIcons = 'ios/NoteFlow/Resources/Assets.xcassets/AppIcon.appiconset';
await writePng(blueSquare, 1024, `${iosIcons}/AppIcon.png`, { flatten: '#2563EB' });
await writePng(bare, 1024, `${iosIcons}/AppIcon-Dark.png`);
await writePng(compose({ art: mono, fill: '#EDEDED' }), 1024, `${iosIcons}/AppIcon-Tinted.png`, { flatten: '#000000' });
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
await writePng(bare, 512, 'ios/NoteFlow/Resources/Assets.xcassets/AppLogo.imageset/AppLogo.png');

// Android adaptive launcher icon: transparent background layer (no white plate), the mark sized to fill the
// 72dp visible area while staying inside the 66dp safe circle, plus a themed monochrome layer.
const densities = { mdpi: 108, hdpi: 162, xhdpi: 216, xxhdpi: 324, xxxhdpi: 432 };
for (const [density, size] of Object.entries(densities)) {
  const dir = `android/app/src/main/res/mipmap-${density}`;
  const legacyBackground = path.join(root, dir, 'ic_launcher_background.png');
  if (fs.existsSync(legacyBackground)) fs.rmSync(legacyBackground);
  await writePng(compose({ scale: 0.76 }), size, `${dir}/ic_launcher_foreground.png`);
  await writePng(compose({ art: mono, scale: 0.76 }), size, `${dir}/ic_launcher_monochrome.png`);
}
const adaptive = `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@android:color/transparent" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
`;
for (const name of ['ic_launcher', 'ic_launcher_round']) {
  fs.writeFileSync(out(`android/app/src/main/res/mipmap-anydpi-v26/${name}.xml`), adaptive);
}
await writePng(bare, 512, 'android/app/src/main/res/drawable-nodpi/noteflow_logo.png');

console.log('\nAll NoteFlow icons generated.');
