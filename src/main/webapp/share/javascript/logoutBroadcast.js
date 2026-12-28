/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function (settings) {
    'use strict';
    if (window.__carlosLogoutActive) return;
    window.__carlosLogoutActive = true;

    const context = settings.contextPath || '';
    const timeout = Number(settings.inactivityMinutes) * 60000;
    const POLL_INTERVAL_MS = 60000;
    const LEASE_TTL_MS = POLL_INTERVAL_MS + 15000;
    // Shorter than the interval: a check that gets no answer is over before the next one is due.
    const POLL_LIMIT_MS = 30000;
    const tabId = String(Date.now()) + ':' + Math.random().toString(36).slice(2);
    const hbChannelName = 'carlos_hb:' + context;
    const lockName = 'carlos_hb_lock:' + context;
    const leaderKey = 'carlos_hb_leader:' + context;
    const peerOkKey = 'carlos_hb_ok:' + context;

    let lastOk = Date.now();
    let done = false;
    let holdsLock = false;
    let releaseLock = null;
    let lockElectionActive = false;

    function storageAvailable() {
        try {
            return typeof localStorage !== 'undefined'
                && typeof localStorage.getItem === 'function'
                && typeof localStorage.setItem === 'function'
                && typeof localStorage.removeItem === 'function';
        } catch (error) {
            return false;
        }
    }

    let channel;
    try {
        channel = new BroadcastChannel('carlos_logout');
        channel.onmessage = event => {
            if (event.data === 'logout') logout(false);
        };
    } catch (error) {
        // The storage event below also works without BroadcastChannel.
    }

    let hbChannel;
    try {
        hbChannel = new BroadcastChannel(hbChannelName);
        hbChannel.onmessage = event => {
            const msg = event.data;
            if (!msg || typeof msg !== 'object') return;
            if (msg.type === 'heartbeat_ok' && typeof msg.ts === 'number' && Number.isFinite(msg.ts)) {
                recordPeerOk(msg.ts);
            }
        };
    } catch (error) {
        // Fall back to storage coordination or standalone polling when unavailable.
    }

    // Followers advance lastOk ONLY on a genuine heartbeat_ok emitted after a 200 OK {valid: true}
    // response — never on a leader-lease tick or tab focus alone.
    function recordPeerOk(ts) {
        const clamped = Math.min(ts, Date.now());
        if (clamped > lastOk) lastOk = clamped;
    }

    function readStoredPeerOk() {
        if (!storageAvailable()) return 0;
        try {
            const raw = localStorage.getItem(peerOkKey);
            const parsed = raw ? Number(raw) : 0;
            return Number.isFinite(parsed) && parsed > 0 ? Math.min(parsed, Date.now()) : 0;
        } catch (error) {
            return 0;
        }
    }

    function publishHeartbeatOk(ts) {
        lastOk = ts;
        try {
            hbChannel?.postMessage({type: 'heartbeat_ok', ts: ts});
        } catch (error) {
            // Optional peer notification.
        }
        if (storageAvailable()) {
            try {
                localStorage.setItem(peerOkKey, String(ts));
            } catch (error) {
                // Quota or SecurityError; failover still works via direct polling.
            }
        }
    }

    function releaseLeaderLock() {
        holdsLock = false;
        if (releaseLock) {
            const finish = releaseLock;
            releaseLock = null;
            finish();
        }
    }

    function clearHeartbeatCoordination(clearStorage) {
        releaseLeaderLock();
        if (clearStorage && storageAvailable()) {
            try {
                localStorage.removeItem(leaderKey);
            } catch (error) {
                // Ignore storage errors during logout.
            }
            try {
                localStorage.removeItem(peerOkKey);
            } catch (error) {
                // Ignore storage errors during logout.
            }
        }
        try {
            hbChannel?.close();
        } catch (error) {
            // Ignore close errors.
        }
    }

    function requestLeaderLock() {
        if (done || page.retired || lockElectionActive) return;
        try {
            if (typeof navigator === 'undefined' || !navigator.locks || typeof navigator.locks.request !== 'function') {
                return;
            }
            lockElectionActive = true;
            navigator.locks.request(lockName, () => {
                if (done || page.retired) {
                    return;
                }
                holdsLock = true;
                return new Promise(resolve => {
                    releaseLock = resolve;
                });
            }).catch(() => {
                // SecurityError or AbortError: fall back to lease / standalone polling.
            }).finally(() => {
                holdsLock = false;
                releaseLock = null;
                lockElectionActive = false;
            });
        } catch (error) {
            lockElectionActive = false;
            holdsLock = false;
        }
    }

    function tryAcquireStorageLease(now) {
        if (!storageAvailable()) return true;
        try {
            const raw = localStorage.getItem(leaderKey);
            if (raw) {
                const parsed = JSON.parse(raw);
                if (parsed && parsed.id !== tabId && typeof parsed.exp === 'number' && parsed.exp > now) {
                    return false;
                }
            }
            localStorage.setItem(leaderKey, JSON.stringify({id: tabId, exp: now + LEASE_TTL_MS}));
            const confirm = localStorage.getItem(leaderKey);
            if (!confirm) return true;
            const confirmed = JSON.parse(confirm);
            return Boolean(confirmed && confirmed.id === tabId);
        } catch (error) {
            // SecurityError / storage blocked: fall back cleanly to standalone polling.
            return true;
        }
    }

    window.addEventListener('storage', event => {
        if (event.key === 'carlos_logout_signal') {
            logout(false);
            return;
        }
        if (event.key === peerOkKey && event.newValue) {
            const parsed = Number(event.newValue);
            if (Number.isFinite(parsed) && parsed > 0) {
                recordPeerOk(parsed);
            }
        }
    });

    // A response owned by the previous page lifetime must not log out a restored page.
    function lifetime() {
        return {retired: false, polling: false, controller: null};
    }
    let page = lifetime();
    window.addEventListener('pagehide', () => {
        page.retired = true;
        page.controller?.abort();
        releaseLeaderLock();
        if (storageAvailable()) {
            try {
                const raw = localStorage.getItem(leaderKey);
                if (raw && JSON.parse(raw)?.id === tabId) {
                    localStorage.removeItem(leaderKey);
                }
            } catch (error) {
                // Ignore storage errors on pagehide.
            }
        }
    });
    window.addEventListener('pageshow', () => {
        if (page.retired) {
            page = lifetime();
            requestLeaderLock();
        }
    });

    requestLeaderLock();

    setInterval(async function heartbeat() {
        const owner = page;
        if (done || owner.retired) return;

        const now = Date.now();
        recordPeerOk(readStoredPeerOk());
        const canCoordinate = Boolean(hbChannel || storageAvailable());
        const isLeader = !canCoordinate || holdsLock || (!lockElectionActive && tryAcquireStorageLease(now));
        // Timers can fire together, before the leader's first or next response. Allow one poll
        // plus response time from page load or the latest confirmed success, never a lease renewal.
        const elapsed = now - lastOk;
        if (!isLeader && elapsed < LEASE_TTL_MS && elapsed <= timeout) return;

        // Check the server before timing out, including on takeover of an expired lease.
        // A hung request must still fail closed during a prolonged outage.
        if (owner.polling) {
            if (elapsed > timeout) logout(true);
            return;
        }

        owner.polling = true;
        // Without a limit, one lost answer stops every later check, and a short inactivity limit then
        // signs out a session the server still holds.
        const controller = typeof AbortController === 'function' ? new AbortController() : null;
        owner.controller = controller;
        const pollLimit = setTimeout(() => controller?.abort(), POLL_LIMIT_MS);
        try {
            const response = await fetch(context + '/status/SessionHeartbeat?autoRefresh=true',
                {signal: controller?.signal});
            if (done || owner.retired) return;
            // A filter that sends this request on to the sign-out page says the same as an idle answer.
            if (response.redirected && /\/(?:logoutPage|index)(?:[?#;]|$)/.test(response.url)) endSession();
            if (response.status === 401 || response.status === 403) logout(true);
            if (done || !response.ok) return;
            const data = await response.json();
            if (done || owner.retired) return;
            if (response.status === 200 && data?.valid === true) publishHeartbeatOk(Date.now());
            if (data?.valid === false && data.idle === true) endSession();
            if (data?.valid === false) logout(true);
        } catch (error) {
            if (!owner.retired) console.warn('CARLOS session heartbeat error:', error);
        } finally {
            clearTimeout(pollLimit);
            owner.polling = false;
            if (!done && !owner.retired && Date.now() - lastOk > timeout) logout(true);
        }
    }, POLL_INTERVAL_MS);

    // The server still holds this session and would turn the next sign-in away. The sign-out page ends it and
    // tells the other windows, so this window goes there and is not closed first.
    function endSession() {
        if (done) return;
        done = true;
        clearHeartbeatCoordination(true);
        cover();
        window.location.href = context + '/logoutPage';
    }

    function logout(broadcast) {
        if (done) return;
        done = true;
        clearHeartbeatCoordination(broadcast);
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
        cover();
        setTimeout(() => { window.location.href = context + '/index'; }, 500);
        window.close();
    }

    function cover() {
        const overlay = document.createElement('div');
        overlay.style.cssText = 'position:fixed;inset:0;background:#fff;z-index:999999;display:flex;' +
            'align-items:center;justify-content:center;font-family:sans-serif;font-size:1.5em;color:#333;';
        overlay.textContent = settings.logoutMessage;
        document.body?.appendChild(overlay);
    }
})(document.currentScript.dataset);
