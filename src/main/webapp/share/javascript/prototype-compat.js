/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * CARLOS EMR - Prototype.js Compatibility Shim
 *
 * Provides drop-in replacements for the most common Prototype.js APIs using
 * vanilla JS. Within CARLOS's own code it serves only the encounter/case
 * management module (Phase 4), where 42KB+ of JS makes full rewrite impractical
 * in one pass; all other modules (Phases 1-3) are rewritten to vanilla JS directly.
 *
 * It is also served to legacy clinic eForms in place of the Prototype.js they
 * load (../share/javascript/prototype.js), which CARLOS no longer ships: see
 * EForm.LEGACY_PROTOTYPE_PATHS. Stored eForms cannot be rewritten, so additions
 * here must stay Prototype-compatible.
 *
 * This shim lets us swap prototype.js -> prototype-compat.js in the encounter
 * module without changing the calling code, then progressively remove shim
 * usage in later cleanup passes.
 *
 * @since 2026-03-15
 */

/* global carlosExtractAndExecScripts */

// ---- $() — Element lookup by ID ----
// Multi-argument form: $(id1, id2, ...) returns Array of elements
// Single-argument form: $(id) returns single element
function carlosPrototypeDollar() {
    if (arguments.length > 1) {
        return Array.from(arguments).map(function (id) {
            return typeof id === 'string' ? document.getElementById(id) : id;
        });
    }
    var arg = arguments[0];
    return typeof arg === 'string' ? document.getElementById(arg) : arg;
}
// Within CARLOS's own pages, $ is only defined when nothing else (jQuery, real Prototype) holds it.
// A legacy eForm that loads prototype.js is different: real Prototype.js always took over $, and
// by the time the form's scripts run CARLOS's eForm pages have already put jQuery in $ (their
// head scripts are inserted ahead of the form's). The eForm alias (EForm.LEGACY_PROTOTYPE_PATHS)
// therefore loads this file with ?legacyEform=1, and that copy takes over $ as Prototype would.
// CARLOS's own eForm-page scripts call jQuery(...) or close over their own $, so they are unaffected.
var carlosLegacyEformPrototype = !!(document.currentScript
        && /[?&]legacyEform=1(?:&|$)/.test(document.currentScript.src));
if (carlosLegacyEformPrototype || (typeof window.$ === 'undefined' && !window.Prototype)) {
    window.$ = carlosPrototypeDollar;
}

// ---- $F() — Form field value access ----
// Must handle checkbox/radio: return null when unchecked (Prototype dispatches
// through Form.Element.Serializers.inputSelector, lines 2873-2874)
window.$F = function (id) {
    var el = typeof id === 'string' ? document.getElementById(id) : id;
    if (!el) return '';
    if ((el.type === 'checkbox' || el.type === 'radio') && !el.checked) return null;
    return el.value;
};

// ---- $A() — Array.from() ----
window.$A = function (iterable) {
    return Array.from(iterable);
};

// ---- $$() — CSS selector, returns Array (not NodeList) ----
// Prototype's selector engine (Sizzle) accepted class names that start with a digit, such as
// ".1w" or ".nutrition.2y", which legacy eForms use (OSCAR 19 Rourke Baby Record: one class per
// visit period). querySelectorAll rejects those as invalid CSS, so on a SyntaxError the selector is
// retried with each digit-leading class token escaped; any other invalid selector still throws.
function carlosEscapeDigitClassTokens(selector) {
    return selector.replace(/\.(-?\d[\w-]*)/g, function (match, token) {
        return '.' + CSS.escape(token);
    });
}
window.$$ = function (selector) {
    try {
        return Array.from(document.querySelectorAll(selector));
    } catch (e) {
        if (e instanceof DOMException && e.name === 'SyntaxError') {
            return Array.from(document.querySelectorAll(carlosEscapeDigitClassTokens(selector)));
        }
        throw e;
    }
};

// ---- Array.prototype.invoke() — Batch method invocation ----
if (!Array.prototype.invoke) {
    Array.prototype.invoke = function (method) {
        var args = Array.prototype.slice.call(arguments, 1);
        return this.map(function (el) {
            if (el && typeof el[method] === 'function') {
                return el[method].apply(el, args);
            }
            return undefined;
        });
    };
}

// ---- Array.prototype.each() — Prototype Enumerable ----
if (!Array.prototype.each) {
    Array.prototype.each = function (fn) {
        this.forEach(fn);
        return this;
    };
}

