/*
 * SPDX-License-Identifier: MIT AND GPL-3.0-or-later
 * Copyright (c) 2014 Nicolas Höning
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Lightweight popup utility for CARLOS EMR.
 * Drop-in replacement for nhpup_1.1.js — same API, no jQuery dependency.
 * Adapted from that script, "Code for link-hover text boxes" by Nicolas Höning,
 * whose notice is kept below. Changes by CARLOS Contributors, 2026.
 *
 * The MIT License (MIT)
 *
 * Copyright (c) 2014 Nicolas Höning
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 *
 * Usage:
 *   <span onmouseover="nhpup.popup('content')">hover me</span>
 *   <span onmouseover="nhpup.popup(htmlVar, {'width': 350})">hover me</span>
 *   <span onmouseover="nhpup.popup('content'); nhpup.attachHideHandler(event);">hover me</span>
 *
 * Security note: popup() sets innerHTML because callers pass pre-built HTML
 * table markup from same-origin JavaScript variables (e.g., phone/address
 * history tables, healthcare team detail tables). The content originates from
 * server-side OWASP-encoded data, not direct user input.
 */
var nhpup = (function () {
    "use strict";

    var pup = null;
    var minMargin = 15;
    var defaultWidth = 200;

    function ensureElement() {
        if (pup) return;
        pup = document.createElement("div");
        pup.id = "pup";
        pup.className = "pup";
        pup.style.cssText = "position:absolute;display:none;z-index:200;";
        document.body.appendChild(pup);
    }

    function nudge(x, y) {
        var winW = window.innerWidth + window.scrollX;
        var winH = window.innerHeight + window.scrollY;

        if (x + pup.offsetWidth + minMargin > winW) {
            x -= pup.offsetWidth + 2 * minMargin;
        }
        if (x < 0) x = 0;

        if (y + pup.offsetHeight > winH) {
            y -= pup.offsetHeight + minMargin;
        }
        return [x, y];
    }

    function onMouseMove(e) {
        if (!pup || pup.style.display === "none") return;
        var pos = nudge(e.pageX + 10, e.pageY);
        pup.style.left = pos[0] + "px";
        pup.style.top = pos[1] + "px";
    }

    document.addEventListener("DOMContentLoaded", function () {
        ensureElement();
        document.addEventListener("mousemove", onMouseMove);
    });

    return {
        popup: function (msg, config) {
            ensureElement();
            pup.className = "pup";
            pup.style.width = defaultWidth + "px";

            if (config) {
                if (config["class"]) pup.className += " " + config["class"];
                if (config.width) pup.style.width = config.width + "px";
            }

            // innerHTML is intentional — callers pass pre-built HTML tables
            // from same-origin server-rendered data (see security note above)
            pup.innerHTML = msg;  // nosemgrep: javascript.browser.security.insecure-document-method.insecure-document-method
            pup.style.display = "block";

        },

        // Attaches a mouseout hide handler to the hovered element.
        // Call from inline onmouseover handlers that need auto-hide:
        //   onmouseover="nhpup.popup('content'); nhpup.attachHideHandler(event);"
        attachHideHandler: function (evt) {
            if (!evt || !evt.target) return;
            var target = evt.target;
            var hideHandler = function () {
                if (pup) pup.style.display = "none";
                target.removeEventListener("mouseout", hideHandler);
            };
            target.addEventListener("mouseout", hideHandler);
        }
    };
})();
