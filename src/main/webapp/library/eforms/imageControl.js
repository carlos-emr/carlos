/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

/**
 * Clean-room jQuery plugin converting ${oscar_image_path} placeholders on <img> elements
 * between runtime image URLs and stored template placeholders.
 */
/* global jQuery, cfg_isrc */
(function ($) {
    "use strict";

    var IMAGE_PATH_MARKER_RE = /(?:\$\{oscar_image_path\}|\$%7Boscar_image_path%7D)/gi;

    function resolveBasePath(explicitBasePath) {
        if (typeof explicitBasePath === "string") {
            return explicitBasePath;
        }
        if (typeof cfg_isrc === "string") {
            return cfg_isrc;
        }
        return "";
    }

    // A document of its own, outside the page: nothing in it runs, and none of its pictures load.
    function parseOutsidePage(htmlValue) {
        var inertDoc = document.implementation.createHTMLDocument("");
        var container = inertDoc.createElement("div");
        container.innerHTML = htmlValue; // nosemgrep: javascript.browser.security.insecure-document-method.insecure-document-method -- detached inert document without browsing context; callers sanitize with DOMPurify
        return $(container);
    }

    $.fn.convertImageNodes = function (basePath) {
        var resolvedBase = resolveBasePath(basePath);
        return this.each(function () {
            var $node = $(this);
            var rawSrc = $node.attr("src");
            if (typeof rawSrc !== "string" || rawSrc.length === 0) {
                return;
            }
            IMAGE_PATH_MARKER_RE.lastIndex = 0;
            if (!IMAGE_PATH_MARKER_RE.test(rawSrc)) {
                return;
            }
            IMAGE_PATH_MARKER_RE.lastIndex = 0;
            $node.attr("template", rawSrc);
            $node.attr("src", rawSrc.replace(IMAGE_PATH_MARKER_RE, resolvedBase));
        });
    };

    $.fn.convertImagePaths = function (htmlValue, basePath) {
        if (typeof htmlValue !== "string") {
            return "";
        }
        var $body = parseOutsidePage(htmlValue);
        $body.find("img").convertImageNodes(basePath);
        return $body.html();
    };

    $.fn.restoreImagePaths = function (htmlValue) {
        if (typeof htmlValue !== "string") {
            return "";
        }
        var $body = parseOutsidePage(htmlValue);
        $body.find("img[template]").each(function () {
            var $img = $(this);
            var templateSrc = $img.attr("template");
            if (typeof templateSrc === "string" && templateSrc.length > 0) {
                $img.attr("src", templateSrc);
                $img.removeAttr("template");
            }
        });
        return $body.html();
    };
})(jQuery);
