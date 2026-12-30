// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: GPL-3.0-or-later
'use strict';

// Optional regeneration with the same Node 24 and sharp version as the icon generators.
//   tools=$(mktemp -d)
//   npm install --prefix "$tools" sharp@0.35.5
//   NODE_PATH="$tools/node_modules" node scripts/generate-carlos-spinner.js
// Append --check to verify the checked-in GIF without writing it.
const path = require('node:path');
const { readFile, writeFile } = require('node:fs/promises');
const sharp = require('sharp');

const images = path.resolve(__dirname, '../src/main/webapp/images');
// The JSPs and the cumulative lab check use this historical URL for an animated GIF.
const target = path.join(images, 'spinner.jpg');
// Three frames per edge keep the original 1.8 second loop at the displayed size.
const frameCount = 18;
const frameDelay = 100;

// Each edge is one sixth of the loop. Draw the trail in edge lengths, then
// rotate each piece into place so the highlight follows the stationary hexagon.
function frame(logo, index) {
    const edge = 270;
    const head = 6 * index / frameCount;
    const tail = head - 4;
    const pieces = [];
    for (let side = Math.floor(tail); side < head; side++) {
        const start = Math.max(0, tail - side) * edge;
        const end = Math.min(1, head - side) * edge;
        const offset = (tail - side) * edge;
        const id = `edge${side + 4}`;
        pieces.push(`
            <defs>
                <linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="${offset}" x2="${offset + 4 * edge}">
                    <stop stop-color="#dcecf9"/>
                    <stop offset="0.43" stop-color="#70b3e9"/>
                    <stop offset="0.8" stop-color="#194b8d"/>
                    <stop offset="1" stop-color="#009fda"/>
                </linearGradient>
            </defs>
            <path transform="rotate(${side * 60}) translate(0 -${edge}) rotate(30)"
                d="M${start} 0H${end}" stroke="url(#${id})"/>`);
    }
    return Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink"
            width="100" height="77" viewBox="-400 -300 800 600">
        <rect x="-400" y="-300" width="800" height="600" fill="white"/>
        <image x="-232" y="-232" width="464" height="464" xlink:href="data:image/png;base64,${logo}"/>
        <g fill="none" stroke-width="24" stroke-linecap="round" stroke-linejoin="round">
            <path d="M0 -270L233.827 -135V135L0 270L-233.827 135V-135Z" stroke="#dcecf9"/>
            ${pieces.join('')}
        </g>
    </svg>`);
}

async function generate() {
    const logo = await readFile(path.join(images, 'carlos-logo.png'), 'base64');
    const frames = Array.from({ length: frameCount }, (_, i) => frame(logo, i));
    const gif = await sharp(frames, { join: { animated: true } })
        .gif({
            delay: Array(frameCount).fill(frameDelay), loop: 0,
            // Share a small palette and skip imperceptible changes in the gradient.
            colours: 16, dither: 0, interPaletteMaxError: 256, interFrameMaxError: 20
        }).toBuffer();
    if (gif.length >= 10 * 1024) throw new Error('Keep the loading spinner below 10 KiB');
    if (process.argv.includes('--check')) {
        if (!gif.equals(await readFile(target))) throw new Error('Regenerate images/spinner.jpg');
    } else {
        await writeFile(target, gif);
    }
}

generate().catch(error => {
    console.error(error);
    process.exitCode = 1;
});