// ---- String.prototype.strip() — equivalent to .trim() ----
if (!String.prototype.strip) {
    String.prototype.strip = function () {
        return this.trim();
    };
}

// ---- String.prototype.evalJSON() — JSON parsing ----
if (!String.prototype.evalJSON) {
    String.prototype.evalJSON = function () {
        return JSON.parse(this);
    };
}

// ---- HTMLElement.prototype extensions ----

// .update(html) — sets innerHTML and executes inline scripts
// IMPORTANT: Prototype's .update() EXECUTES inline scripts via evalScripts().
// Plain innerHTML does NOT execute scripts. The shim strips script tags,
// sets innerHTML, then creates dynamic script DOM elements to execute them.
if (!HTMLElement.prototype.update) {
    HTMLElement.prototype.update = function (html) {
        html = (html == null) ? '' : String(html);
        carlosExtractAndExecScripts(this, html);
        return this;
    };
}

// .hide() / .show() / .toggle()
if (!HTMLElement.prototype.hide) {
    HTMLElement.prototype.hide = function () {
        this.style.display = 'none';
        return this;
    };
}
if (!HTMLElement.prototype.show) {
    HTMLElement.prototype.show = function () {
        this.style.display = '';
        return this;
    };
}
// Only add .toggle if not already a native method (it is on dialog elements)
if (!HTMLElement.prototype.toggle) {
    HTMLElement.prototype.toggle = function () {
        this.style.display = (this.style.display === 'none') ? '' : 'none';
        return this;
    };
}

// .insert({bottom: html}) or .insert(html) — content insertion
if (!HTMLElement.prototype.insert) {
    HTMLElement.prototype.insert = function (content) {
        if (typeof content === 'string') {
            this.insertAdjacentHTML('beforeend', content);
        } else if (content && typeof content === 'object') {
            if (content.top) this.insertAdjacentHTML('afterbegin', content.top);
            if (content.bottom) this.insertAdjacentHTML('beforeend', content.bottom);
            if (content.before) this.insertAdjacentHTML('beforebegin', content.before);
            if (content.after) this.insertAdjacentHTML('afterend', content.after);
        }
        return this;
    };
}

// .setStyle({prop: val}) or .setStyle('prop', 'val') — inline style manipulation
if (!HTMLElement.prototype.setStyle) {
    HTMLElement.prototype.setStyle = function (stylesOrProp, value) {
        if (typeof stylesOrProp === 'string') {
            this.style[stylesOrProp] = value;
        } else {
            for (var prop in stylesOrProp) {
                if (stylesOrProp.hasOwnProperty(prop)) {
                    this.style[prop] = stylesOrProp[prop];
                }
            }
        }
        return this;
    };
}

// .getStyle(prop) — computed style access
if (!HTMLElement.prototype.getStyle) {
    HTMLElement.prototype.getStyle = function (prop) {
        return this.style[prop] || getComputedStyle(this)[prop];
    };
}

// .getHeight() / .getWidth()
if (!HTMLElement.prototype.getHeight) {
    HTMLElement.prototype.getHeight = function () {
        return this.offsetHeight;
    };
}
if (!HTMLElement.prototype.getWidth) {
    HTMLElement.prototype.getWidth = function () {
        return this.offsetWidth;
    };
}

// .up(selector, index) — find ancestor matching selector
// NOTE: closest() is WRONG for .up() — it includes the element itself and
// cannot handle the level/index parameter. Must iterate parentElements.
if (!HTMLElement.prototype.up) {
    HTMLElement.prototype.up = function (selector, index) {
        if (!selector) return this.parentElement;
        var el = this.parentElement, count = 0;
        while (el) {
            if (el.matches && el.matches(selector)) {
                if (count === (index || 0)) return el;
                count++;
            }
            el = el.parentElement;
        }
        return null;
    };
}

// .down(selector) — find first descendant matching selector
if (!HTMLElement.prototype.down) {
    HTMLElement.prototype.down = function (selector) {
        return selector ? this.querySelector(selector) : this.firstElementChild;
    };
}

