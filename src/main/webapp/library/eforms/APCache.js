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
 * Clean-room APCache client library for CARLOS eForm AP database-tag AJAX lookups.
 */
/* global jQuery, demographicNo */
/* eslint-disable no-unused-vars */

var APCACHE_LOOKUP_TYPE_PARAM = "oscarAPCacheLookupType";
var APCACHE_LOOKUP_FAILURES_PARAM = "oscarAPCacheLookupFailures";
var APCACHE_FAILURE_BANNER_ID = "carlos-apcache-lookup-failure";
var APCACHE_RENDERER_URL_INPUT_ID = "carlosEformRendererApCacheUrl";

function CacheMapping(options, defaultResponseHandler) {
    var opts = options || {};
    this.name = opts.name || "";
    this.values = Array.isArray(opts.values) ? opts.values.slice() : [];
    this.onStoreInCache = typeof opts.onStoreInCache === "function"
        ? opts.onStoreInCache
        : function () {};
    this.onCacheResponse = typeof opts.onCacheResponse === "function"
        ? opts.onCacheResponse
        : (typeof defaultResponseHandler === "function" ? defaultResponseHandler : function () {});
}

function showApCacheFailureBanner(failuresCsv) {
    if (typeof document === "undefined" || !document.body || typeof document.createElement !== "function") {
        return;
    }
    var existing = document.getElementById(APCACHE_FAILURE_BANNER_ID);
    if (existing && existing.parentNode) {
        existing.parentNode.removeChild(existing);
    }

    var banner = document.createElement("div");
    banner.id = APCACHE_FAILURE_BANNER_ID;
    banner.className = "DoNotPrint";
    banner.setAttribute("role", "alert");
    banner.style.cssText = "position:fixed;top:0;left:0;right:0;z-index:2147483646;"
        + "padding:8px 12px;background:#fff3cd;color:#664d03;border-bottom:1px solid #ffc107;"
        + "font:13px sans-serif;display:flex;align-items:center;justify-content:space-between;gap:12px;";

    var textSpan = document.createElement("span");
    textSpan.textContent = "Some form data could not be loaded: " + String(failuresCsv);
    banner.appendChild(textSpan);

    var dismissBtn = document.createElement("button");
    dismissBtn.type = "button";
    dismissBtn.textContent = "Dismiss";
    dismissBtn.style.cssText = "padding:2px 8px;border:1px solid #664d03;background:transparent;"
        + "color:#664d03;cursor:pointer;font-size:12px;";
    dismissBtn.addEventListener("click", function () {
        if (banner.parentNode) {
            banner.parentNode.removeChild(banner);
        }
    });
    banner.appendChild(dismissBtn);

    document.body.insertBefore(banner, document.body.firstChild);
}

function readRendererApCacheUrl() {
    if (typeof document === "undefined" || typeof document.getElementById !== "function") {
        return "";
    }
    var input = document.getElementById(APCACHE_RENDERER_URL_INPUT_ID);
    if (input && typeof input.value === "string") {
        return input.value.trim();
    }
    return "";
}

function resolvePageDemographicNoValue() {
    var candidate;
    if (typeof demographicNo !== "undefined") {
        candidate = demographicNo;
    } else if (typeof window !== "undefined" && typeof window.demographicNo !== "undefined") {
        candidate = window.demographicNo;
    } else {
        return null;
    }
    if (candidate === null || candidate === undefined) {
        return null;
    }
    if (typeof candidate === "object" && "value" in candidate) {
        candidate = candidate.value;
    }
    if (candidate === null || candidate === undefined) {
        return null;
    }
    var str = String(candidate).trim();
    return str === "" ? null : str;
}

