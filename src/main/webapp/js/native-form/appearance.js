/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
import {words} from './messages.js';

/**
 * Appearance that a package brings: selectors, style properties, classes and attributes. Everything goes through the CSS
 * object model, so a content security policy without inline styles holds and a value cannot become a rule.
 */
export const TAGS = new Set(['table', 'thead', 'tbody', 'tfoot', 'tr', 'th', 'td', 'colgroup', 'col', 'caption', 'div', 'span', 'p', 'br', 'hr',
    'b', 'strong', 'i', 'em', 'small', 'big', 'sup', 'sub', 'u', 'ul', 'ol', 'li', 'dl', 'dt', 'dd', 'label', 'legend', 'fieldset', 'pre', 'center',
    'font', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6']);
/** On paper a copy can stand for a field with a long text. What the package says of the field is then true of the copy, with the same weight. */
const PAPER_COPY = {input: ':is(input,:where(.nf-copy-input))', textarea: ':is(textarea,:where(.nf-copy-textarea))'};
const CONTROL_TAGS = new Set(['input', 'select', 'option', 'textarea', 'button', 'img', 'nav', 'section', 'svg']);
const ATTRIBUTES = new Set(['width', 'height', 'colspan', 'rowspan', 'cellpadding', 'cellspacing', 'border', 'align', 'valign', 'nowrap', 'start',
    'scope', 'size', 'rows', 'cols', 'title', 'placeholder', 'tabindex', 'span', 'type', 'color', 'face', 'bgcolor', 'lang', 'dir', 'noshade', 'clear',
    'aria-label', 'aria-hidden', 'role']);
/** Class names of the pages that the compiler generates for a form without its own layout. The CARLOS style sheet has rules for them. */
const GENERATED = new Set(['nf-question', 'nf-label', 'nf-options', 'nf-option', 'nf-rows', 'nf-row-actions', 'nf-row-add']);
const PSEUDO = new Set(['first-child', 'last-child', 'checked', 'disabled', 'focus', 'hover']);
const FUNCTIONS = new Set(['is', 'not', 'has']);
const PROPERTY = /^[a-z][a-z-]{1,40}$/;
const VALUE = /^[A-Za-z0-9 #%.,()'"/+*_-]*$/;
// Functions are a closed list: a list of the dangerous ones misses the next one that can load a file, like image-set().
const FORBIDDEN = new RegExp('(^|[^a-z-])(?!(rgba?|hsla?|calc|min|max|clamp|round|minmax|repeat|fit-content|(repeating-)?(linear|radial)-gradient|' +
    '(translate|scale|rotate|skew)[xyz]?|matrix)[(])[a-z-]+ *[(]|javascript|/[*]', 'i');
/** Properties for which a browser leaves out a bare number other than 0. The schema has the same list and the same rule. */
export const SIZES = new Set([
    'width', 'height', 'min-width', 'max-width', 'min-height', 'max-height', 'top', 'right', 'bottom', 'left', 'gap', 'row-gap', 'column-gap',
    'grid-gap', 'grid-row-gap', 'grid-column-gap', 'column-width', 'column-rule', 'column-rule-width', 'font-size', 'letter-spacing', 'word-spacing',
    'text-indent', 'text-decoration-thickness', 'text-underline-offset', 'vertical-align', 'flex-basis', 'margin', 'margin-top', 'margin-right',
    'margin-bottom', 'margin-left', 'margin-block', 'margin-block-start', 'margin-block-end', 'margin-inline', 'margin-inline-start',
    'margin-inline-end', 'padding', 'padding-top', 'padding-right', 'padding-bottom', 'padding-left', 'padding-block', 'padding-block-start',
    'padding-block-end', 'padding-inline', 'padding-inline-start', 'padding-inline-end', 'border', 'border-top', 'border-right', 'border-bottom',
    'border-left', 'border-block', 'border-block-start', 'border-block-end', 'border-inline', 'border-inline-start', 'border-inline-end',
    'border-width', 'border-top-width', 'border-right-width', 'border-bottom-width', 'border-left-width', 'border-block-width',
    'border-block-start-width', 'border-block-end-width', 'border-inline-width', 'border-inline-start-width', 'border-inline-end-width',
    'border-spacing', 'border-radius', 'border-top-left-radius', 'border-top-right-radius', 'border-bottom-left-radius', 'border-bottom-right-radius',
    'border-start-start-radius', 'border-start-end-radius', 'border-end-start-radius', 'border-end-end-radius', 'outline', 'outline-width',
    'outline-offset', 'box-shadow', 'text-shadow', 'transform-origin', 'background-position', 'background-position-x', 'background-position-y',
    'background-size', 'grid-template-columns', 'grid-template-rows', 'grid-auto-columns', 'grid-auto-rows']);
const NO_UNIT = /(^|[ ,/])[+-]?(?![0.]*([ ,/]|$))[0-9.]+(e[+-]?[0-9]+)?(?=[ ,/]|$)(?!([^()]|[(]([^()]|[(][^()]*[)])*[)])*[)])/i;
// The id only raises every package rule above the rules of CARLOS and Bootstrap by the same amount.
const SHEET = '#native-form .nf-sheet ';
const TOKEN = /\s*([>+~,])\s*|(\s+)|\.([a-z][a-z0-9-]{0,63})|\[type="?([a-z]+)"?\]|:nth-child\(([0-9n+ -]{1,20}|odd|even)\)|:([a-z-]+)(\()?|([a-z][a-z0-9]*)|(\))/y;

/** A package class never meets a class of CARLOS or Bootstrap with the same name. */
export const className = name => GENERATED.has(name) ? name : 'pk-' + name;

/**
 * Selector of a package that can only match inside the sheet.
 *
 * @throws Error if it uses anything but the documented parts
 */
export function scopedSelector(select) {
    const refuse = () => { throw new Error('Unknown selector ' + select); };
    let result = SHEET;
    let depth = 0;
    TOKEN.lastIndex = 0;
    const text = select.trim();
    while (TOKEN.lastIndex < text.length) {
        const match = TOKEN.exec(text) ?? refuse();
        const [, combinator, space, name, type, nth, pseudo, opens, tag, closes] = match;
        // After the sheet itself, + and ~ would reach the elements beside it.
        if (/[+~]/.test(combinator) && result.endsWith(SHEET)) refuse();
        if (combinator) result += combinator === ',' && depth === 0 ? ', ' + SHEET : combinator;
        else if (space) result += ' ';
        else if (name) result += '.' + className(name);
        else if (type) result += '[type="' + type + '"]';
        else if (nth) result += ':nth-child(' + nth + ')';
        else if (pseudo) {
            if (!(opens ? FUNCTIONS : PSEUDO).has(pseudo)) refuse();
            result += ':' + pseudo + (opens ?? '');
            if (opens) depth++;
        } else if (tag) result += PAPER_COPY[tag] ?? (TAGS.has(tag) || CONTROL_TAGS.has(tag) ? tag : refuse());
        else if (closes) {
            if (depth-- === 0) refuse();
            result += ')';
        }
    }
    return depth === 0 && !result.split(', ').includes(SHEET) ? result : refuse();
}

const ZERO = '(0+([.]0*)?|[.]0+)';
const INVISIBLE = {opacity: new RegExp('^' + ZERO + '%?$'), transform: new RegExp('scale[a-z0-9]*[(]([^)]*,)? *' + ZERO + ' *[,)]', 'i')};
const NO_SIZE = new RegExp('^' + ZERO + '[a-z%]*$', 'i');
/** Why a question cannot have this style: only a condition or a region may hide an answer, because the engine announces those. */
const hidesAnswer = (name, value) => ['width', 'height', 'max-width', 'max-height', 'font-size'].includes(name) && NO_SIZE.test(value) ||
    name === 'display' && value.startsWith('none') || name === 'visibility' && value !== 'visible';

/** Writes checked declarations to an element or a rule. */
export function setStyle(target, declarations, important) {
    for (const [name, value] of Object.entries(declarations ?? {})) {
        // A fixed box would leave the sheet and could cover the rest of the page.
        if (!PROPERTY.test(name) || typeof value !== 'string' || !VALUE.test(value) || FORBIDDEN.test(value) ||
                name === 'position' && ['fixed', 'sticky'].includes(value.trim()) || INVISIBLE[name]?.test(value.trim()) || SIZES.has(name) && NO_UNIT.test(value)) throw new Error('Unknown style ' + name);
        target.style.setProperty(name, value, important ? 'important' : '');
    }
}

/** Constructed style sheet with the rules of a package, in their order, for the document of the given window. */
export function packageStyles(rules, {CSSStyleSheet, CSSMediaRule} = globalThis) {
    const sheet = new CSSStyleSheet();
    const media = {screen: null, print: null};
    for (const rule of rules ?? []) {
        const selector = scopedSelector(rule.select);
        const target = rule.media && rule.media !== 'all' ? '@media ' + rule.media + '{' + selector + '{}}' : selector + '{}';
        if (rule.media && rule.media !== 'all' && !Object.hasOwn(media, rule.media)) throw new Error('Unknown media ' + rule.media);
        let inserted = sheet.cssRules[sheet.insertRule(target, sheet.cssRules.length)];
        // Style rules have a list of nested rules as well.
        if (inserted instanceof CSSMediaRule) inserted = inserted.cssRules[0];
        setStyle(inserted, rule.set, rule.important);
    }
    return sheet;
}

/** Paper of the browser's own print function. */
export function paperStyles(print) {
    const sheet = new CSSStyleSheet();
    if (!print) return sheet;
    const {size, orientation, margin} = print;
    if (size && !['letter', 'legal', 'a4'].includes(size) || orientation && !['portrait', 'landscape'].includes(orientation) ||
            margin && !/^[0-9]{1,3}([.][0-9]{1,2})?(mm|in|pt)$/.test(margin)) throw new Error('Unknown paper');
    const declarations = [size || orientation ? 'size:' + [size, orientation].filter(Boolean).join(' ') : '', margin ? 'margin:' + margin : ''];
    sheet.insertRule('@page{' + declarations.filter(Boolean).join(';') + '}');
    return sheet;
}

/** Width of the text on that paper. Without a size it is the narrower one of A4 and letter: a copy too many does no harm. */
export function paperWidth({size = 'a4', orientation = 'portrait', margin = '10mm'} = {}) {
    const [short, long] = {letter: [216, 279], legal: [216, 356], a4: [210, 297]}[size];
    return 'calc(' + (orientation === 'landscape' ? long : short) + 'mm - 2 * ' + margin + ')';
}

/** Applies classes, attributes and style of a node to its element. */
export function dress(element, node) {
    for (const name of node.classes ?? []) element.classList.add(className(name));
    for (const [name, value] of Object.entries(node.attributes ?? {})) {
        if (!ATTRIBUTES.has(name)) throw new Error('Unknown attribute ' + name);
        element.setAttribute(name, typeof value === 'object' ? words(value) : value);
    }
    setStyle(element, node.style);
    return element;
}

/** The same for a question. Its kind belongs to the engine, and its answer has to stay visible. */
export function dressControl(element, node) {
    if (Object.hasOwn(node.attributes ?? {}, 'type')) throw new Error('Unknown attribute type of a question');
    for (const [name, value] of Object.entries(node.style ?? {})) if (hidesAnswer(name, String(value).trim().toLowerCase())) throw new Error('Unknown style ' + name + ' of a question');
    return dress(element, node);
}