// .next(selector, index) / .previous(selector, index) — following/preceding ELEMENT siblings
// (text nodes skipped, as in Prototype), optionally the index-th one matching selector.
// Legacy eForms chain them to reach a label, e.g. checkbox.next().next().innerHTML.
// Prototype also accepts the index alone, next(1): a number in the selector position is the index.
function carlosSiblingElement(el, property, selector, index) {
    if (typeof selector === 'number') {
        index = selector;
        selector = null;
    }
    var sibling = el[property], count = 0;
    while (sibling) {
        if (!selector || (sibling.matches && sibling.matches(selector))) {
            if (count === (index || 0)) return sibling;
            count++;
        }
        sibling = sibling[property];
    }
    return undefined;
}
if (!HTMLElement.prototype.next) {
    HTMLElement.prototype.next = function (selector, index) {
        return carlosSiblingElement(this, 'nextElementSibling', selector, index);
    };
}
if (!HTMLElement.prototype.previous) {
    HTMLElement.prototype.previous = function (selector, index) {
        return carlosSiblingElement(this, 'previousElementSibling', selector, index);
    };
}

// .addClassName() / .removeClassName() / .hasClassName()
if (!HTMLElement.prototype.addClassName) {
    HTMLElement.prototype.addClassName = function (cls) {
        this.classList.add(cls);
        return this;
    };
}
if (!HTMLElement.prototype.removeClassName) {
    HTMLElement.prototype.removeClassName = function (cls) {
        this.classList.remove(cls);
        return this;
    };
}
if (!HTMLElement.prototype.hasClassName) {
    HTMLElement.prototype.hasClassName = function (cls) {
        return this.classList.contains(cls);
    };
}

// .observe() / .stopObserving() — event handling
if (!HTMLElement.prototype.observe) {
    HTMLElement.prototype.observe = function (eventName, handler) {
        this.addEventListener(eventName, handler);
        return this;
    };
}
if (!HTMLElement.prototype.stopObserving) {
    HTMLElement.prototype.stopObserving = function (eventName, handler) {
        this.removeEventListener(eventName, handler);
        return this;
    };
}

// ---- Element static methods (standalone function forms) ----
window.Element = window.Element || {};

if (!Element.observe) {
    Element.observe = function (el, eventName, handler) {
        if (typeof el === 'string') el = document.getElementById(el);
        if (el) el.addEventListener(eventName, handler);
    };
}
if (!Element.stopObserving) {
    Element.stopObserving = function (el, eventName, handler) {
        if (typeof el === 'string') el = document.getElementById(el);
        if (el) el.removeEventListener(eventName, handler);
    };
}
if (!Element.toggle) {
    Element.toggle = function (el) {
        if (typeof el === 'string') el = document.getElementById(el);
        if (el) el.style.display = (el.style.display === 'none') ? '' : 'none';
    };
}
if (!Element.remove) {
    Element.remove = function (el) {
        if (typeof el === 'string') el = document.getElementById(el);
        if (el && el.parentNode) el.parentNode.removeChild(el);
    };
}

// ---- getElementsBySelector (Prototype's querySelectorAll wrapper) ----
if (!HTMLElement.prototype.getElementsBySelector) {
    HTMLElement.prototype.getElementsBySelector = function (selector) {
        return Array.from(this.querySelectorAll(selector));
    };
}

// ---- Function.prototype.bindAsEventListener ----
// CRITICAL: Prototype's bindAsEventListener prepends the EVENT as the FIRST
// argument, then appends bound args. .bind() does the OPPOSITE.
if (!Function.prototype.bindAsEventListener) {
    Function.prototype.bindAsEventListener = function (context) {
        var fn = this, args = Array.prototype.slice.call(arguments, 1);
        return function (event) {
            return fn.apply(context, [event || window.event].concat(args));
        };
    };
}

// ---- Event helpers ----
if (!window.Event) window.Event = {};
Event.stop = function (e) {
    if (e) {
        if (e.preventDefault) e.preventDefault();
        if (e.stopPropagation) e.stopPropagation();
    }
};
Event.element = function (e) {
    return e.target;
};
Event.findElement = function (e, selector) {
    return e.target.closest(selector);
};
Event.pointerX = function (e) { return e.clientX; };
Event.pointerY = function (e) { return e.clientY; };

// Event.observe / Event.stopObserving — static equivalents of Element.observe
Event.observe = function (el, eventName, handler) {
    if (typeof el === 'string') el = document.getElementById(el);
    if (el) el.addEventListener(eventName, handler);
};
Event.stopObserving = function (el, eventName, handler) {
    if (typeof el === 'string') el = document.getElementById(el);
    if (el) el.removeEventListener(eventName, handler);
};

