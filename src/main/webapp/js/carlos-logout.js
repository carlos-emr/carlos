// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
(function () {
    if (window.__carlosLogoutActive) return;
    window.__carlosLogoutActive = true;
    var cp = document.currentScript.dataset.contextPath;
    var ilMs = Number(document.currentScript.dataset.minutes) * 60000;
    var lastOk = Date.now();
    var loginUrl = cp + '/index';
    var done = false;
    var logoutMsg = document.currentScript.dataset.message;
    var bc;
    try {
        bc = new BroadcastChannel('carlos_logout');
    } catch (e) {}
    if (bc) {
        bc.onmessage = function (e) {
            if (e.data === 'logout') hL();
        };
    }
    window.addEventListener('storage', function (e) {
        if (e.key === 'carlos_logout_signal') hL();
    });
    function heartbeatLifetime() {
        return { retired: false, controller: typeof AbortController === 'function' ? new AbortController() : null };
    }
    var heartbeatPage = heartbeatLifetime();
    window.addEventListener('pagehide', function () {
        heartbeatPage.retired = true;
        if (heartbeatPage.controller) heartbeatPage.controller.abort();
    });
    window.addEventListener('pageshow', function () {
        if (heartbeatPage.retired) heartbeatPage = heartbeatLifetime();
    });
    setInterval(function () {
        var owner = heartbeatPage,
            signal = owner.controller && owner.controller.signal;
        if (done || owner.retired) return;
        if (Date.now() - lastOk > ilMs) {
            bL();
            return;
        }
        fetch(cp + '/status/SessionHeartbeat?autoRefresh=true', signal ? { signal: signal } : {})
            .then(function (r) {
                if (r.ok) return r.json();
                if (r.status === 401 || r.status === 403) {
                    bL();
                    return null;
                }
                return null;
            })
            .then(function (d) {
                if (!d) return;
                if (d.valid === true) lastOk = Date.now();
                if (d.valid === false) bL();
            })
            .catch(function (err) {
                if (owner.retired && err && (err.name === 'AbortError' || (!signal && err.name === 'TypeError')))
                    return;
                if (typeof console !== 'undefined' && console.warn)
                    console.warn('CARLOS session heartbeat error:', err);
            });
    }, 60000);
    function bL() {
        if (done) return;
        done = true;
        if (bc) {
            try {
                bc.postMessage('logout');
            } catch (e) {
                if (typeof console !== 'undefined') console.warn('CARLOS logout broadcast failed:', e);
            }
        }
        try {
            localStorage.setItem('carlos_logout_signal', '' + Date.now());
        } catch (e) {
            if (typeof console !== 'undefined') console.warn('CARLOS logout localStorage failed:', e);
        }
        try {
            localStorage.removeItem('carlos_logout_signal');
        } catch (e) {}
        dL();
    }
    function hL() {
        if (done) return;
        done = true;
        dL();
    }
    function dL() {
        try {
            var ov = document.createElement('div');
            ov.style.cssText =
                'position:fixed;top:0;left:0;right:0;bottom:0;background:#fff;z-index:999999;display:flex;align-items:center;justify-content:center;font-family:sans-serif;font-size:1.5em;color:#333;';
            ov.textContent = logoutMsg;
            document.body.appendChild(ov);
        } catch (e) {}
        try {
            window.close();
        } catch (e) {}
        setTimeout(function () {
            window.location.href = loginUrl;
        }, 500);
    }
})();
