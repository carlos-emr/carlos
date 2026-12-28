/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/*
 * What a form that brings its own Prototype.js 1.5 or 1.6 changes for every script on its page, written for the
 * tests from the behaviour alone:
 * - Array.from takes one argument, and copies only what has a toArray() or a length;
 * - filter, find and some work on arrays only, because they walk them with an each() of the library's own;
 * - an array has a toJSON() that returns text, so JSON.stringify writes every array as a string;
 * - in 1.6, Element is a function of the library's own that makes elements. In 1.6.0.1 and 1.6.0.2 it keeps nothing of
 *   the browser's prototype, so Element.prototype has no matches() and no element is an instance of Element.
 */
Element = function (tagName) {
  return document.createElement(tagName);
};
Array.from = function (source) {
  if (!source) return [];
  if (source.toArray) return source.toArray();
  var copy = [];
  for (var i = 0; i < source.length; i++) copy.push(source[i]);
  return copy;
};
Array.prototype.each = function (visit) {
  for (var i = 0; i < this.length; i++) visit(this[i], i);
};
Array.prototype.filter = function (accepts) {
  var kept = [];
  this.each(function (item, i) { if (accepts(item, i)) kept.push(item); });
  return kept;
};
Array.prototype.find = function (accepts) {
  var found = [];
  this.each(function (item, i) { if (found.length === 0 && accepts(item, i)) found.push(item); });
  return found[0];
};
Array.prototype.some = function (accepts) {
  var any = false;
  this.each(function (item, i) { if (accepts(item, i)) any = true; });
  return any;
};
Array.prototype.toJSON = function () {
  var texts = [];
  this.each(function (item) { texts.push(JSON.stringify(item)); });
  return '[' + texts.join(', ') + ']';
};
