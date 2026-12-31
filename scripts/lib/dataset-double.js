/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/**
 * Gives a test double of an element the `dataset` that a browser derives from its `data-` attributes. Reads and
 * writes go through the getAttribute, setAttribute and removeAttribute of the double, so that a test goes on
 * checking the attributes. A double without attributes keeps its values in the dataset itself.
 */
function withDataset(element) {
  const values = {};
  const attribute = name => 'data-' + String(name).replace(/[A-Z]/g, letter => '-' + letter.toLowerCase());
  Object.defineProperty(element, 'dataset', {configurable: true, enumerable: false, value: new Proxy(values, {
    get: (target, name) => element.getAttribute
      ? element.getAttribute(attribute(name)) ?? undefined
      : element.attributes?.[attribute(name)] ?? target[name],
    set: (target, name, value) => {
      if (element.setAttribute) element.setAttribute(attribute(name), String(value));
      else target[name] = String(value);
      return true;
    },
    deleteProperty: (target, name) => {
      if (element.removeAttribute) element.removeAttribute(attribute(name));
      return delete target[name];
    },
  })});
  return element;
}

module.exports = {withDataset};
