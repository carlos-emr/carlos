// Throwaway spike of the on-blur browser normaliser. No library. It mirrors the server's reader for North
// American numbers, tries one text-only fix at a time on the original (as the server does), and leaves
// anything that starts with +, 011 or 00 (other than +1) for the server.
'use strict';
const WORDS = new Set(["n/a","na","none","nil","unknown","-","--","."]);
const PHRASES = new Set(["no phone","not applicable","not available"]);
const TOLL_FREE = "800|833|844|855|866|877|888";
const LABELS = /cell|home|work|fax|office|mobile|pager|page|main|desk|phone|tel|ext|loc|local|poste|res|bus|mom|dad/i;
const KEYPAD = {A:2,B:2,C:2,D:3,E:3,F:3,G:4,H:4,I:4,J:5,K:5,L:5,M:6,N:6,O:6,P:7,Q:7,R:7,S:7,T:8,U:8,V:8,W:9,X:9,Y:9,Z:9};
function fold(raw) {
  let s = String(raw == null ? "" : raw);
  s = s.replace(/[！-～]/g, c => String.fromCharCode(c.charCodeAt(0) - 0xFEE0));
  s = s.replace(/[‐-―−]/g, "-").replace(/[   -   　]/g, " ");
  s = s.replace(/[​-‏‪-‮⁠﻿]/g, "");
  return s.replace(/\s+/g, " ").trim();
}
const RE_EXT = /\s*(?:;ext=|[,;]?\s*(?<![A-Za-z])(?:extension|extn|ext|xtn|xt|poste|x|#)\s*[.:]?\s*)([0-9]{1,10})?\s*$/i;
const looksLikeNumber = d => /^(?:[2-9][0-9]{6}|[2-9][0-9]{2}[2-9][0-9]{6})$/.test(d);
// The reader: {state: empty|ok|server|refused, body, ext, reason}
function read(raw, kind) {
  let s = fold(raw), ext = "";
  if (s === "") return {state: "empty"};
  s = s.replace(/^tel:/i, "");
  if (WORDS.has(s.toLowerCase()) || (/^(?:\([2-9][0-9]{2}\)\s*-?|[2-9][0-9]{2}\s*-)$/.test(s) && !/[0-9]11/.test(s))) return {state: "empty"};
  const m = s.match(RE_EXT);
  if (m && m.index > 0) {
    ext = m[1] || ""; s = s.slice(0, m.index).trimEnd();
    if (ext && kind === "fax") return {state: "refused", reason: "fax-with-extension"};
    if (ext && looksLikeNumber(ext)) return {state: "refused", reason: "two-numbers"};
  }
  if (/[^0-9 +\-.()\/]/.test(s)) return {state: "refused", reason: /[A-Za-z]/.test(s) ? "text-beside-number" : "character-not-allowed"};
  if (!/[0-9]/.test(s)) return {state: "refused", reason: "not-a-number"};
  if (s.indexOf("+", 1) > 0) return {state: "refused", reason: "not-a-number"};
  if (/^(\+(?!1)|011|00)/.test(s)) return {state: "server"};
  const d = s.replace(/[^0-9]/g, "");
  if (/^(?:\+?1[ \-.]?)?310[ \-.]?[0-9]{4}$/.test(s)) return {state: "ok", body: "310-" + d.slice(-4), ext};
  let nsn, lead = 0;
  if (d.length === 11 && d[0] === "1") { nsn = d.slice(1); lead = 1; }
  else if (d.length === 10 && !s.startsWith("+")) nsn = d;
  else if (d.length === 7 && /^[2-9][0-9]{2}[ \-.]?[0-9]{4}$/.test(s)) return {state: "refused", reason: "no-area-code"};
  else return {state: "refused", reason: d.length < 10 ? "too-few-digits" : "too-many-digits"};
  if (!/^[2-9][0-9]{2}[2-9][0-9]{6}$/.test(nsn)) return {state: "refused", reason: "not-a-north-american-number"};
  let pos = 0; const runs = s.match(/[0-9]+/g);
  for (let i = 0; i < runs.length - 1; i++) { pos += runs[i].length; if (![0, 3, 6].includes(pos - lead)) return {state: "refused", reason: "digits-grouped-oddly"}; }
  return {state: "ok", body: nsn.slice(0, 3) + "-" + nsn.slice(3, 6) + "-" + nsn.slice(6), ext};
}
const digits = s => s.replace(/[^0-9]/g, "");
// One fix at a time, each on the original, in the server's order. Text-only fixes: F, G, A, B, C, I, J.
function candidates(raw, kind) {
  const s = fold(raw), out = [];
  if (/^[0xX \-.()]+$/.test(s) && /[0xX]/.test(s) && !/[1-9]/.test(s)) out.push(["F", null]);
  const g = s.match(kind === "fax" ? /^(?:f|fax)\s*[:.]\s*(?=[+(0-9])/i : /^(?:t|tel|telephone|ph|phone|p)\s*[:.]\s*(?=[+(0-9])/i);
  if (g) out.push(["G", s.slice(g[0].length), true]);
  if (/[0-9 ][=_`][0-9 ]/.test(s)) {
    out.push(["A", s.replace(/(?<=[0-9 ])[=_`](?=[0-9 ])/g, "-"), true]);
    out.push(["A", s.replace(/(?<=[0-9])[=_`](?=[0-9])/g, ""), true]);
  }
  let b = s.replace(/\(\s*((?:ext|x)\s*\.?\s*#?\s*[0-9]{1,10})\s*\)\s*$/i, " $1");
  b = b.replace(/\s*,?\s*(?<![a-z])(?:ex|loc|local)\s*[.:]?\s*#?\s*([0-9]{1,10})\s*$/i, " ext $1");
  b = b.replace(/(?<![a-z])(ext|x)\s*\.?\s*#\s*([0-9]{1,10})\s*$/i, "$1 $2");
  if (b !== s) out.push(["B", b, true]);
  const c = s.match(/^(\+?1[ \-.]?)?(\(?[2-9][0-9]{2}\)?[ \-.]?[2-9][0-9]{2}[ \-.][0-9]{4})\s*[-,; ]\s*([0-9]{2,6})$/);
  if (c) out.push(["C", (c[1] || "") + c[2] + " ext " + c[3], true]);
  const v = s.match(new RegExp("^(\\+?1[ \\-.]?)?\\(?(" + TOLL_FREE + ")\\)?[ \\-.]?((?:[0-9A-Za-z][ \\-.]?){6}[0-9A-Za-z])(\\s*(?:ext|x)\\.?\\s*[0-9]{1,10})?$", "i"));
  if (v && /[A-Za-z]/.test(v[3]) && kind !== "fax") {
    const letters = v[3].replace(/[^A-Za-z]/g, ""), words = v[3].match(/[A-Za-z]+/g) || [];
    if (!LABELS.test(letters) && !words.some(w => LABELS.test(w)))
      out.push(["I", (v[1] || "") + v[2] + "-" + v[3].replace(/[A-Za-z]/g, ch => KEYPAD[ch.toUpperCase()]).replace(/[^0-9]/g, "") + (v[4] || ""), false]);
  }
  const j = s.match(/^(\+?1[ \-.]?)?([2-9][0-9]{2}[2-9][0-9]{6})\s*[-,; ]\s*([0-9]{2,6})$/);
  if (j) out.push(["J", (j[1] || "") + j[2] + " ext " + j[3], true]);
  return out;
}
// normalize(raw, kind, hasExtBox) -> {state: empty|ok|server|flag, value, ext, preferred, fix, reason}
function normalize(raw, kind, hasExtBox) {
  let s = fold(raw), preferred = false;
  if (kind === "patient") {
    const stars = (s.match(/\*/g) || []).length;
    if (stars === 1 && (s.startsWith("*") || s.endsWith("*"))) { preferred = true; s = (s.startsWith("*") ? s.slice(1) : s.slice(0, -1)).trim(); if (s === "") return {state: "flag", reason: "mark-without-number"}; }
    else if (stars) return {state: "flag", reason: "character-not-allowed"};
  }
  const k = kind === "fax" ? "fax" : "phone";
  if (PHRASES.has(s.toLowerCase())) return {state: "empty", value: ""};
  let r = read(s, k), fix = "";
  if (r.state === "refused") {
    for (const [name, fixed, sameDigits] of candidates(s, k)) {
      if (fixed === null) return {state: "empty", value: "", fix: name};
      if (k === "fax" && (name === "C" || name === "J")) { const t = read(fixed, "phone"); if (t.state === "ok") return {state: "flag", reason: "fax-with-extension", value: t.body, ext: t.ext}; continue; }
      const t = read(fixed, k);
      if (t.state === "ok" && (!sameDigits || digits(fixed) === digits(s))) { r = t; fix = name; break; }
    }
  }
  if (r.state === "empty") return {state: "empty", value: ""};
  if (r.state === "server") return {state: "server"};
  if (r.state === "refused") return {state: "flag", reason: r.reason};
  if (r.ext && hasExtBox) return {state: "ok", value: r.body, ext: r.ext, preferred, fix};
  return {state: "ok", value: r.body + (r.ext ? " ext. " + r.ext : ""), ext: "", preferred, fix};
}
if (typeof module !== "undefined") module.exports = {normalize, fold, read};
if (require.main === module) {
  const lines = require("fs").readFileSync(0, "utf8").split("\n").filter(Boolean);
  for (const l of lines) { const [kind, raw] = JSON.parse(l); process.stdout.write(JSON.stringify(normalize(raw, kind, false)) + "\n"); }
}
