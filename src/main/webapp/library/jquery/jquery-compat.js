/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * Portions are adapted from jQuery 1.12.3 (http://jquery.com/), Copyright jQuery Foundation
 * and other contributors, released under the MIT license (http://jquery.org/license).
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
/**
 * jQuery 3.x Compatibility Polyfill for CARLOS EMR
 *
 * Restores jQuery APIs removed in 1.9–3.x so that vendored third-party plugins
 * (DataTables, fileupload, validate, sparkline, tablesorter, autocomplete, etc.)
 * continue to work with jQuery 3.7.1.
 *
 * Must be loaded immediately after jquery-3.7.1.min.js and before any plugins.
 *
 * Polyfills provided:
 *   $.browser        (removed 1.9)
 *   $.isArray()      (removed 3.3 — alias for Array.isArray)
 *   $.isFunction()   (removed 3.3)
 *   $.type()         (removed 3.3)
 *   $.isNumeric()    (removed 3.3)
 *   $.parseJSON()    (removed 3.0 — alias for JSON.parse)
 *   $.trim()         (deprecated 3.5)
 *   .andSelf()       (removed 3.0 — alias for .addBack)
 *   $.isWindow()     (removed 3.3)
 *   .live()          (removed 1.9 — warning stub; callers must migrate to .on)
 *   .die()           (removed 1.9 — warning stub; callers must migrate to .off)
 *   .delegate()      (removed 3.0 — delegates to .on)
 *   .undelegate()    (removed 3.0 — delegates to .off)
 *   .bind()          (deprecated 3.0 — delegates to .on)
 *   .unbind()        (deprecated 3.0 — delegates to .off)
 *   jqXHR .success()/.error()/.complete() (removed 3.0 — .done/.fail, and completion with the
 *                    1.x handler arguments (jqXHR, textStatus))
 */
(function ($) {
    "use strict";

    if (!$) return;

    // --- $.browser (removed jQuery 1.9) ---
    if (!$.browser) {
        var ua = navigator.userAgent.toLowerCase();
        $.browser = {
            version: (ua.match(/.+(?:rv|it|ra|ie)[\/: ]([\d.]+)/) || [0, '0'])[1],
            webkit: /webkit/.test(ua),
            opera: /opera/.test(ua),
            msie: /msie/.test(ua) || /trident/.test(ua),
            mozilla: /mozilla/.test(ua) && !/(compatible|webkit)/.test(ua),
            safari: /safari/.test(ua) && !/chrome/.test(ua)
        };
    }

    // --- $.isArray (removed jQuery 3.3) ---
    if (!$.isArray) {
        $.isArray = Array.isArray;
    }

    // --- $.isFunction (removed jQuery 3.3) ---
    if (!$.isFunction) {
        $.isFunction = function (obj) {
            return typeof obj === "function";
        };
    }

    // --- $.type (removed jQuery 3.3) ---
    if (!$.type) {
        var class2type = {};
        "Boolean Number String Function Array Date RegExp Object Error Symbol".split(" ").forEach(function (name) {
            class2type["[object " + name + "]"] = name.toLowerCase();
        });

        $.type = function (obj) {
            if (obj == null) {
                return obj + "";
            }
            return typeof obj === "object" || typeof obj === "function" ?
                class2type[Object.prototype.toString.call(obj)] || "object" :
                typeof obj;
        };
    }

    // --- $.isNumeric (removed jQuery 3.3) ---
    if (!$.isNumeric) {
        $.isNumeric = function (obj) {
            var type = typeof obj;
            return (type === "number" || type === "string") &&
                !isNaN(obj - parseFloat(obj));
        };
    }

    // --- $.parseJSON (removed jQuery 3.0) ---
    if (!$.parseJSON) {
        $.parseJSON = JSON.parse;
    }

    // --- $.trim (deprecated jQuery 3.5) ---
    if (!$.trim) {
        $.trim = function (text) {
            return text == null ? "" : (text + "").replace(/^[\s\uFEFF\xA0]+|[\s\uFEFF\xA0]+$/g, "");
        };
    }

    // --- .andSelf (removed jQuery 3.0) ---
    if (!$.fn.andSelf) {
        $.fn.andSelf = $.fn.addBack;
    }

    // --- .live / .die (removed jQuery 1.9) ---
    // Cannot be reliably polyfilled in jQuery 3.x because this.selector and
    // this.context were also removed. All application code callers have been
    // migrated to .on()/.off(). These stubs prevent "not a function" errors
    // and log a warning to aid debugging if any missed callers surface.
    if (!$.fn.live) {
        $.fn.live = function () {
            if (typeof console !== "undefined" && console.warn) {
                console.warn("jQuery .live() is removed. Migrate to .on(). Called with:", arguments);
            }
            return this;
        };
    }
    if (!$.fn.die) {
        $.fn.die = function () {
            if (typeof console !== "undefined" && console.warn) {
                console.warn("jQuery .die() is removed. Migrate to .off(). Called with:", arguments);
            }
            return this;
        };
    }

    // --- .delegate / .undelegate (deprecated jQuery 3.0) ---
    if (!$.fn.delegate) {
        $.fn.delegate = function (selector, types, data, fn) {
            return this.on(types, selector, data, fn);
        };
    }
    if (!$.fn.undelegate) {
        $.fn.undelegate = function (selector, types, fn) {
            return arguments.length === 1 ?
                this.off(selector, "**") :
                this.off(types, selector || "**", fn);
        };
    }

    // --- $.isWindow (removed jQuery 3.3) ---
    if (!$.isWindow) {
        $.isWindow = function (obj) {
            return obj != null && obj === obj.window;
        };
    }

    // --- .bind / .unbind (deprecated jQuery 3.0) ---
    if (!$.fn.bind) {
        $.fn.bind = function (types, data, fn) {
            return this.on(types, null, data, fn);
        };
    }
    if (!$.fn.unbind) {
        $.fn.unbind = function (types, fn) {
            return this.off(types, null, fn);
        };
    }

    // --- .size() (removed jQuery 3.0 — use .length) ---
    if (!$.fn.size) {
        $.fn.size = function () {
            return this.length;
        };
    }

    // --- jqXHR .success() / .error() / .complete() (removed jQuery 3.0) ---
    // Legacy eForms chain them on $.post/$.get, e.g. the OSCAR 19 Rourke Baby Record's "Sign & Save":
    // jQuery.post(...).success(...).error(...). $.get/$.post/$.getJSON all call $.ajax at call time,
    // so wrapping $.ajax covers them. Existing properties are never overwritten.
    //
    // .success() and .error() are .done() and .fail(), as in jQuery Migrate. .complete() is not a
    // plain alias of .always(): jQuery 1.x called its handlers as fn(jqXHR, textStatus) whatever the
    // outcome, while .always() passes (data, textStatus, jqXHR) on success, so a handler that reads
    // xhr.status or xhr.responseText would be handed the response body instead.
    var completionLists = new WeakMap();
    function legacyComplete(jqXHR) {
        var complete = completionLists.get(jqXHR);
        if (!complete || jqXHR.state() !== 'pending') {
            // Synchronous requests and beforeSend cancellations may finish before $.ajax
            // returns. A cancellation can even precede registration of the complete option.
            complete = $.Callbacks('once memory');
            jqXHR.always(function (_dataOrJqXHR, textStatus) {
                complete.fireWith(this, [jqXHR, textStatus]);
            });
        } else {
            // A later prefilter can replace settings.complete. Give the native completion
            // phase first chance to fire, then recover any disconnected list. "once"
            // prevents a second delivery when the native hook ran.
            jqXHR.always(function (_dataOrJqXHR, textStatus) {
                var context = this;
                Promise.resolve().then(function () {
                    complete.fireWith(context, [jqXHR, textStatus]);
                });
            });
        }
        return function () {
            complete.add.apply(complete, arguments);
            return jqXHR;
        };
    }
    if (typeof $.ajax === 'function' && !$.ajax.carlosLegacyJqXhrCallbacks) {
        if (typeof $.ajaxPrefilter === 'function') {
            $.ajaxPrefilter(function (settings, _originalSettings, jqXHR) {
                if (jqXHR.complete) return;
                // Use jQuery's own completion phase. Even a done/fail handler added by
                // another handler during settlement must finish before this list fires.
                var complete = $.Callbacks('once memory');
                completionLists.set(jqXHR, complete);
                settings.complete = [settings.complete, complete.fire];
            });
        }
        var originalAjax = $.ajax;
        $.ajax = function () {
            var jqXHR = originalAjax.apply(this, arguments);
            if (jqXHR && typeof jqXHR.done === 'function') {
                if (!jqXHR.success) jqXHR.success = jqXHR.done;
                if (!jqXHR.error) jqXHR.error = jqXHR.fail;
                if (!jqXHR.complete && typeof jqXHR.always === 'function') jqXHR.complete = legacyComplete(jqXHR);
            }
            return jqXHR;
        };
        $.ajax.carlosLegacyJqXhrCallbacks = true;
    }

})(window.jQuery);
