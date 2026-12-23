#!/usr/bin/env node
// Renders every platform icon from assets/icon/noteflow-icon-master.svg.
// Usage (repo root): npm install && npm run icons
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const master = fs.readFileSync(path.join(root, 'assets/icon/noteflow-icon-master.svg'), 'utf8');

function variant({ background = true, foreground = true, rounded = false } = {}) {
  let svg = master;
  if (!background) svg = svg.replace(/<!--BG-->[\s\S]*?<!--\/BG-->/, '');
  if (!foreground) svg = svg.replace(/<!--FG-->[\s\S]*?<!--\/FG-->/, '');
  svg = svg
    .replace('<!--CLIP-START-->', rounded ? '<g clip-path="url(#nfRound)">' : '')
    .replace('<!--CLIP-END-->', rounded ? '</g>' : '');
  return svg;
}

function out(rel) {
  const p = path.join(root, rel);
  fs.mkdirSync(path.dirname(p), { recursive: true });
  return p;
}

async function render(svg, size) {
  return sharp(Buffer.from(svg), { density: 144 }).resize(size, size).png().toBuffer();
}

async function writePng(svg, size, rel, { opaque = false } = {}) {
  let img = sharp(await render(svg, size));
  if (opaque) img = img.flatten({ background: '#3F63F2' }).removeAlpha();
  await img.png().toFile(out(rel));
  console.log(`✓ ${rel} (${size}px)`);
}

// Android adaptive foreground: artwork shrunk into the 66dp safe zone of the 108dp canvas.
async function writeAdaptiveForeground(size, rel) {
  const inner = Math.round(size * 0.8);
  const pad = Math.floor((size - inner) / 2);
  const art = await render(variant({ background: false }), inner);
  await sharp({ create: { width: size, height: size, channels: 4, background: { r: 0, g: 0, b: 0, alpha: 0 } } })
    .composite([{ input: art, left: pad, top: pad }])
    .png()
    .toFile(out(rel));
  console.log(`✓ ${rel} (${size}px foreground)`);
}

const full = variant();
const rounded = variant({ rounded: true });
const backgroundOnly = variant({ foreground: false });

fs.writeFileSync(out('assets/icon/noteflow-icon.svg'), rounded);
fs.writeFileSync(out('web/public/noteflow-icon.svg'), rounded);
console.log('✓ assets/icon/noteflow-icon.svg + web/public/noteflow-icon.svg');

// Web / PWA
await writePng(rounded, 32, 'web/public/icons/favicon-32.png');
await writePng(rounded, 192, 'web/public/icons/icon-192.png');
await writePng(rounded, 512, 'web/public/icons/icon-512.png');
await writePng(full, 512, 'web/public/icons/maskable-512.png', { opaque: true });
await writePng(full, 180, 'web/public/icons/apple-touch-icon.png', { opaque: true });

// iOS (App Store icon must be opaque; iOS applies its own mask)
await writePng(full, 1024, 'ios/NoteFlow/Resources/Assets.xcassets/AppIcon.appiconset/AppIcon-1024.png', { opaque: true });
await writePng(rounded, 512, 'ios/NoteFlow/Resources/Assets.xcassets/AppLogo.imageset/AppLogo.png');

// Android adaptive launcher icon + in-app logo
const densities = { mdpi: 108, hdpi: 162, xhdpi: 216, xxhdpi: 324, xxxhdpi: 432 };
for (const [density, size] of Object.entries(densities)) {
  await writePng(backgroundOnly, size, `android/app/src/main/res/mipmap-${density}/ic_launcher_background.png`, { opaque: true });
  await writeAdaptiveForeground(size, `android/app/src/main/res/mipmap-${density}/ic_launcher_foreground.png`);
}
await writePng(rounded, 512, 'android/app/src/main/res/drawable-nodpi/noteflow_logo.png');

console.log('\nAll NoteFlow icons generated.');
