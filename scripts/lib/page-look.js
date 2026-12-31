/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/**
 * Writes the attributes and elements that HTML has given up for the look of a page as classes of css/carlosPage.css and as
 * styles, for scripts/finish-page.js. What it does not know, and what gets its value from the server, stays as it is.
 */

const COLOR = /^(?:#[0-9a-f]{3}|#[0-9a-f]{6}|[a-z]+)$/i;
const SIZES = ['x-small', 'small', 'medium', 'large', 'x-large', 'xx-large', 'xxx-large'];
/** These elements are written as others. */
const ELEMENTS = {
  font: {name: 'span'}, center: {name: 'div', classes: ['align-center']}, nobr: {name: 'span', classes: ['no-wrap']},
  big: {name: 'span', styles: ['font-size: larger']}, tt: {name: 'span', styles: ['font-family: monospace']},
};

/** A length as HTML reads it: "740px" and "740" are the same. */
function length(value) {
  const found = /^\s*(\d+)\s*(px|%)?\s*$/i.exec(value);
  return found && Number(found[1]) > 0 ? `${found[1]}${found[2] === '%' ? '%' : 'px'}` : null;
}

// Each of these takes the value of an attribute and gives the classes and styles for it, or null if it does not know it.
const nothing = () => ({});
const unknown = () => null;
const measure = (property) => (value) => (length(value) ? {styles: [`${property}: ${length(value)}`]} : null);
const color = (property) => (value) => (COLOR.test(value) ? {styles: [`${property}: ${value}`]} : null);
const oneOf = (values) => (value) => values[value.toLowerCase()] ?? null;
const cells = (kind) => (value) => (/^[0-5](?:px)?$/.test(value) ? {classes: [`cell-${kind}-${value[0]}`]} : null);
const background = (value) => (/^(?:white|#fff|#ffffff)$/i.test(value) ? {classes: ['bg-white']} : color('background-color')(value));

const align = oneOf({
  left: {classes: ['align-left']}, right: {classes: ['align-right']}, justify: {classes: ['align-justify']},
  center: {classes: ['align-center']}, middle: {classes: ['align-center']},
});
const valign = oneOf({
  top: {classes: ['valign-top']}, center: {classes: ['valign-middle']}, middle: {classes: ['valign-middle']},
  bottom: {classes: ['valign-bottom']}, baseline: {classes: ['valign-baseline']},
});

function fontSize(value) {
  const found = /^\s*([+-]?)(\d)\s*$/.exec(value);
  if (!found) return null;
  const size = found[1] ? 3 + Number(found[1] + found[2]) : Number(found[2]);
  return {styles: [`font-size: ${SIZES[Math.min(7, Math.max(1, size)) - 1]}`]};
}

function fontFace(value) {
  const names = value.split(',').map((name) => name.trim()).filter(Boolean);
  return names.length && names.every((name) => /^[a-z][\w -]*$/i.test(name)) ? {styles: [`font-family: ${names.join(', ')}`]} : null;
}

const CELL = {width: measure('width'), height: measure('height'), align, valign, bgcolor: background, bordercolor: unknown, nowrap: () => ({classes: ['no-wrap']})};
const ROWS = {align, valign, bgcolor: background, bordercolor: unknown};
/** With one of these a browser draws other lines for border, also for border="0". */
const LINES = ['bordercolor', 'rules', 'frame'];
const KNOWN = {
  table: {
    width: measure('width'), height: measure('height'), bgcolor: background, valign: nothing, cellspacing: cells('spacing'), cellpadding: cells('padding'),
    border: oneOf({0: {}, '0px': {}, 1: {classes: ['cell-borders']}}), bordercolor: unknown, rules: unknown, frame: unknown,
    align: oneOf({center: {styles: ['margin-left: auto', 'margin-right: auto']}, left: {styles: ['float: left']}, right: {styles: ['float: right']}}),
  },
  tbody: ROWS, thead: ROWS, tfoot: ROWS, tr: {...ROWS, height: measure('height'), width: nothing}, td: CELL, th: CELL,
  div: {align, nowrap: nothing}, p: {align}, h1: {align}, h2: {align}, h3: {align}, h4: {align}, h5: {align}, h6: {align},
  body: {bgcolor: background, text: color('color'), bgproperties: nothing, vlink: oneOf({'#0000ff': {classes: ['links-stay-blue']}, blue: {classes: ['links-stay-blue']}})},
  font: {color: color('color'), face: fontFace, size: fontSize}, center: {}, nobr: {}, big: {}, tt: {},
  img: {border: oneOf({0: {}, '0px': {}}), align: oneOf({middle: {styles: ['vertical-align: middle']}, absmiddle: {styles: ['vertical-align: middle']}})},
  br: {clear: oneOf({all: {styles: ['clear: both']}, both: {styles: ['clear: both']}, left: {styles: ['clear: left']}, right: {styles: ['clear: right']}})},
  hr: {width: measure('width')},
};

const MARGINS = ['topmargin', 'leftmargin', 'rightmargin', 'bottommargin', 'marginwidth', 'marginheight'];
/** The margins of the whole page. Browsers take the left one for both sides and the top one for the bottom as well. */
function margins(attributes) {
  const value = (...names) => names.map((name) => attributes.get(name)?.value).find((text) => text !== undefined);
  const [across, down] = [value('marginwidth', 'leftmargin'), value('marginheight', 'topmargin')];
  if (![across, down].every((text) => text === undefined || /^\d+(?:px)?$/.test(text))) return null;
  const pixels = (text) => (Number.parseInt(text, 10) ? `${Number.parseInt(text, 10)}px` : '0');
  if (across !== undefined && down !== undefined) return {styles: [`margin: ${[...new Set([down, across].map(pixels))].join(' ')}`]};
  if (across !== undefined) return {styles: [`margin-left: ${pixels(across)}`, `margin-right: ${pixels(across)}`]};
  return down === undefined ? {} : {styles: [`margin-top: ${pixels(down)}`, `margin-bottom: ${pixels(down)}`]};
}

const HIDDEN = '\u0001';
/** The page with the same length, in which everything of the server and every script is hidden: no tag and no quote is left of it. */
function withoutServer(source) {
  const hide = (text) => text.replace(/[^\n]/g, HIDDEN);
  return source.replace(/<%--[\s\S]*?--%>|<%[\s\S]*?%>|[$#]\{(?:'[^']*'|"[^"]*"|[^'"}])*\}/g, hide)
    .replace(/<!-{2}[\s\S]*?-->/g, hide)
    .replace(/(<(script|style)\b[^>]*>)([\s\S]*?)(?=<\/\2)/gi, (all, tag, name, text) => tag + hide(text))
    // A tag of the server can be a part of a value.
    .replace(/<\/?[a-z]\w*:\w+(?:\s+[\w:-]+\s*=\s*(?:"[^"]*"|'[^']*'))*\s*\/?>/gi, hide);
}

/** The attributes of a tag by their names in small letters, or null if the tag is not written in the usual way. */
function attributesIn(masked, source, from) {
  const all = new Map();
  const pattern = /\s+([a-z][\w:-]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>=`]+)))?/iy;
  let end = 0;
  for (let found = pattern.exec(masked); found; found = pattern.exec(masked)) {
    end = pattern.lastIndex;
    const name = found[1].toLowerCase();
    const quoted = found[2] ?? found[3];
    const text = quoted ?? found[4] ?? '';
    const start = from + end - text.length - (quoted === undefined ? 0 : 1);
    if (all.has(name)) return null;
    all.set(name, {value: source.slice(start, start + text.length), isOfServer: text.includes(HIDDEN),
      from: from + found.index, to: from + end, quote: found[3] === undefined ? '"' : "'"});
  }
  return /^\s*\/?$/.test(masked.slice(end)) ? all : null;
}

/** What becomes of a tag: its classes, its styles, the attributes that go, and whether something for the look is left. */
function changeOf({name, attributes}) {
  const {classes = [], styles = []} = ELEMENTS[name] ?? {};
  const change = {classes: [...classes], styles: [...styles], removed: [], isLeft: false};
  const take = (names, found) => {
    if (!found) {
      change.isLeft = true;
      return;
    }
    change.classes.push(...found.classes ?? []);
    change.styles.push(...found.styles ?? []);
    change.removed.push(...names);
  };
  const hasOtherLines = name === 'table' && LINES.some((attribute) => attributes.has(attribute));
  for (const [attribute, {value, isOfServer}] of attributes) {
    const known = KNOWN[name][attribute];
    if (known) take([attribute], isOfServer || (attribute === 'border' && hasOtherLines) ? null : known(value));
  }
  const around = name === 'body' ? MARGINS.filter((attribute) => attributes.has(attribute)) : [];
  if (around.length) take(around, around.some((attribute) => attributes.get(attribute).isOfServer) ? null : margins(attributes));
  return change;
}

/** The tag with the classes and styles added and the attributes taken away. */
function written(source, tag, {classes, styles, removed}) {
  const edits = removed.map((name) => ({...tag.attributes.get(name), text: ''}));
  const added = [];
  for (const [name, text, separator] of [['class', classes.join(' '), ' '], ['style', styles.join('; '), '; ']]) {
    const old = tag.attributes.get(name);
    if (text && old) edits.push({...old, text: ` ${name}=${old.quote}${text}${old.value.trim() ? separator + old.value.trim() : ''}${old.quote}`});
    else if (text) added.push(` ${name}="${text}"`);
  }
  // What the page says itself stays behind the rest, so it goes on to win.
  const rest = edited(source, edits, tag.start, tag.to);
  return `<${ELEMENTS[tag.name]?.name ?? source.slice(tag.from + 1, tag.start)}${added.length ? rest.replace(/\s*(\/?>)$/, (all, close) => added.join('') + close) : rest}`;
}

function edited(source, edits, from = 0, to = source.length) {
  let [text, at] = ['', from];
  for (const edit of [...edits].sort((a, b) => a.from - b.from)) {
    text += source.slice(at, edit.from) + edit.text;
    at = edit.to;
  }
  return text + source.slice(at, to);
}

/** Whether the tag has something for the look. The attributes of a tag with server code between them are not known. */
function hasOldLook({name, text, attributes, change}) {
  if (change) return change.isLeft || change.removed.length > 0 || name in ELEMENTS;
  const names = attributes ? [...attributes.keys()] : [...text.matchAll(/\s([a-z]+)\s*=/gi)].map((found) => found[1].toLowerCase());
  return name in ELEMENTS || names.some((attribute) => attribute in KNOWN[name]);
}

/** Returns the page with the look written anew, and the number of tags that had an old one. */
function look(source) {
  const masked = withoutServer(source);
  const tags = [...masked.matchAll(/<([a-z][a-z0-9]*)((?:"[^"]*"|'[^']*'|[^<>"'])*)>/gi)]
    .map((found) => {
      const start = found.index + 1 + found[1].length;
      return {name: found[1].toLowerCase(), text: found[2], from: found.index, start, to: found.index + found[0].length, attributes: attributesIn(found[2], source, start)};
    })
    .filter(({name}) => KNOWN[name])
    .map((tag) => ({...tag, change: tag.attributes && changeOf(tag)}));
  const old = tags.filter(hasOldLook).length;
  const edits = [];
  for (const name of Object.keys(ELEMENTS)) {
    // The end of an element does not say to which beginning it belongs: all of them get the other name, or none.
    const own = tags.filter((tag) => tag.name === name);
    const ends = [...masked.matchAll(new RegExp(`</${name}\\s*>`, 'gi'))];
    if (own.length === ends.length && own.every(({change}) => change && !change.isLeft)) {
      ends.forEach((end) => edits.push({from: end.index, to: end.index + end[0].length, text: `</${ELEMENTS[name].name}>`}));
    } else {
      own.forEach((tag) => { tag.change = null; });
    }
  }
  for (const tag of tags) {
    if (tag.change && (tag.change.removed.length || ELEMENTS[tag.name])) edits.push({from: tag.from, to: tag.to, text: written(source, tag, tag.change)});
  }
  return {page: edited(source, edits), old};
}

module.exports = {look};
