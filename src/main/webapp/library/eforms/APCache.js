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
 * Displays or updates a dismissible banner over the top of the page that names the
 * AP database lookup keys the server could not resolve, whose fields stay blank.
 *
 * @param {string} failedKeys Comma-separated or formatted failure key summary
 * @since 2026-12-19
 */
function showLookupFailureNotice(failedKeys) {
    if (!failedKeys || typeof document === "undefined" || !document) {
        return;
    }
    var bannerId = "carlos-apcache-lookup-failure";
    var banner = typeof document.getElementById === "function"
        ? document.getElementById(bannerId)
        : null;

    if (!banner) {
        if (typeof document.createElement !== "function" || !document.body) {
            return;
        }
        banner = document.createElement("div");
        banner.id = bannerId;
        banner.className = "DoNotPrint";
        banner.setAttribute("role", "alert");
        // Laid over the page: a notice with room of its own would move a scanned page away from
        // the fields that are placed on it.
        banner.style.position = "fixed";
        banner.style.top = "0";
        banner.style.left = "0";
        banner.style.right = "0";
        banner.style.zIndex = "9999";
        banner.style.padding = "8px 12px";
        banner.style.backgroundColor = "#fff3cd";
        banner.style.border = "1px solid #ffecb5";
        banner.style.color = "#664d03";
        banner.style.fontFamily = "sans-serif";
        banner.style.fontSize = "13px";
        banner.style.display = "flex";
        banner.style.alignItems = "center";
        banner.style.justifyContent = "space-between";
        banner.style.gap = "12px";

        // Browsers print a fixed box on every page, and the display set above wins over a form's own
        // DoNotPrint rule. The style sits inside the notice, so that it goes away with it.
        var printStyle = document.createElement("style");
        printStyle.textContent = "@media print { #" + bannerId + " { display: none !important; } }";
        banner.appendChild(printStyle);

        var messageEl = document.createElement("span");
        messageEl.className = "carlos-apcache-lookup-failure-message";
        // The names come joined without a space; unbroken they would push the button out of the window.
        messageEl.style.overflowWrap = "anywhere";
        banner.appendChild(messageEl);

        var dismissBtn = document.createElement("button");
        dismissBtn.type = "button";
        dismissBtn.textContent = "Dismiss";
        dismissBtn.style.cursor = "pointer";
        dismissBtn.addEventListener("click", function () {
            if (banner.parentNode) {
                banner.parentNode.removeChild(banner);
            }
        });
        banner.appendChild(dismissBtn);

        if (document.body.firstChild) {
            document.body.insertBefore(banner, document.body.firstChild);
        } else {
            document.body.appendChild(banner);
        }
    }

    var textTarget = typeof banner.querySelector === "function"
        ? banner.querySelector(".carlos-apcache-lookup-failure-message")
        : null;
    var summary = "These fields could not be filled in and are blank: " + String(failedKeys)
        + ". Check them before you save.";
    if (textTarget) {
        textTarget.textContent = summary;
    } else {
        banner.textContent = summary;
    }
}

/**
 * Creates a client-side AP database-tag lookup cache for eForms and Rich Text
 * Letters.
 *
 * @param {Object} [options] Optional cache configuration
 * @param {boolean} [options.flushCache=true] Whether lookups flush cached values
 * @param {Function} [options.defaultCacheResponseHandler] Fallback response handler
 * @param {Function} [options.defaultCacheResponseErrorHandler] Fallback AJAX error handler
 * @param {Function} [options.cacheResponseErrorHandler] Alternate fallback AJAX error handler
 * @returns {Object} Cache API exposing storage, mapping, and lookup operations
 * @since 2026-12-19
 */
