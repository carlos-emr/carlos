/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
/* global CarlosAjax */
var RxProfileLoader = (function () {
    'use strict';
    var views = {
        current: [''],
        all: ['show=all'],
        active: ['status=active'],
        inactive: ['status=inactive'],
        longTermAcute: ['longTermOnly=true&heading=Long%20Term%20Meds', 'longTermOnly=acute&heading=Acute'],
        // Each row has one set of controls keyed by drug ID. External
        // medications have their own section regardless of term or status.
        combined: ['drugLocation=internal&longTermOnly=true&heading=Long%20Term%20Meds',
            'drugLocation=internal&longTermOnly=acute&heading=Acute&status=active',
            'drugLocation=internal&longTermOnly=acute&heading=Inactive&status=inactive',
            'heading=External&drugLocation=external']
    };

    function create(options) {
        var selected = 'current';
        var generation = 0;
        var pending = [];
        var index = 0;
        var busy = false;
        var active = null;

        function next() {
            if (busy || index >= pending.length) return;
            busy = true;
            var requestGeneration = generation;
            var requestIndex = index;
            var query = pending[index];
            var settled = false;
            function complete(transport) {
                if (settled) return;
                settled = true;
                busy = false;
                active = null;
                // Updater has already inserted this response. A newer selection
                // stays hidden and replaces it before any result is displayed.
                if (requestGeneration !== generation) {
                    next();
                    return;
                }
                if (!(transport && transport.status >= 200 && transport.status < 300) || transport.updateSucceeded !== true) {
                    pending = [];
                    options.failed();
                    options.loading(false);
                    return;
                }
                index++;
                if (index < pending.length) next();
                else options.loading(false);
            }
            try {
                var xhr = options.updater({success: 'drugProfile'}, options.url
                    + (query ? '?' + query : ''), {
                    method: 'get',
                    parameters: {demographicNo: options.demographicNo, rand: Math.random()},
                    insertion: requestIndex ? 'bottom' : undefined,
                    evalScripts: true,
                    // CarlosAjax calls onSuccess before it inserts the response and runs scripts.
                    // Reject redirects and truncated sections so completion clears the entire list.
                    onSuccess: function (transport) {
                        var html = transport.responseText;
                        transport.responseText = null;
                        var expected = new URL(options.url, window.location.href);
                        var actual = new URL(transport.responseURL);
                        if (actual.origin === expected.origin && actual.pathname === expected.pathname
                                && html?.trimEnd().endsWith('<!-- carlosrx-profile-complete -->')) {
                            transport.responseText = html;
                        }
                    },
                    onComplete: complete
                });
                // CarlosAjax reports network errors through onComplete, but its
                // XHR has no default timeout/abort callback. Do not strand the queue.
                if (xhr && !settled) {
                    active = {xhr: xhr, complete: complete};
                    xhr.timeout = 30000;
                    xhr.ontimeout = xhr.onabort = function () { complete({status: 0}); };
                }
            } catch (error) {
                // Use the same failure and queue cleanup as a transport timeout.
                complete({status: 0});
            }
        }

        function select(view) {
            if (!Object.hasOwn(views, view)) throw new Error('Unknown drug profile view');
            selected = view;
            generation++;
            pending = views[view];
            index = 0;
            options.loading(true);
            if (active && typeof active.xhr.abort === 'function') {
                var stale = active;
                // Detach the updater's load handler before aborting so a stale
                // response cannot insert markup into the replacement view.
                stale.xhr.onload = stale.xhr.onerror = stale.xhr.ontimeout = stale.xhr.onabort = null;
                try { stale.xhr.abort(); }
                finally { stale.complete({status: 0}); }
            }
            next();
        }
        return {select: select, refresh: function () { select(selected); }};
    }
    return {create: create};
}());
if (typeof module !== 'undefined' && module.exports) module.exports = RxProfileLoader;
