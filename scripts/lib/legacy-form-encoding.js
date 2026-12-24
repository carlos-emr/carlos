/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Encode the saved values that legacy encounter-form pages print back into their boxes (issue #5090).
//
// The older BC form pages print each saved value straight into the page:
//   <input type="text" name="pg1_ht" value="<%= props.getProperty("pg1_ht", "") %>">
// so a height of 5'6" or a note with a quoted word is cut off at the first double quote when the
// form is reopened, and the next save stores the cut-off text. A value with <, > or & is changed too.
// This module finds every JSP output expression (<%= ... %>) that prints a saved value (anything read
// from `props`) and wraps it in the CARLOS null-safe encoder for the place it is printed:
//   inside a quoted HTML attribute       SafeEncode.forHtmlAttribute(...)
//   between tags                         SafeEncode.forHtmlContent(...)
//   inside a JavaScript string literal   SafeEncode.forJavaScript(...)
//   inside a JavaScript comment          SafeEncode.forJavaScript(...)  (the server still prints it there)
// The browser decodes each of these back to the exact characters, so the box shows, and the next save
// posts, what was typed.
//
// Left as they are, because they print no typed text:
//   - a bare expression inside a tag on a checkbox or radio input: FrmRecordHelp loads a boolean column
//     as the fixed attribute text checked='checked' (or ""), which the box needs unencoded;
//   - a number or a picture that a function of the page makes of the value (PAGE_FUNCTIONS below);
//   - a ternary whose branches are string literals (selected="", print-URL fragments): a constant;
//   - the same state printed by <carlos:encode> bare in the tag of a checkbox or radio input;
//   - expressions inside a JSP custom tag's attribute (<carlos:encode value='<%= ... %>'/>), which the
//     tag already encodes.
// Anything else (a saved value printed as bare JavaScript code, or into an event-handler attribute) is
// reported as unhandled, so it is fixed by hand rather than guessed at.
//
// Used by scripts/encode-legacy-form-values.js (the codemod) and scripts/legacy-form-value-encoding.test.js
// (which pins that every listed page has no unencoded saved value left).
'use strict';

const path = require('node:path');

const FORM_DIR = path.join(__dirname, '..', '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'form');

/** The BC form pages issue #5090 names: BC-AR (original, 2007, 2012), both Birth Summaries, both
 * BC-NewBorn versions, BC-INR, Chart Checklist and the BC Health Passport. */
const BC_LEGACY_FORM_PAGES = [
  'formbcarpg1.jsp', 'formbcarpg2.jsp', 'formbcarpg3.jsp',
  'formbcar2007pg1.jsp', 'formbcar2007pg2.jsp', 'formbcar2007pg3.jsp',
  'formbcar2012pg1.jsp', 'formbcar2012pg2.jsp', 'formbcar2012pg3.jsp',
  'formbcbirthsummo.jsp', 'formbcbirthsummo2008.jsp',
  'formbcnewbornpg1.jsp', 'formbcnewbornpg2.jsp', 'formbcnewbornpg3.jsp',
  'formBCNewBorn2008pg1.jsp', 'formBCNewBorn2008pg2.jsp', 'formBCNewBorn2008pg3.jsp',
  'formbcinr.jsp', 'formbcclientchartchecklist.jsp',
  'formbchppg1.jsp', 'formbchppg2.jsp',
];

/** The pages of the Rourke records 2006 and 2009, corrected in the same way afterwards. */
const ROURKE_FORM_PAGES = [
  ...[1, 2, 3, 4].flatMap(guide => [`formrourke2006p${guide}.jsp`, `formrourke2009p${guide}.jsp`]), 'formrourke2009complete.jsp',
];

/** Every other form page that printed typed text without an encoder (#3050): 46 pages and prints. */
const REMAINING_FORM_PAGES = [
  'form2minwalk.jsp', 'formadfv2.jsp', 'formannualfemale.jsp', 'formannualfemaleV2.jsp', 'formannualmale.jsp',
  'formannualmaleV2.jsp', 'formBCAR2020Attachments.jsp', 'formBCAR2020pg1.jsp', 'formBCAR2020pg2.jsp', 'formBCAR2020pg3.jsp',
  'formBCAR2020pg4.jsp', 'formBCAR2020pg5.jsp', 'formcaregiver.jsp', 'formCESD.jsp', 'formchf.jsp', 'formcostquestionnaire.jsp',
  'formcounsellorassessment.jsp', 'formDischargeSummary.jsp', 'formDischargeSummaryPrint.jsp', 'formfalls.jsp',
  'formgripstrength.jsp', 'formhomefalls.jsp', 'formimmunallergy.jsp', 'formintakeinfo.jsp', 'formInternetAccess.jsp',
  'formlabreqprint.jsp',
  'formlatelifeFDIdisability.jsp', 'formlatelifeFDIfunction.jsp', 'formmmse.jsp', 'formperimenopausal.jsp',
  'formPositionHazard.jsp', 'formreceptionassessment.jsp', 'formrourke2017complete.jsp', 'formrourke2017p3.jsp',
  'formrourke2017p4.jsp', 'formrourke2020complete.jsp', 'formRourke2020p3.jsp', 'formRourke2020p4.jsp',
  'formSatisfactionScale.jsp', 'formselfadministered.jsp', 'formSelfAssessment.jsp', 'formselfefficacy.jsp',
  'formselfmanagement.jsp', 'formtreatmentpref.jsp', 'graphHeadCirc.jsp', 'graphLengthWeight.jsp',
];

const ENCODER_FOR = {
  ATTR: 'forHtmlAttribute',
  TEXT: 'forHtmlContent',
  JS_STRING: 'forJavaScript',
  // Inside a // or /* */ comment a raw newline (or */) would end the comment; forJavaScript escapes both.
  JS_COMMENT: 'forJavaScript',
};

// What a value may already be encoded with at each place. An encoder of another place leaves characters that end the value there.
const FITTING_ENCODERS = {
  ATTR: ['forHtmlAttribute', 'forHtml', 'htmlEscape', 'forUriComponent', 'forUri'],
  ATTR_UNQUOTED: ['forHtmlUnquotedAttribute'],
  ATTR_EVENT: ['forJavaScriptAttribute'],
  TEXT: ['forHtmlContent', 'forHtml', 'forHtmlAttribute', 'htmlEscape'],
  JS_STRING: ['forJavaScript', 'forJavaScriptBlock', 'forUriComponent'],
  JS_COMMENT: ['forJavaScript'],
};

const SAFE_ENCODE_IMPORT = '<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>';

/**
 * Every JSP output expression in a page, with the HTML context it is printed in.
 * ctx is one of: TEXT, ATTR (quoted attribute value), ATTR_EVENT (quoted on* attribute), ATTR_UNQUOTED,
 * TAG_BARE (inside a tag, not in an attribute value), CUSTOM_TAG (an attribute of a JSP custom tag such as
 * carlos:encode), CUSTOM_TAG_IN_ATTR (an attribute of a custom tag that is itself inside a quoted attribute value; the
 * entry carries the tag's text as nestedText), CUSTOM_TAG_IN_TAG (the same, bare in the outer tag),
 * CUSTOM_TAG_IN_SCRIPT (the same in a script), JS_STRING (inside a <script> string literal), JS_COMMENT (inside a
 * <script> comment) or JS_CODE (inside <script>, outside a string or comment).
 */
function scanOutputs(src) {
  const outputs = [];
  let i = 0;
  let mode = 'text'; // text | tag | script
  let quote = null; // open quote inside a tag attribute or a script string
  let attr = '';
  let afterEquals = false;
  let tagName = '';
  let closingTag = false;
  let tagStart = -1;
  let scriptComment = null; // '//' or '/*' inside a script block
  /** Reads a JSP custom tag that starts at i inside another tag or a script. Returns its end, or 0 when there is none. */
  const customTag = (ctx, attribute) => {
    const name = src[i] === '<' && /^<([A-Za-z][\w.-]*:[\w.-]+)/.exec(src.slice(i, i + 64));
    if (!name) return 0;
    const found = [];
    let j = i + name[0].length;
    while (j < src.length) {
      if (src.startsWith('<%=', j)) {
        const end = src.indexOf('%>', j + 3);
        if (end < 0) { j = src.length; break; }
        const raw = src.slice(j + 3, end);
        const lead = raw.length - raw.trimStart().length;
        const expr = raw.trim();
        found.push({
          start: j, end: end + 2, exprStart: j + 3 + lead, exprEnd: j + 3 + lead + expr.length,
          expr, ctx, attr: attribute, tagName: name[1], tagStart: i, outerStart: tagStart,
        });
        j = end + 2;
        continue;
      }
      if (src.startsWith('/>', j)) { j += 2; break; }
      if (src[j] === '>') { j++; break; }
      j++;
    }
    const nestedText = src.slice(i, j);
    for (const output of found) outputs.push({ ...output, nestedText });
    return j;
  };
  while (i < src.length) {
    if (src.startsWith('<%--', i)) {
      const end = src.indexOf('--%>', i);
      i = end < 0 ? src.length : end + 4;
      continue;
    }
    if (src.startsWith('<%=', i)) {
      const end = src.indexOf('%>', i + 3);
      if (end < 0) break;
      const raw = src.slice(i + 3, end);
      const lead = raw.length - raw.trimStart().length;
      const expr = raw.trim();
      let ctx;
      if (mode === 'script') ctx = scriptComment ? 'JS_COMMENT' : quote ? 'JS_STRING' : 'JS_CODE';
      else if (mode === 'tag') {
        if (tagName.includes(':')) ctx = 'CUSTOM_TAG';
        else if (quote) ctx = /^on/i.test(attr) ? 'ATTR_EVENT' : 'ATTR';
        else ctx = afterEquals ? 'ATTR_UNQUOTED' : 'TAG_BARE';
      } else ctx = 'TEXT';
      outputs.push({
        start: i, end: end + 2, exprStart: i + 3 + lead, exprEnd: i + 3 + lead + expr.length,
        expr, ctx, attr: mode === 'tag' ? attr : '', tagName: mode === 'tag' ? tagName : '', tagStart,
      });
      // An unquoted attribute value made of the expression ends with it.
      if (mode === 'tag' && !quote && afterEquals) { afterEquals = false; attr = ''; }
      i = end + 2;
      continue;
    }
    if (src.startsWith('<%', i)) {
      const end = src.indexOf('%>', i + 2);
      i = end < 0 ? src.length : end + 2;
      continue;
    }
    const c = src[i];
    if (mode === 'script') {
      // For a browser the closing tag ends the script anywhere, also in a comment or a string.
      if (/^<\/script/i.test(src.slice(i, i + 8))) { mode = 'text'; quote = null; scriptComment = null; continue; }
      const end = customTag('CUSTOM_TAG_IN_SCRIPT', '');
      if (end) { i = end; continue; }
      if (scriptComment === '//') { if (c === '\n') scriptComment = null; i++; continue; }
      if (scriptComment === '/*') { if (src.startsWith('*/', i)) { scriptComment = null; i += 2; } else i++; continue; }
      if (quote) {
        if (c === '\\') { i += 2; continue; }
        if (c === quote || (c === '\n' && quote !== '`')) quote = null;
        i++;
        continue;
      }
      if (src.startsWith('//', i)) { scriptComment = '//'; i += 2; continue; }
      if (src.startsWith('/*', i)) { scriptComment = '/*'; i += 2; continue; }
      if (c === '"' || c === "'" || c === '`') quote = c;
      i++;
      continue;
    }
    if (mode === 'tag') {
      // A JSP custom tag inside a quoted value (value="<carlos:encode value='<%= v %>' context="htmlAttribute"/>"), or
      // bare in the tag (the state of a tick), prints its own output there: its expressions are that tag's attributes.
      const end = customTag(quote ? 'CUSTOM_TAG_IN_ATTR' : 'CUSTOM_TAG_IN_TAG', attr);
      if (end) {
        i = end;
        // An unquoted attribute value made of the custom tag ends with it.
        if (!quote && afterEquals) { afterEquals = false; attr = ''; }
        continue;
      }
      if (quote) {
        if (c === quote) { quote = null; attr = ''; afterEquals = false; }
        i++;
        continue;
      }
      if (c === '>') {
        mode = /^script$/i.test(tagName) && !closingTag && src[i - 1] !== '/' ? 'script' : 'text';
        quote = null; attr = ''; afterEquals = false;
        i++;
        continue;
      }
      if (afterEquals) {
        if (c === '"' || c === "'") { quote = c; i++; continue; }
        if (/\s/.test(c)) { i++; continue; }
        // An unquoted value runs to the next space or '>'.
        let j = i;
        while (j < src.length && !/[\s>]/.test(src[j]) && !src.startsWith('<%', j)) j++;
        if (src.startsWith('<%', j)) { i = j; continue; }
        afterEquals = false; attr = ''; i = j;
        continue;
      }
      const m = /^([^\s=>/"'<]+)\s*=\s*/.exec(src.slice(i, i + 200));
      if (m) { attr = m[1]; afterEquals = true; i += m[0].length; continue; }
      i++;
      continue;
    }
    // text
    if (c === '<') {
      if (src.startsWith('<!--', i)) { i += 4; continue; }
      const m = /^<\/?([A-Za-z][A-Za-z0-9:_.-]*)/.exec(src.slice(i, i + 64));
      if (m) {
        mode = 'tag'; tagName = m[1]; closingTag = src[i + 1] === '/'; tagStart = i;
        attr = ''; afterEquals = false; quote = null;
        i += m[0].length;
        continue;
      }
    }
    i++;
  }
  return outputs;
}

/** True when an expression reads a saved form value (the page's `props`). */
function readsSavedValue(expr) {
  return /\bprops\s*\.\s*getProperty\s*\(/.test(expr);
}

/** True when an expression is already encoded. The date boxes of the older Rourke pages do it with UtilMisc.htmlEscape. */
function isEncoded(expr) {
  return /^SafeEncode\.for[A-Za-z]+\(/.test(expr) || /\bEncode\.for[A-Za-z]+\(/.test(expr) || /^UtilMisc\.htmlEscape\(/.test(expr);
}

const ENCODER_CALL = /\b(?:SafeEncode|Encode|UtilMisc)\.(?:for[A-Za-z]+|htmlEscape)\(/;
const PARTLY = 'a part of the value is already encoded';

/** True when an expression with an encoder reads another saved value outside of the encoder's brackets. */
function hasOpenPart(expr) {
  let rest = expr;
  for (let call = ENCODER_CALL.exec(rest); call; call = ENCODER_CALL.exec(rest)) {
    let end = call.index + call[0].length;
    let quote = '';
    for (let depth = 1; depth > 0 && end < rest.length; end++) {
      const c = rest[end];
      if (quote) {
        if (c === '\\') end++;
        else if (c === quote) quote = '';
      } else if (c === '"' || c === "'") quote = c;
      else if (c === '(') depth++;
      else if (c === ')') depth--;
    }
    rest = rest.slice(0, call.index) + rest.slice(end);
  }
  return readsSavedValue(rest);
}

/** The encoder that an already encoded expression begins with, without its class. */
function encoderOf(expr) {
  return /\b(?:SafeEncode|Encode|UtilMisc)\.(\w+)\(/.exec(expr)[1];
}

/**
 * Functions of the growth charts and of the women's annual print that take saved values and give no typed text back:
 * a number, or one of two pictures of the page itself. An encoder would show the picture's tag as text.
 * Each counts only in a page that declares it exactly like this.
 */
const PAGE_FUNCTIONS = [
  { call: /^age\(props\.getProperty\("birthDate"\),\s*props\.getProperty\("\w+"\)\)$/, declared: /<%!\s*double age\(String dob, String today\) \{/, reason: 'number' },
  {
    call: /^checkMarks\(request\.getContextPath\(\), props\.getProperty\("\w+", ""\)\)$/,
    declared: /String checkMarks\(String contextPath, String val\) \{\s*String ret = "<img src='" \+ contextPath \+ "\/form\/graphics\/notChecked\.gif'>";\s*if \(val\.equalsIgnoreCase\("checked='checked'"\)\) \{\s*ret = "<img src='" \+ contextPath \+ "\/form\/graphics\/checkmark\.gif'>";\s*\}\s*return ret;\s*\}/,
    reason: 'picture',
  },
];

function pageFunction(src, expr) {
  return PAGE_FUNCTIONS.find(f => f.call.test(expr) && f.declared.test(src));
}

/** Splits "cond ? a : b" at its top-level ? and :, or returns null. */
function splitTernary(expr) {
  let depth = 0;
  let q = null;
  let qm = -1;
  for (let i = 0; i < expr.length; i++) {
    const c = expr[i];
    if (q) { if (c === '\\') { i++; continue; } if (c === q) q = null; continue; }
    if (c === '"' || c === "'") { q = c; continue; }
    if (c === '(') depth++;
    else if (c === ')') depth--;
    else if (depth === 0 && c === '?' && qm < 0) qm = i;
    else if (depth === 0 && c === ':' && qm >= 0) return [expr.slice(0, qm), expr.slice(qm + 1, i), expr.slice(i + 1)];
  }
  return null;
}

/** True for a ternary whose two branches are string literals: it prints one of two constants. */
function isConstantTernary(expr) {
  const parts = splitTernary(expr);
  if (!parts) return false;
  const literal = /^\s*"(?:[^"\\]|\\.)*"\s*$/;
  return literal.test(parts[1]) && literal.test(parts[2]);
}

/** The tag text an output sits in (from its '<' to its own '>' outside quotes), for checkbox checks. */
function tagText(src, output) {
  let q = null;
  let nested = false; // a custom tag bare inside this tag
  for (let i = output.tagStart; i < src.length; i++) {
    if (src.startsWith('<%', i)) { const end = src.indexOf('%>', i); i = end + 1; continue; }
    const c = src[i];
    if (q) { if (c === q) q = null; continue; }
    if (c === '"' || c === "'") { q = c; continue; }
    if (c === '<' && i > output.tagStart) nested = true;
    if (c === '>' && nested) { nested = false; continue; }
    if (c === '>') return src.slice(output.tagStart, i + 1);
  }
  return src.slice(output.tagStart);
}

/**
 * Classifies every saved-value output of a page.
 * Returns { encode: [...outputs needing a wrapper], unhandled: [...], kept: [...] } where each
 * kept/unhandled entry has a `reason`.
 */
function classify(src) {
  const encode = [];
  const unhandled = [];
  const kept = [];
  for (const o of scanOutputs(src)) {
    if (!readsSavedValue(o.expr)) continue;
    if (o.ctx === 'CUSTOM_TAG_IN_ATTR') {
      // The custom tag's own output lands in this attribute: it must encode for an attribute itself (the tag's
      // default HTML-content context leaves '"' as it is), and its value must not be encoded a second time.
      if (isEncoded(o.expr)) unhandled.push({ ...o, reason: `${o.tagName} encodes an already encoded value` });
      else if (/\bcontext\s*=\s*["'](htmlAttribute|uriComponent)["']/.test(o.nestedText)) {
        kept.push({ ...o, reason: 'custom tag encoding for this attribute' });
      } else unhandled.push({ ...o, reason: `${o.tagName} inside the ${o.attr || 'quoted'} attribute without an attribute context` });
      continue;
    }
    if (o.ctx === 'CUSTOM_TAG_IN_SCRIPT') {
      if (isEncoded(o.expr)) unhandled.push({ ...o, reason: `${o.tagName} encodes an already encoded value` });
      else if (/\bcontext\s*=\s*["']javaScript(Block)?["']/.test(o.nestedText)) kept.push({ ...o, reason: 'custom tag encoding for this script' });
      else unhandled.push({ ...o, reason: `${o.tagName} inside a script without a script context` });
      continue;
    }
    if (o.ctx === 'CUSTOM_TAG_IN_TAG') {
      // The state of a tick is a fixed text that the custom tag may encode once; no other value belongs there bare.
      if (isEncoded(o.expr)) unhandled.push({ ...o, reason: `${o.tagName} encodes an already encoded value` });
      else if (/\btype\s*=\s*["']?(checkbox|radio)\b/i.test(tagText(src, { tagStart: o.outerStart })) && !o.attr) kept.push({ ...o, reason: 'checkbox state' });
      else unhandled.push({ ...o, reason: `${o.tagName} bare inside a tag that is not a checkbox or radio` });
      continue;
    }
    if (o.ctx === 'CUSTOM_TAG') {
      if (isEncoded(o.expr)) unhandled.push({ ...o, reason: 'a custom tag encodes an already encoded value' });
      else kept.push({ ...o, reason: 'custom tag attribute' });
      continue;
    }
    if (isEncoded(o.expr)) {
      if (hasOpenPart(o.expr)) { unhandled.push({ ...o, reason: PARTLY }); continue; }
      const fits = FITTING_ENCODERS[o.ctx]?.includes(encoderOf(o.expr));
      (fits ? kept : unhandled).push({ ...o, reason: fits ? 'encoded' : `${encoderOf(o.expr)} does not fit ${o.ctx}` });
      continue;
    }
    if (isConstantTernary(o.expr)) { kept.push({ ...o, reason: 'constant' }); continue; }
    const own = pageFunction(src, o.expr);
    if (own) { kept.push({ ...o, reason: own.reason }); continue; }
    if (ENCODER_CALL.test(o.expr)) { unhandled.push({ ...o, reason: PARTLY }); continue; }
    if (o.ctx === 'TAG_BARE') {
      if (/\btype\s*=\s*["']?(checkbox|radio)\b/i.test(tagText(src, o))) kept.push({ ...o, reason: 'checkbox state' });
      else unhandled.push({ ...o, reason: 'bare value inside a tag that is not a checkbox or radio' });
      continue;
    }
    if (ENCODER_FOR[o.ctx]) encode.push({ ...o, encoder: ENCODER_FOR[o.ctx] });
    else unhandled.push({ ...o, reason: `saved value printed in ${o.ctx}` });
  }
  return { encode, unhandled, kept };
}

/** Adds the SafeEncode import after the page's last page import (or its first directive). */
function ensureImport(src) {
  if (/import\s*=\s*"[^"]*\bio\.github\.carlos_emr\.carlos\.utility\.SafeEncode\b/.test(src)) return src;
  const imports = [...src.matchAll(/<%@\s*page\s+import\s*=[^%]*%>[ \t]*\r?\n?/g)];
  const anchor = imports.length ? imports[imports.length - 1] : /<%@[^%]*%>[ \t]*\r?\n?/.exec(src);
  if (!anchor) return SAFE_ENCODE_IMPORT + '\n' + src;
  const at = anchor.index + anchor[0].length;
  const nl = anchor[0].endsWith('\n') ? '' : '\n';
  return src.slice(0, at) + nl + SAFE_ENCODE_IMPORT + '\n' + src.slice(at);
}

/** Rewrites a page so every saved value is encoded for its context. Idempotent. */
function rewrite(src) {
  const { encode } = classify(src);
  if (!encode.length) return { src, changed: 0 };
  let out = '';
  let last = 0;
  for (const o of encode) {
    out += src.slice(last, o.exprStart) + `SafeEncode.${o.encoder}(${o.expr})`;
    last = o.exprEnd;
  }
  out += src.slice(last);
  return { src: ensureImport(out), changed: encode.length };
}

function lineOf(src, index) {
  return src.slice(0, index).split('\n').length;
}

module.exports = {
  BC_LEGACY_FORM_PAGES, FORM_DIR, REMAINING_FORM_PAGES, ROURKE_FORM_PAGES, SAFE_ENCODE_IMPORT,
  classify, ensureImport, isConstantTernary, lineOf, rewrite, scanOutputs,
};