function createCache(options) {
    var opts = options || {};
    var defaultResponseHandler = typeof opts.defaultCacheResponseHandler === "function"
        ? opts.defaultCacheResponseHandler
        : function () {};
    var defaultErrorHandler = typeof opts.defaultCacheResponseErrorHandler === "function"
        ? opts.defaultCacheResponseErrorHandler
        : (typeof opts.cacheResponseErrorHandler === "function"
            ? opts.cacheResponseErrorHandler
            : function () {
                if (typeof alert === "function") {
                    alert("An error occurred while loading form data.");
                }
            });

    var cache = {
        values: {},
        mappings: [],
        flushCache: opts.flushCache !== false,
        defaultCacheResponseHandler: defaultResponseHandler,
        defaultCacheResponseErrorHandler: defaultErrorHandler,

        put: function (key, value) {
            var stored;
            if (value === null || value === undefined) {
                stored = "";
            } else if (typeof value === "string") {
                stored = value.replace(/\r?\n/g, "<br>");
            } else {
                stored = value;
            }
            this.values[key] = stored;
            return stored;
        },

        get: function (key) {
            return this.values[key];
        },

        contains: function (key) {
            return this.values[key] !== undefined;
        },

        isEmpty: function (key) {
            var val = this.values[key];
            return val === null || val === undefined || val === "";
        },

        addMapping: function (mappingOptions) {
            var mapping = mappingOptions instanceof CacheMapping
                ? mappingOptions
                : new CacheMapping(mappingOptions, this.defaultCacheResponseHandler);
            this.mappings.push(mapping);
            return mapping;
        },

        getMapping: function (name) {
            for (var i = 0; i < this.mappings.length; i++) {
                if (this.mappings[i].name === name) {
                    return this.mappings[i];
                }
            }
            return null;
        },

        lookup: function (key, timeoutMillis, handlers) {
            var self = this;
            if (this.flushCache) {
                this.values = {};
            }
            if (this.contains(key)) {
                return this.get(key);
            }

            var mapping = this.getMapping(key);
            var queryParts = [APCACHE_LOOKUP_TYPE_PARAM + "=" + encodeURIComponent(key)];
            if (mapping) {
                for (var i = 0; i < mapping.values.length; i++) {
                    queryParts.push("key=" + encodeURIComponent(mapping.values[i]));
                }
                if (mapping.name && mapping.name !== key) {
                    queryParts.push("key=" + encodeURIComponent(mapping.name));
                }
            } else {
                queryParts.push("key=" + encodeURIComponent(key));
            }

            var query = queryParts.join("&");
            var rendererUrl = readRendererApCacheUrl();
            var targetUrl;
            var requestData;

            if (rendererUrl) {
                targetUrl = rendererUrl;
                requestData = query;
            } else {
                targetUrl = "efmformapconfig_lookup";
                var pageSearch = (typeof window !== "undefined" && window.location && window.location.search)
                    ? window.location.search
                    : "";
                var extraQuery = pageSearch.length > 1 ? pageSearch.substring(1) : "";
                requestData = extraQuery ? query + "&" + extraQuery : query;

                if (pageSearch.indexOf("demographic_no=") === -1) {
                    var demoVal = resolvePageDemographicNoValue();
                    if (demoVal !== null) {
                        requestData += "&demographic_no=" + encodeURIComponent(demoVal);
                    }
                }
            }

            var isRequestCurrent = function () {
                return !(handlers && typeof handlers.isCurrent === "function" && !handlers.isCurrent());
            };

            var notifyStale = function () {
                if (handlers && typeof handlers.onStale === "function") {
                    handlers.onStale();
                }
            };

            var ajaxOptions = {
                type: "GET",
                url: targetUrl,
                data: requestData,
                success: function (response) {
                    if (!isRequestCurrent()) {
                        notifyStale();
                        return;
                    }
                    try {
                        var parsedNodes = jQuery(response);
                        var hiddenInputs = parsedNodes.filter("input[name]").add(parsedNodes.find("input[name]"));
                        var lookupTypeMatches = [];
                        var entriesToStore = [];
                        var failuresValue = null;

                        hiddenInputs.each(function () {
                            var $el = jQuery(this);
                            var name = $el.attr("name");
                            var val = $el.val();
                            if (name === APCACHE_LOOKUP_TYPE_PARAM) {
                                lookupTypeMatches.push(val);
                            } else if (name === APCACHE_LOOKUP_FAILURES_PARAM) {
                                if (val !== null && val !== undefined && String(val).trim() !== "") {
                                    failuresValue = String(val);
                                }
                            } else if (name) {
                                entriesToStore.push({ name: name, value: val });
                            }
                        });

                        var hasCustomResponseHandler = handlers && typeof handlers.onResponse === "function";
                        if (hasCustomResponseHandler) {
                            if (lookupTypeMatches.length !== 1 || lookupTypeMatches[0] !== key) {
                                throw new Error("APCache lookup type mismatch");
                            }
                        }

                        for (var j = 0; j < entriesToStore.length; j++) {
                            self.put(entriesToStore[j].name, entriesToStore[j].value);
                        }

                        if (failuresValue !== null) {
                            showApCacheFailureBanner(failuresValue);
                        }

                        if (mapping && typeof mapping.onStoreInCache === "function") {
                            mapping.onStoreInCache(key);
                        }

                        var responseLookupType = lookupTypeMatches.length === 1 ? lookupTypeMatches[0] : key;
                        if (hasCustomResponseHandler) {
                            handlers.onResponse(responseLookupType);
                        } else if (mapping && typeof mapping.onCacheResponse === "function") {
                            mapping.onCacheResponse(responseLookupType);
                        } else if (typeof self.defaultCacheResponseHandler === "function") {
                            self.defaultCacheResponseHandler(responseLookupType);
                        }
                    } catch (err) {
                        if (handlers && typeof handlers.onError === "function") {
                            handlers.onError(null, "parsererror", err);
                            return;
                        }
                        throw err;
                    }
                },
                error: function (xhr, textStatus, errorThrown) {
                    if (!isRequestCurrent()) {
                        notifyStale();
                        return;
                    }
                    if (handlers && typeof handlers.onError === "function") {
                        handlers.onError(xhr, textStatus, errorThrown);
                    } else if (typeof self.defaultCacheResponseErrorHandler === "function") {
                        self.defaultCacheResponseErrorHandler(xhr, textStatus, errorThrown);
                    }
                }
            };

            if (typeof timeoutMillis === "number") {
                ajaxOptions.timeout = timeoutMillis;
            }

            jQuery.ajax(ajaxOptions);
            return null;
        }
    };

    return cache;
}
