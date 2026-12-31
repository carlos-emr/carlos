#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/**
 * Does the mechanical part of finishing a page, see docs/architecture/pages.md. What it does not recognise it leaves as
 * it is, so the page shows the same afterwards; what is left is named at the end.
 *
 *   node scripts/finish-page.js src/main/webapp/WEB-INF/jsp/lab/reviews.jsp [options]
 *
 *   (always)               the path of the application is written with EL; scripts and style sheets are linked with
 *                          <carlos:script> and <carlos:stylesheet>
 *   --mark "_lab r"        the page has a handler of its own with this @RequiresPrivilege: removes the block at the top
 *                          that asks for the same right
 *   --values props         a page of a medical form: props.getProperty("x", "") becomes ${page.values.x}
 *   --move js/lab/reviews.js   moves the first script block without values of the server into this new file
 *   --look                 attributes and elements for the look, such as align and <center>, become classes of
 *                          css/carlosPage.css and styles
 *   --dry-run              changes nothing
 */
const fs = require('node:fs');
const path = require('node:path');
const {look} = require('./lib/page-look');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const RESERVED = new Set(['and', 'or', 'not', 'eq', 'ne', 'lt', 'gt', 'le', 'ge', 'true', 'false', 'null', 'instanceof', 'empty', 'div', 'mod']);
const CONTEXT = String.raw`<%=\s*request\.getContextPath\(\)\s*%>`;
/** Some pages name the class with its package. */
const ENCODER = String.raw`(?:io\.github\.carlos_emr\.carlos\.utility\.)?SafeEncode`;
const TAGLIB = '<%@ taglib uri="carlos" prefix="carlos" %>';

/** Replaces matches outside JSP comments. A match behind \ or $ would change its meaning as EL, so it stays. */
function replaceIn(source, pattern, replacement) {
  const comments = [...source.matchAll(/<%--[\s\S]*?--%>/g)].map((c) => [c.index, c.index + c[0].length]);
  return source.replace(pattern, (...found) => {
    const offset = found.findLast((part) => typeof part === 'number');
    if (comments.some(([from, to]) => offset >= from && offset < to) || /[\\$]/.test(source[offset - 1] ?? '')) return found[0];
    return replacement(found, offset) ?? found[0];
  });
}

/** Makes sure that the carlos tags are declared before the first use. */
function withTaglib(source) {
  const code = source.replace(/<%--[\s\S]*?--%>/g, (comment) => ' '.repeat(comment.length));
  const use = code.search(/<carlos:|\$\{[^}]*carlos:/);
  const declared = code.search(/<%@\s*taglib\s+(?=[^%]*uri="carlos")[^%]*prefix="carlos"/);
  if (use < 0 || (declared >= 0 && declared < use)) return source;
  const notice = /^\s*(?:<%--[\s\S]*?--%>\s*?\n)*/.exec(source)[0].length;
  return source.slice(0, notice) + TAGLIB + '\n' + source.slice(notice);
}

function contextPath(source) {
  // A path behind it, such as + "/", has no character that an encoder would change.
  const path = String.raw`request\.getContextPath\(\)(?:\s*\+\s*"([\w./-]*)")?`;
  const plain = replaceIn(source, new RegExp(String.raw`<%=\s*${path}\s*%>`, 'g'), ([, rest]) => `\${pageContext.request.contextPath}${rest ?? ''}`);
  const encoded = String.raw`<%=\s*${ENCODER}\.(forHtmlAttribute|forHtmlContent)\(${path}\)\s*%>`;
  const script = String.raw`<%=\s*${ENCODER}\.(forJavaScript|forJavaScriptBlock)\(request\.getContextPath\(\)\)\s*%>`;
  return withTaglib(replaceIn(replaceIn(plain, new RegExp(encoded, 'g'), written), new RegExp(script, 'g'), written));

  function written([, encoder, rest]) {
    return `\${carlos:${encoder}(pageContext.request.contextPath)}${typeof rest === 'string' ? rest : ''}`;
  }
}

