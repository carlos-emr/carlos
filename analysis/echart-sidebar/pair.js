// SPDX-License-Identifier: AGPL-3.0-or-later
// Only intercept the initial two adjacent sends. Refresh and retry use the original URL.
function labRequest(state, div, retry, url, options) {
    if (window.labMode !== 'group' || state.scheduled || retry ||
        !['unresolvedIssues', 'resolvedIssues'].includes(div)) {
        return CarlosAjax.request(url, options);
    }
    const handle = new EventTarget();
    handle.abort = () => {
        handle.cancelled = true;
        handle.dispatchEvent(new Event('abort'));
    };
    if (!state.pair) {
        state.pair = [];
        queueMicrotask(() => {
            const parts = state.pair.filter(part => !part.handle.cancelled);
            delete state.pair;
            const finish = (part, response) => {
                if (part.handle.cancelled) return;
                try {
                    if (response.status === 200) part.options.onSuccess(response);
                } catch {
                    // requestNavbarColumn has marked this panel failed. Finish its sibling.
                } finally {
                    part.options.onComplete(response);
                }
            };
            const [first, second] = parts;
            const sameContext = key => new URLSearchParams(first.options.postBody).get(key)
                === new URLSearchParams(second.options.postBody).get(key);
            if (parts.length !== 2 || first.div !== 'unresolvedIssues' || second.div !== 'resolvedIssues'
                || !['demographicNo', 'appointmentNo', 'chartContext'].every(sameContext)) {
                // A preference may hide one box. Send each remaining original request once.
                for (const part of parts) {
                    try {
                        CarlosAjax.request(part.url, {
                            method: 'post', postBody: part.options.postBody,
                            onComplete: response => finish(part, response)
                        });
                    } catch {
                        finish(part, {status: 0, networkError: true});
                    }
                }
                return;
            }
            try {
                CarlosAjax.request(first.url, {
                    method: 'post', postBody: first.options.postBody,
                    requestHeaders: {'X-Pair': new URL(second.url, location.href).searchParams.get('hC')},
                    onComplete(response) {
                        const results = response.status === 200 && response.responseJSON;
                        parts.forEach((part, i) => {
                            const item = Array.isArray(results) && results[i];
                            finish(part, item && typeof item.responseText === 'string'
                                ? item : {status: 0, networkError: true});
                        });
                    }
                });
            } catch {
                for (const part of parts) finish(part, {status: 0, networkError: true});
            }
        });
    }
    state.pair.push({div, handle, url, options});
    return handle;
}
