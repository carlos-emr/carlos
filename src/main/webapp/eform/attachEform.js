// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
// Notify the letter only after the existing transaction has returned its exact
// success response. Leave standalone pickers on their native POST path.
(function () {
    const form = document.querySelector('form[action="../eform/attachDoc"]');
    if (!form || !window.opener || typeof window.opener.letterAttachmentsSaved !== 'function') return;
    const submit = form.querySelector('[type=submit]');
    const status = document.getElementById('attachmentStatus');
    form.addEventListener('submit', async event => {
        event.preventDefault();
        if (submit.disabled) return;
        submit.disabled = true;
        const data = new FormData(form);
        try {
            const response = await fetch(form.action, {method: 'POST', body: new URLSearchParams(data)});
            if (!response.ok || response.redirected || (await response.text()).trim() !== 'ok') throw new Error();
        } catch {
            status.textContent = 'Could not confirm the attachments. Reopen the picker and check the selection.';
            submit.disabled = false;
            return;
        }
        document.body.textContent = 'ok';
        if (window.opener && !window.opener.closed) window.opener.letterAttachmentsSaved(window, data);
    });
})();