// Event key constants
Event.KEY_TAB = 9;
Event.KEY_RETURN = 13;
Event.KEY_ESC = 27;
Event.KEY_LEFT = 37;
Event.KEY_UP = 38;
Event.KEY_RIGHT = 39;
Event.KEY_DOWN = 40;
Event.KEY_DELETE = 46;
Event.KEY_HOME = 36;
Event.KEY_END = 35;
Event.KEY_PAGEUP = 33;
Event.KEY_PAGEDOWN = 34;

// ---- Form.serialize() ----
// Prototype.js Form.serializeElements excluded disabled fields (only serialized
// elements where !element.disabled). The HTML FormData spec does the same.
// This shim uses FormData directly, which matches original Prototype behavior.
window.Form = window.Form || {};
Form.serialize = function (formOrId) {
    var form = typeof formOrId === 'string' ? document.getElementById(formOrId) : formOrId;
    return new URLSearchParams(new FormData(form)).toString();
};

// HTMLFormElement.prototype.serialize — instance method form
if (!HTMLFormElement.prototype.serialize) {
    HTMLFormElement.prototype.serialize = function () {
        return Form.serialize(this);
    };
}

// ---- Position helpers ----
window.Position = window.Position || {};
Position.page = function (el) {
    if (typeof el === 'string') el = document.getElementById(el);
    var rect = el.getBoundingClientRect();
    return [rect.left + window.scrollX, rect.top + window.scrollY];
};
Position.positionedOffset = function (el) {
    if (typeof el === 'string') el = document.getElementById(el);
    return [el.offsetLeft, el.offsetTop];
};

// ---- Insertion helpers (legacy compatibility) ----
window.Insertion = window.Insertion || {};
Insertion.Bottom = function (el, html) {
    if (typeof el === 'string') el = document.getElementById(el);
    el.insertAdjacentHTML('beforeend', html);
};
Insertion.Top = function (el, html) {
    if (typeof el === 'string') el = document.getElementById(el);
    el.insertAdjacentHTML('afterbegin', html);
};
Insertion.After = function (el, html) {
    if (typeof el === 'string') el = document.getElementById(el);
    el.insertAdjacentHTML('afterend', html);
};
Insertion.Before = function (el, html) {
    if (typeof el === 'string') el = document.getElementById(el);
    el.insertAdjacentHTML('beforebegin', html);
};

// ---- Prototype.Browser stubs ----
window.Prototype = window.Prototype || {};
Prototype.Browser = {
    IE: false,
    Opera: false,
    WebKit: true,
    Gecko: false,
    MobileSafari: false
};

// ---- carlosExtractAndExecScripts utility ----
// Extracts inline script tags from HTML, sets innerHTML with non-script content,
// then creates dynamic script DOM elements to run them.
// Used by .update() and CarlosAjax.updater().
// NOTE: <script src="..."> tags are stripped but NOT loaded. Response fragments
// for this use case must use only inline scripts (same as original Prototype behavior).
//
// SECURITY ASSUMPTION: This function only processes trusted same-origin server
// responses (OWASP-encoded JSP output from internal CARLOS EMR endpoints).
// The <script> regex extraction is intentional Prototype.js compatibility behavior
// for AJAX-loaded page fragments — it is NOT a security sanitizer.
// CodeQL flags this as js/bad-tag-filter; this is a known false positive.
// See: docs/prototype-to-vanilla-js-migration-plan.md (evalScripts behavior)
window.carlosExtractAndExecScripts = function (element, html) {
    var scriptPattern = /<script[\s\S]*?>([\s\S]*?)<\/\s*script\s*>/gi;
    var scripts = [];
    var match;

    while ((match = scriptPattern.exec(html)) !== null) {
        scripts.push(match[1]);
    }

    // Remove script tags from HTML (loop to handle nested/overlapping patterns).
    // Extraction above is single-pass; stripping here is multi-pass. Reconstituted
    // scripts (from nested patterns like <scr<script>ipt>) are stripped but NOT
    // executed — this is intentional as they indicate an injection attempt.
    var cleanHtml = html;
    var prev;
    do {
        prev = cleanHtml;
        cleanHtml = cleanHtml.replace(scriptPattern, '');
    } while (cleanHtml !== prev);
    element.innerHTML = cleanHtml;

    // Run extracted scripts by creating dynamic script elements
    scripts.forEach(function (scriptContent) {
        if (scriptContent.trim()) {
            var script = document.createElement('script');
            script.textContent = scriptContent;
            document.head.appendChild(script);
            document.head.removeChild(script);
        }
    });
};
