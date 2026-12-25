// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

// Regenerate the CARLOS appointment icons with Node 24, independently of the web build.
//   tools=$(mktemp -d)
//   npm install --prefix "$tools" sharp@0.35.5
//   NODE_PATH="$tools/node_modules" node scripts/generate-appointment-icons.js
const path = require('node:path');
const { writeFile } = require('node:fs/promises');
const sharp = require('sharp');

const images = path.resolve(__dirname, '../src/main/webapp/images');

// Centre lines on an 18 by 24 grid. Give the digits wide counters so the
// number remains readable when the schedule compresses the badge to a square.
const digits = [
    'M9 4 Q3 4 3 10 V14 Q3 20 9 20 Q15 20 15 14 V10 Q15 4 9 4 Z',
    'M4 8 L10 4 V20 M4 20 H16',
    'M3 8 Q4 4 9 4 C16 4 17 10 12 13 L3 20 H16',
    'M3 4 H15 L8 11 H10 C18 11 17 20 10 20 H4',
    'M10 4 L2 15 H17 M13 9 V21',
    'M15 4 H4 L3 11 H10 C18 11 17 20 10 20 H4',
    'M14 4 H11 Q3 4 3 13 V15 Q3 20 9 20 C17 20 17 11 10 11 H4',
    'M2 4 H16 L7 20',
    'M9 4 C1 4 2 12 9 12 C16 12 17 4 9 4 Z M9 12 C0 12 1 20 9 20 C17 20 18 12 9 12 Z',
    'M4 20 H7 Q15 20 15 11 V9 Q15 4 9 4 C1 4 1 13 8 13 H14',
];

// A dot, a pen and a check distinguish the states independently of colour.
const states = [
    { prefix: '', background: '#163f91', ink: '#ffffff', rail: '#bcdafe',
        mark: '<circle cx="8" cy="12" r="4.5"/>' },
    { prefix: 'S', background: '#f1eaff', ink: '#441879', rail: '#56218a',
        mark: '<path d="M2 19 L3 14 L10 5 L14 8 L7 17 Z M11 4 L12 2 L16 5 L15 7 Z"/>' },
    { prefix: 'V', background: '#005b4c', ink: '#ffffff', rail: '#96f1c7',
        mark: '<path d="M1 13 L4 10 L7 14 L13 5 L16 8 L7 21 Z"/>' },
];

function badge(state, artwork, width, height) {
    const { background, ink, rail, mark } = state;
    const symbol = state.prefix === 'S' ? '#ffffff' : background;
    return `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 55 24">
        <rect width="55" height="24" rx="4" fill="${background}"/>
        <path fill="${rail}" d="M4 0 H16 V24 H4 Q0 24 0 20 V4 Q0 0 4 0"/>
        <g fill="${symbol}">${mark}</g>
        <g fill="none" stroke="${ink}" stroke-width="4" stroke-linejoin="round"
           stroke-linecap="round">${artwork}</g>
    </svg>`;
}

function numeral(number) {
    return number < 10
        ? `<path transform="translate(21 0) scale(1.6 1)" d="${digits[number]}"/>`
        : `<path transform="translate(16 0)" d="${digits[1]}"/>
           <path transform="translate(35 0)" d="${digits[number - 10]}"/>`;
}

// An open doorway, with a contrasting knob on the angled door.
function emptyRoom(state) {
    return badge(state, `
        <path d="M24 20 V4 H46 V20"/>
        <path stroke="none" fill="${state.ink}" d="M24 3 L37 7 V18 L24 22 Z"/>
        <circle stroke="none" fill="${state.background}" cx="33" cy="12" r="1.8"/>`, 23, 10);
}

const confirmed = `<svg xmlns="http://www.w3.org/2000/svg" width="23" height="10">
    <rect width="23" height="10" rx="2" fill="#103c54"/>
    <rect x="3" y="4" width="3" height="5" rx="0.5" fill="#72e4cf"/>
    <path fill="#fff" d="M7 4 L10 3 L12 1 Q15 0 14 3.5 H19 Q21 3.5 20 5.5
        L18 8.5 Q17.5 9 16 9 H10 L7 8 Z"/>
</svg>`;

function gif(svg) {
    return sharp(Buffer.from(svg)).gif({ colours: 32, dither: 0 }).toBuffer();
}

async function generate() {
    for (const state of states) {
        for (let number = 1; number <= 16; number++) {
            const file = path.join(images, `${state.prefix}${number}.gif`);
            await writeFile(file, await gif(badge(state, numeral(number), 55, 24)));
        }
        // The database and the fixed status list use different signed/verified names.
        const room = await gif(emptyRoom(state));
        await writeFile(path.join(images, `${state.prefix}empty.gif`), room);
        if (state.prefix) {
            await writeFile(path.join(images, `e${state.prefix.toLowerCase()}.gif`), room);
        }
    }
    await sharp(Buffer.from(confirmed)).png().toFile(path.join(images, 'thumb.png'));
}

generate().catch(error => {
    console.error(error);
    process.exitCode = 1;
});