function createCache(options) {
    var config = options || {};
    var mappingRegistry = Object.create(null);

    var defaultResponseHandler = typeof config.defaultCacheResponseHandler === "function"
        ? config.defaultCacheResponseHandler
        : function () {};

    var defaultErrorHandler = typeof config.defaultCacheResponseErrorHandler === "function"
        ? config.defaultCacheResponseErrorHandler
        : (typeof config.cacheResponseErrorHandler === "function"
            ? config.cacheResponseErrorHandler
            : function () {
                if (typeof alert === "function") {
                    alert("An error occurred while loading requested form data.");
                }
            });

    function resolveRendererUrl() {
        if (typeof document === "undefined" || !document || typeof document.getElementById !== "function") {
            return "";
        }
        var element = document.getElementById("carlosEformRendererApCacheUrl");
        if (!element || typeof element.value !== "string") {
            return "";
        }
        return element.value.trim();
    }

    function resolveGlobalDemographicNo() {
        if (typeof demographicNo === "undefined" || demographicNo === null) {
            return "";
        }
        if (typeof demographicNo === "object" && "value" in demographicNo) {
            return demographicNo.value == null ? "" : String(demographicNo.value);
        }
        return String(demographicNo);
    }

    var cache = {
        values: {},
        flushCache: config.flushCache !== false,

        put: function (key, value) {
            var storedValue;
            if (value == null) {
                storedValue = "";
            } else if (typeof value === "string") {
                storedValue = value.replace(/\r?\n/g, "<br>");
            } else {
                storedValue = value;
            }
            cache.values[key] = storedValue;
            return storedValue;
        },

        get: function (key) {
            return cache.values[key];
        },

        contains: function (key) {
            return Object.prototype.hasOwnProperty.call(cache.values, key)
                && cache.values[key] !== undefined;
        },

        isEmpty: function (key) {
            return cache.values[key] == null || cache.values[key] === "";
        },

        addMapping: function (spec) {
            if (!spec || typeof spec.name !== "string" || spec.name.length === 0) {
                return null;
            }
            var storeCallback = typeof spec.storeInCacheHandler === "function"
                ? spec.storeInCacheHandler
                : (typeof spec.onStoreInCache === "function"
                    ? spec.onStoreInCache
                    : function () {});
            var responseCallback = typeof spec.cacheResponseHandler === "function"
                ? spec.cacheResponseHandler
                : defaultResponseHandler;

            var publicMapping = {
                name: spec.name,
                values: Array.isArray(spec.values) ? spec.values.slice() : [],
                onStoreInCache: storeCallback
            };

            mappingRegistry[spec.name] = {
                mapping: publicMapping,
                responseCallback: responseCallback
            };
            return publicMapping;
        },

        getMapping: function (name) {
            if (!Object.prototype.hasOwnProperty.call(mappingRegistry, name)) {
                return null;
            }
            return mappingRegistry[name].mapping;
        },

        lookup: function (key, timeoutMillis, handlers) {
            if (cache.flushCache) {
                cache.values = {};
            } else if (cache.contains(key)) {
                return cache.get(key);
            }

            var activeEntry = Object.prototype.hasOwnProperty.call(mappingRegistry, key)
                ? mappingRegistry[key]
                : null;
            var activeMapping = activeEntry ? activeEntry.mapping : null;

            var queryParts = ["oscarAPCacheLookupType=" + encodeURIComponent(key)];
            if (activeMapping && Array.isArray(activeMapping.values) && activeMapping.values.length > 0) {
                for (var idx = 0; idx < activeMapping.values.length; idx++) {
                    queryParts.push("key=" + encodeURIComponent(activeMapping.values[idx]));
                }
            } else {
                queryParts.push("key=" + encodeURIComponent(key));
            }

            var queryData = queryParts.join("&");
            var rendererUrl = resolveRendererUrl();
            var requestUrl;

            if (rendererUrl) {
                requestUrl = rendererUrl;
            } else {
                requestUrl = "efmformapconfig_lookup";
                var pageSearch = (typeof window !== "undefined"
                    && window
                    && window.location
                    && typeof window.location.search === "string")
                    ? window.location.search.substring(1)
                    : "";
                if (pageSearch) {
                    queryData += "&" + pageSearch;
                }
                if (pageSearch.indexOf("demographic_no") === -1) {
                    var demoValue = resolveGlobalDemographicNo();
                    if (demoValue !== "") {
                        queryData += "&demographic_no=" + encodeURIComponent(demoValue);
                    }
                }
            }

            var requestOptions = {
                type: "GET",
                url: requestUrl,
                data: queryData,
                success: function (response) {
                    if (handlers && typeof handlers.isCurrent === "function" && !handlers.isCurrent()) {
                        if (typeof handlers.onStale === "function") {
                            handlers.onStale();
                        }
                        return;
                    }

                    try {
                        var elements = jQuery(response);

                        if (handlers && typeof handlers.onResponse === "function") {
                            var typeNodes = elements.filter('[name="oscarAPCacheLookupType"]');
                            if (!typeNodes || typeNodes.length !== 1 || typeNodes.val() !== key) {
                                if (typeof handlers.onError === "function") {
                                    handlers.onError(
                                        null,
                                        "parsererror",
                                        new Error("Unexpected APCache response lookup type")
                                    );
                                }
                                return;
                            }
                        }

                        var activeMappingNotified = false;
                        for (var i = 0; i < elements.length; i++) {
                            var node = jQuery(elements[i]);
                            var fieldName = node.attr("name");
                            if (!fieldName || fieldName === "oscarAPCacheLookupType") {
                                continue;
                            }
                            var fieldValue = node.val();
                            if (fieldName === "oscarAPCacheLookupFailures") {
                                if (fieldValue) {
                                    showLookupFailureNotice(fieldValue);
                                }
                                continue;
                            }

                            var stored = cache.put(fieldName, fieldValue);
                            var itemMapping = cache.getMapping(fieldName);
                            if (itemMapping && typeof itemMapping.onStoreInCache === "function") {
                                itemMapping.onStoreInCache(fieldName, stored);
                                if (itemMapping === activeMapping) {
                                    activeMappingNotified = true;
                                }
                            }
                        }

                        if (activeMapping
                            && !activeMappingNotified
                            && typeof activeMapping.onStoreInCache === "function") {
                            activeMapping.onStoreInCache(key, cache.get(key));
                        }

                        if (handlers && typeof handlers.onResponse === "function") {
                            handlers.onResponse(key);
                        } else if (activeEntry && typeof activeEntry.responseCallback === "function") {
                            activeEntry.responseCallback.call(activeMapping, key);
                        } else {
                            defaultResponseHandler(key);
                        }
                    } catch (err) {
                        if (handlers && typeof handlers.onError === "function") {
                            handlers.onError(null, "parsererror", err);
                        } else {
                            throw err;
                        }
                    }
                },
                error: function (xhr, status, err) {
                    if (handlers && typeof handlers.onError === "function") {
                        handlers.onError(xhr, status, err);
                    } else {
                        defaultErrorHandler(xhr, status, err);
                    }
                }
            };

            if (typeof timeoutMillis === "number") {
                requestOptions.timeout = timeoutMillis;
            }

            jQuery.ajax(requestOptions);
            return undefined;
        }
    };

    return cache;
}
