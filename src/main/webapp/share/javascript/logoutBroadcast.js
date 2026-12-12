/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function (settings) {
    'use strict';
    if (window.__carlosLogoutActive) return;
    window.__carlosLogoutActive = true;

    const context = settings.contextPath;
    const timeout = Number(settings.inactivityMinutes) * 60000;
    let lastOk = Date.now();
    let done = false;
    let channel;
    try {
        channel = new BroadcastChannel('carlos_logout');
        channel.onmessage = event => {
            if (event.data === 'logout') logout(false);
        };
    } catch (error) {
        // The storage event below also works without BroadcastChannel.
    }
    window.addEventListener('storage', event => {
        if (event.key === 'carlos_logout_signal') logout(false);
    });

    // A response owned by the previous page lifetime must not log out a restored page.
    function lifetime() {
        return {retired: false, controller: typeof AbortController === 'function' ? new AbortController() : null};
    }
    let page = lifetime();
    window.addEventListener('pagehide', () => {
        page.retired = true;
        page.controller?.abort();
    });
    window.addEventListener('pageshow', () => {
        if (page.retired) page = lifetime();
    });
    setInterval(async function heartbeat() {
        const owner = page;
        if (done || owner.retired) return;
        if (Date.now() - lastOk > timeout) {
            logout(true);
            return;
        }
        try {
            const response = await fetch(context + '/status/SessionHeartbeat?autoRefresh=true',
                owner.controller ? {signal: owner.controller.signal} : {});
            if (owner.retired) return;
            if (response.status === 401 || response.status === 403) logout(true);
            if (!response.ok) return;
            const data = await response.json();
            if (owner.retired) return;
            if (data?.valid === true) lastOk = Date.now();
            if (data?.valid === false) logout(true);
        } catch (error) {
            if (!owner.retired) console.warn('CARLOS session heartbeat error:', error);
        }
    }, 60000);

    function logout(broadcast) {
        if (done) return;
        done = true;
        if (broadcast) {
            try {
                channel?.postMessage('logout');
            } catch (error) {
                console.warn('CARLOS logout broadcast failed:', error);
            }
            try {
                localStorage.setItem('carlos_logout_signal', String(Date.now()));
                localStorage.removeItem('carlos_logout_signal');
            } catch (error) {
                console.warn('CARLOS logout localStorage failed:', error);
            }
        }
        const overlay = document.createElement('div');
        overlay.style.cssText = 'position:fixed;inset:0;background:#fff;z-index:999999;display:flex;' +
            'align-items:center;justify-content:center;font-family:sans-serif;font-size:1.5em;color:#333;';
        overlay.textContent = settings.logoutMessage;
        document.body?.appendChild(overlay);
        setTimeout(() => { window.location.href = context + '/index'; }, 500);
        window.close();
    }
})(document.currentScript.dataset);