/** The ways to write the path of the application before the path of a file. */
function contextPrefixes(source) {
  const known = [CONTEXT, String.raw`<%=\s*${ENCODER}\.forHtmlAttribute\(request\.getContextPath\(\)\)\s*%>`,
    ...['pageContext.request.contextPath', 'pageContext.servletContext.contextPath'].flatMap(el)];
  for (const [, tag] of source.matchAll(/(<c:set\b[^>]*>)/g)) {
    const name = /\bvar="(\w+)"/.exec(tag);
    if (name && /\bvalue="\$\{\s*(?:carlos:forHtmlAttribute\()?pageContext\.(?:request|servletContext)\.contextPath\)?\s*\}"/.test(tag)) known.push(...el(name[1]));
  }
  return known.join('|');

  function el(name) {
    const text = name.replaceAll('.', '\\.');
    return [String.raw`\$\{\s*${text}\s*\}`, String.raw`\$\{\s*carlos:forHtmlAttribute\(${text}\)\s*\}`];
  }
}

function attributesOf(text) {
  const all = new Map();
  const pattern = /\s*([\w-]+)(?:\s*=\s*("[^"]*"|'[^']*'))?/y;
  let end = 0;
  for (let found; (found = pattern.exec(text)); end = pattern.lastIndex) {
    if (all.has(found[1].toLowerCase())) return null;
    all.set(found[1].toLowerCase(), found[2] ? found[2].slice(1, -1) : null);
  }
  return /^\s*\/?\s*$/.test(text.slice(end)) ? all : null;
}

/** Links to files of the application, whatever way they are written in now. */
function links(source, exists = (file) => fs.existsSync(path.join(WEBAPP, file))) {
  const address = new RegExp(String.raw`^(?:(?:${contextPrefixes(source)})(/[\w./-]+)|<c:url value=(["'])(/[\w./-]+)\2\s*/>)(\?v=(?:[\w.-]+|\$\{[^}]*assetVersion\s*(?:\(\))?\s*\)?\s*\}|<%=[^%]*%>))?$`);
  const file = (value) => {
    const found = address.exec(value ?? '');
    const name = found && (found[1] ?? found[3]);
    return name && exists(name) ? name : null;
  };
  const written = (tag, main, value, attributes) => {
    const others = [...attributes].map(([name, text]) => ` ${name}="${text ?? name}"`);
    return others.some((other) => other.includes('<%') || other.slice(other.indexOf('"') + 1, -1).includes('"')) ? undefined
      : `<carlos:${tag} ${main}="${value}"${others.join('')}/>`;
  };
  const value = String.raw`(?:"(?:<[^>]*>|[^"])*"|'(?:<[^>]*>|[^'])*'|[^>"'])*`;
  // The calendar has its texts in a file for each language, and the bundles name that file.
  const calendar = new RegExp(String.raw`<script\b[^>]*?\bsrc=(["'])(?:${contextPrefixes(source)})(/share/calendar/lang/)<fmt:message key=["']([\w.]+)["']\s*/>\1\s*>\s*</script>`, 'g');
  let changed = replaceIn(source, calendar, ([, , folder, key]) =>
    `<fmt:message key="${key}" var="calendarTexts"/><carlos:script src="${folder}\${calendarTexts}"/>`);
  changed = replaceIn(changed, new RegExp(String.raw`<script\b(${value})>\s*</script>`, 'gi'), ([, text]) => {
    const attributes = attributesOf(expressionsAside(text));
    if (!attributes) return undefined;
    restore(attributes, text);
    const src = file(attributes.get('src'));
    if (!src?.endsWith('.js') || !/^(?:|text\/javascript|application\/javascript)$/i.test(attributes.get('type') ?? '')) return undefined;
    ['src', 'type', 'language', 'integrity', 'crossorigin', 'charset'].forEach((name) => attributes.delete(name));
    return written('script', 'src', src, attributes);
  });
  changed = replaceIn(changed, new RegExp(String.raw`<link\b(${value})>`, 'gi'), ([, text]) => {
    const attributes = attributesOf(expressionsAside(text));
    if (!attributes) return undefined;
    restore(attributes, text);
    const href = file(attributes.get('href'));
    if (!href?.endsWith('.css') || attributes.get('rel')?.toLowerCase() !== 'stylesheet') return undefined;
    if ((attributes.get('media') ?? 'all').toLowerCase() === 'all') attributes.delete('media');
    ['href', 'rel', 'type', 'integrity', 'crossorigin'].forEach((name) => attributes.delete(name));
    return written('stylesheet', 'href', href, attributes);
  });
  return withTaglib(changed);
}

/** Quotes inside <%= %> and <c:url/> would end an attribute too early: they are numbered while attributes are read. */
function expressionsAside(text) {
  let number = 0;
  return text.replace(/<%=[\s\S]*?%>|<c:url[^>]*\/>/g, () => `\u0001${number++}\u0002`);
}
function restore(attributes, text) {
  const expressions = text.match(/<%=[\s\S]*?%>|<c:url[^>]*\/>/g) ?? [];
  for (const [name, value] of attributes) {
    if (value !== null) attributes.set(name, value.replace(/\u0001(\d+)\u0002/g, (all, number) => expressions[number]));
  }
}

/** Removes the question for a right that the handler has asked already. */
function rightsBlock(source, mark) {
  const [objects, level = 'r'] = mark.trim().split(/\s+/);
  const block = new RegExp([
    /<%\s*(String roleName2?\$\s*=\s*(?:\(String\)\s*)?session\.getAttribute\("userrole"\)\s*\+\s*","\s*\+\s*(?:\(String\)\s*)?session\.getAttribute\("user"\);)/,
    /\s*boolean authed\s*=\s*true;\s*%>\s*/,
    /<security:oscarSec\s+roleName="<%=\s*roleName2?\$\s*%>"\s+objectName="([\w.,]+)"\s+rights="(\w)"\s+reverse="<%=\s*true\s*%>"\s*>\s*/,
    /<%\s*authed\s*=\s*false;\s*%>\s*<%\s*response\.sendRedirect\(request\.getContextPath\(\)\s*\+\s*"\/securityError[^"]*"\);\s*%>\s*<\/security:oscarSec>\s*/,
    /<%\s*if\s*\(!authed\)\s*\{\s*return;\s*\}\s*(%>\s*)?/,
  ].map((part) => part.source).join(''));
  const found = block.exec(source);
  if (!found) throw new Error('No block at the top of the page that asks for a right in the usual way');
  const [, roles, asked, right, end] = found;
  const wanted = new Set(asked.split(','));
  if (right !== level || !objects.split(',').every((object) => wanted.has(object))) {
    throw new Error(`The page asks for "${asked} ${right}", the handler for "${objects} ${level}": change the mark first`);
  }
  const [before, after] = [source.slice(0, found.index), source.slice(found.index + found[0].length)];
  const others = (before + after).replace(/<%--[\s\S]*?--%>/g, '');
  if (/\bauthed\b/.test(others)) throw new Error('The page uses authed once more');
  // The roles stay for other questions of the page, and the last scriptlet can go on with other statements.
  const kept = /roleName2?\$/.test(others) ? roles : '';
  if (end === undefined) return `${before}<%\n${kept && kept + '\n'}${after}`;
  return before + (kept && `<%\n    ${kept}\n%>\n`) + after;
}

/** Where a place of the page is: in the text, in a tag, or in a quoted attribute. The JSP parts do not count as text. */
function placeOf(masked, offset) {
  const start = masked.lastIndexOf('<', offset - 1);
  if (start < 0 || masked.lastIndexOf('>', offset - 1) > start || !/^<[a-z]/i.test(masked.slice(start, start + 2))) return {};
  let quote = '';
  let before = '';
  for (let at = start; at < offset; at++) {
    if (quote ? masked[at] === quote : /["']/.test(masked[at])) {
      quote = quote ? '' : masked[at];
      before = masked.slice(start, at);
    }
  }
  const end = masked.indexOf('>', offset);
  // `before` ends with the name of the attribute and its equals sign.
  return {tag: masked.slice(start, end < 0 ? undefined : end + 1), quote, before};
}

/** The stored values of a medical form. */
function formValues(source, variable) {
  const masked = source.replace(/<%[\s\S]*?%>/g, (part) => ' '.repeat(part.length));
  const get = String.raw`\(?${variable}\.getProperty\("\w+",\s*"[^"\\]*"\)\)?`;
  const kinds = [
    [String.raw`${ENCODER}\.(forHtmlAttribute|forHtmlContent|forHtml|forJavaScript)\(${get}\)`, encoded],
    [String.raw`UtilMisc\.(htmlEscape)\(${get}\)`, encoded],
    [String.raw`"checked='checked'"\.equals\(${get}\)\s*\?\s*"checked=(?:'checked'|\\"checked\\")"\s*:\s*""`, checked],
    [String.raw`${get}\.(equals|equalsIgnoreCase)\("([^"\\']*)"\)\s*\?\s*"([^"\\<&]*)"\s*:\s*"([^"\\'<&]*)"`, chosen],
    [get, plain],
  ].map(([pattern, convert]) => [new RegExp(`^${pattern}$`), convert]);

  const rest = replaceIn(source, /<%=([\s\S]*?)%>/g, ([, text], offset) => {
    const place = placeOf(masked, offset);
    if (/^<\w+:/.test(place.tag ?? '')) return undefined;
    for (const [pattern, convert] of kinds) {
      const found = pattern.exec(text.trim());
      if (!found) continue;
      const [name, otherwise] = namesIn(text);
      const reference = referenceTo(name, otherwise);
      return reference && convert({reference, name, otherwise, place}, ...found.slice(1));
    }
    return undefined;
  });
  return withTaglib(replaceIn(rest, new RegExp(String.raw`(<carlos:encode value=)'<%=\s*(${get})\s*%>'`, 'g'), ([, tag, text]) => {
    const reference = referenceTo(...namesIn(text));
    return reference && `${tag}"\${${reference}}"`;
  }));

  function namesIn(text) {
    return /getProperty\("(\w+)",\s*"([^"\\]*)"\)/.exec(text).slice(1);
  }
  function referenceTo(name, otherwise) {
    if (otherwise) return /^[\w ./-]+$/.test(otherwise) ? `page.values.getOrDefault('${name}', '${otherwise}')` : undefined;
    return /^[A-Za-z_]\w*$/.test(name) && !RESERVED.has(name) ? `page.values.${name}` : `page.values['${name}']`;
  }
  function encoded({reference}, encoder) {
    if (encoder === 'forHtmlContent') return `<carlos:encode value="\${${reference}}"/>`;
    return `\${carlos:${encoder === 'htmlEscape' ? 'forHtml' : encoder}(${reference})}`;
  }
  function checked({name, place}) {
    return place.tag && !place.quote ? `\${page.checked('${name}')}` : undefined;
  }
  function chosen({reference, place}, method, wanted, then, other) {
    const flag = /^(checked|selected|disabled)(?:=(['"]?)\1\2)?$/i.exec(then);
    const text = flag && place.tag && !place.quote && !other ? flag[1].toLowerCase() : then;
    if (text.includes("'")) return undefined;
    const same = wanted === '' ? `empty ${reference}`
      : method === 'equals' ? `${reference} == '${wanted}'` : `${reference}.equalsIgnoreCase('${wanted}')`;
    return `\${${same} ? '${text}' : '${other}'}`;
  }
  /** Written without an encoder: the state of a box, or a value in quotes. Anything else is for a person to decide. */
  function plain({reference, name, otherwise, place}) {
    if (place.quote) {
      return /\s(?:value|title|alt|placeholder)\s*=\s*$/i.test(place.before) ? `\${carlos:forHtmlAttribute(${reference})}` : undefined;
    }
    const box = /^<input\b/i.test(place.tag ?? '') && /\btype\s*=\s*["']?(?:checkbox|radio)\b/i.test(place.tag)
      && new RegExp(String.raw`\bname\s*=\s*["']${name}["']`).test(place.tag);
    return box && !otherwise ? `\${page.checked('${name}')}` : undefined;
  }
}

/** The place after the ">" of the tag whose name ends at `from`, past values of the server and texts in quotes; -1 without one. */
function endOfTag(source, from) {
  let at = from;
  while (at < source.length && source[at] !== '>') {
    const inQuotes = source[at] === '"' || source[at] === "'";
    const closing = source.startsWith('<%', at) ? '%>' : source[at];
    if (closing === '%>' || inQuotes) {
      at = source.indexOf(closing, at + closing.length);
      if (at < 0) return -1;
    }
    at += closing.length;
  }
  return at < source.length ? at + 1 : -1;
}

/** The script blocks of a page; `text` is what is between the tags. */
function blocks(source) {
  const comments = [...source.matchAll(/<%--[\s\S]*?--%>/g)].map((c) => [c.index, c.index + c[0].length]);
  const found = [];
  let after = 0;
  for (const {index, 0: name} of source.matchAll(/<script\b/gi)) {
    const start = index < after ? -1 : endOfTag(source, index + name.length);
    const length = start < 0 ? -1 : source.slice(start).search(/<\/script[^>]*>/i);
    if (length < 0) continue;
    after = source.indexOf('>', start + length) + 1;
    found.push({index, length: after - index, attributes: source.slice(index + name.length, start - 1), text: source.slice(start, start + length)});
  }
  return found
    .filter((block) => !comments.some(([from, to]) => block.index >= from && block.index < to))
    .filter((block) => block.text.trim());
}

/** Whether a block can be a file as it is: nothing of the server in it, and nothing that depends on its place. */
function isMovable({attributes, text}) {
  return /^\s*(?:type\s*=\s*["'](?:text|application)\/javascript["']|language\s*=\s*["']javascript["']|\s)*$/i.test(attributes)
    && !/<%|\$\{|#\{|\\\$|\\#|<\\%|%\\>|<\/?[a-z]\w*:[a-z]|document\.currentScript/i.test(text);
}

/** A comment, or a text in quotes. */
const COMMENT_OR_TEXT = /\/\*[\s\S]*?\*\/|\/\/[^\n]*|(["'])(?:\\[\s\S]|(?!\1)[^\\\n])*\1|`(?:\\[\s\S]|[^\\`])*`/g;

/**
 * Moves the first block without values of the server into a file that is linked at the same place without defer, so it
 * runs at the same moment and its functions keep their global names.
 */
function moveScript(source, file) {
  const block = blocks(source).find(isMovable);
  if (!block) throw new Error('No script block without values of the server');
  const notice = [...source.matchAll(/<%--([\s\S]*?)--%>/g)].map((comment) => comment[1]).find((comment) => /Copyright/.test(comment));
  const text = block.text.replace(/^\s*<!--[^\n]*\n/, '').replace(/\n[ \t]*(?:\/\/\s*)?-->\s*$/, '\n').replace(/^\s*\n|\s+$/g, '');
  if ((text.match(COMMENT_OR_TEXT) ?? []).some((part) => !part.startsWith('/') && part.includes('\n'))) {
    throw new Error('A text in the script block runs over several lines, and its spaces belong to it: move the block by hand');
  }
  const indent = Math.min(...text.split('\n').filter((line) => line.trim()).map((line) => /^[ \t]*/.exec(line)[0].length));
  const script = (notice ? `/*${notice.replaceAll('*/', '* /').trimEnd()}\n */\n` : '')
    + text.split('\n').map((line) => line.slice(indent).trimEnd()).join('\n') + '\n';
  const page = source.slice(0, block.index) + `<carlos:script src="/${file}"/>` + source.slice(block.index + block.length);
  return {page: withTaglib(page), script};
}

const LOOK_LINK = /["']\/css\/carlosPage\.css["']/;

/** The page with classes and styles for its look, and with the file that has the classes before its own style sheets. */
function withLook(source) {
  const {page} = look(source);
  if (page === source || LOOK_LINK.test(page)) return page;
  const first = /[ \t]*(?:<carlos:stylesheet\b|<link\b[^>]*\brel\s*=\s*["']?stylesheet\b|<style\b|<\/head>)/i.exec(page);
  // A part of a page has no head: the page around it links the file.
  if (!first) return page;
  const indent = /^[ \t]*/.exec(first[0])[0];
  return withTaglib(page.slice(0, first.index) + `${indent}<carlos:stylesheet href="/css/carlosPage.css"/>\n` + page.slice(first.index));
}

/** What a person still has to do. */
function remaining(source) {
  const text = source.replace(/<%--[\s\S]*?--%>/g, '');
  const count = (pattern) => (text.match(pattern) ?? []).length;
  return {
    java: count(/<%(?![@-])/g), rights: count(/<security:oscarSec\b/g), blocks: blocks(source).length,
    handlers: count(/\son[a-z]+\s*=\s*["']/gi), addresses: count(/["']\s*javascript:/gi), links: count(/<script\b[^>]*\bsrc\b/gi),
    look: look(source).old,
  };
}

function main(args) {
  const options = {};
  const files = [];
  while (args.length) {
    const argument = args.shift();
    if (argument === '--dry-run') options.dryRun = true;
    else if (argument === '--look') options.look = true;
    else if (['--mark', '--values', '--move'].includes(argument)) options[argument.slice(2)] = args.shift();
    else files.push(argument);
  }
  if (files.length !== 1 || Object.values(options).includes(undefined) || files[0].startsWith('-')) {
    throw new Error('Usage: finish-page.js <page> [--mark "_object r"] [--values props] [--move js/x.js] [--look] [--dry-run]');
  }
  const [file] = files;
  const old = fs.readFileSync(file, 'utf8');
  if (/isELIgnored\s*=\s*"true"/.test(old)) throw new Error('This page has EL switched off');
  let page = old;
  if (options.mark) page = rightsBlock(page, options.mark);
  page = links(contextPath(page));
  if (options.values) page = formValues(page, options.values);
  const before = page;
  if (options.look) page = withLook(page);
  const isPart = page !== before && !LOOK_LINK.test(page);
  if (options.move) {
    const target = path.join(WEBAPP, options.move);
    if (fs.existsSync(target)) throw new Error(`${options.move} is there already`);
    const moved = moveScript(page, options.move);
    page = moved.page;
    if (!options.dryRun) {
      fs.mkdirSync(path.dirname(target), {recursive: true});
      fs.writeFileSync(target, moved.script);
    }
  }
  if (!options.dryRun && page !== old) fs.writeFileSync(file, page);
  const [first, last] = [remaining(old), remaining(page)];
  console.log(Object.keys(first).map((kind) => `${kind} ${first[kind]} -> ${last[kind]}`).join(', '));
  if (isPart) console.log('The pages around this part must link /css/carlosPage.css');
}

module.exports = {contextPath, links, rightsBlock, formValues, moveScript, withLook, remaining};

if (require.main === module) {
  try {
    main(process.argv.slice(2));
  } catch (failure) {
    console.error(failure.message);
    process.exitCode = 1;
  }
}
