/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
var _i18n = document.currentScript.dataset;

/**
 * Sets initial focus on the group number field for quick editing.
 */
function setfocus() {
    document.UPDATEPRE.mygroup_no.focus();
    document.UPDATEPRE.mygroup_no.select();
}

// Ensure initial focus is applied once the DOM is ready
document.addEventListener('DOMContentLoaded', function () {
    if (document.UPDATEPRE && document.UPDATEPRE.mygroup_no) {
        setfocus();
    }
});
/**
 * Validates schedule parameters before form submission.
 * Ensures start < end, values are numeric, and period fits within the range.
 * Also enforces server-side 120-minute maximum to prevent confusing UX.
 * @returns {boolean} true if validation passes, false to prevent submission
 */
function checkTypeInAll() {
    var s = Number.parseInt(document.UPDATEPRE.start_hour.value, 10);
    var e = Number.parseInt(document.UPDATEPRE.end_hour.value, 10);
    var i = Number.parseInt(document.UPDATEPRE.every_min.value, 10);

    // All three schedule fields must be valid numbers
    if (Number.isNaN(s) || Number.isNaN(e) || Number.isNaN(i)) {
        alert(_i18n.schedInvalidNumbers);
        return false;
    }
    // End hour must be within 24-hour range
    if (e >= 24) {
        alert(_i18n.endHourRange);
        return false;
    }
    // Start must come before end
    if (s >= e) {
        alert(_i18n.startBeforeEnd);
        return false;
    }
    // Period must be positive and fit within the hour range
    if (i <= 0 || i > (e - s) * 60) {
        alert(_i18n.periodInvalid);
        return false;
    }
    // Enforce server-side 120-minute maximum to match backend validation
    if (i > 120) {
        alert(_i18n.periodMax120);
        // Allow submission - server will clamp the value and notify user
        return true;
    }
    return true;
}

/**
 * Submits a quick link action (add/remove) via POST form.
 * @param {string} action - The action to perform ('add' or 'remove')
 * @param {string} name - The quick link name
 * @param {string} url - The quick link URL; always submitted, or an empty string when falsy
 */
function submitQuickLinkAction(action, name, url) {
    var form = document.getElementById('quickLinkActionForm');
    form.elements.namedItem('action').value = action;
    form.elements.namedItem('name').value = name;
    form.elements.namedItem('url').value = url || '';
    form.submit();
}

/**
 * Adds a quick link by submitting to the quick links action JSP via POST.
 * Quick links appear on the appointment screen for fast access to URLs.
 */
function addQuickLink() {
    var nameInput = document.UPDATEPRE.quickLinkName;
    var urlInput = document.UPDATEPRE.quickLinkUrl;
    var name = nameInput.value.trim();
    var url = urlInput.value.trim();
    if (!name || !url) {
        alert(_i18n.quickLinkRequired);
        return;
    }
    // Counted in characters, as the database does. The server refuses the same lengths.
    if (Array.from(name).length > Number(nameInput.dataset.longest)
            || Array.from(url).length > Number(urlInput.dataset.longest)) {
        alert(_i18n.quickLinkTooLong);
        return;
    }
    if (!confirm(_i18n.quickLinkNavigate)) {
        return;
    }
    submitQuickLinkAction('add', name, url);
}

/**
 * Closes the preferences window/tab. Tries window.close() first (works when
 * opened as a popup), falls back to browser history, then to the main provider page.
 */
function closePreferences() {
    try { window.close(); } catch(e) { console.warn('Could not close window:', e.message); }
    setTimeout(function() {
        if (!window.closed) {
            if (history.length > 1) {
                history.back();
            } else {
                location.href = _i18n.base + '/provider/providercontrol';
            }
        }
    }, 150);
}

// ── Auto-save listeners ───────────────────────────────────────────────
// These two fields save immediately on change without requiring the main
// form submission, using fetch() with CSRF token.

function flashAutoSave(el, success) {
    el.style.borderColor = success ? '#00A488' : '#dc3545';
    if (success) {
        setTimeout(function() { el.style.borderColor = ''; }, 1500);
    }
    // On failure the red border stays until the user interacts with the field again
}

/**
 * Checks whether a fetch response looks like a valid save response (not a
 * session-expired login redirect page). Returns false if the response body
 * contains HTML that looks like a full page (e.g., a login redirect).
 */
function isValidAutoSaveResponse(status, body) {
    if (status !== 200) return false;
    var text = (body || '').trim();
    if (text.indexOf('<html') !== -1 || text.indexOf('login') !== -1) return false;
    return true;
}

// Rx Interaction Warning Level - saves via dedicated endpoint
(function() {
    var el = document.getElementById('rxInteractionWarningLevel');
    var previousValue = el.value;
    el.addEventListener('focus', function() { previousValue = this.value; });
    el.addEventListener('change', function() {
        var self = this;
        var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        var csrfToken = csrfEl ? csrfEl.value : '';
        fetch(_i18n.base + '/provider/rxInteractionWarningLevel', {
            method: 'POST',
            credentials: 'same-origin',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded',
                'X-Requested-With': 'XMLHttpRequest',
                'CSRF-TOKEN': csrfToken
            },
            body: 'method=update&value=' + encodeURIComponent(self.value)
        }).then(function(r) {
            return r.text().then(function(body) {
                if (isValidAutoSaveResponse(r.status, body)) {
                    flashAutoSave(self, true);
                    previousValue = self.value;
                } else {
                    console.error('Rx interaction warning level: unexpected response (possible session expiry)');
                    self.value = previousValue;
                    flashAutoSave(self, false);
                    alert(_i18n.rxWarnSession);
                }
            });
        }).catch(function(err) {
            console.error('Failed to save rx interaction warning level:', err);
            self.value = previousValue;
            flashAutoSave(self, false);
            alert(_i18n.rxWarnRetry);
        });
    });
})();

// ── Dx Code Search Modal ─────────────────────────────────────────────
// Loads billingDigSearch.jsp in an iframe when the modal opens.
// Register before loading the iframe: a single search result selects during document parsing.
var dxSearchModalShown = false;
var dxSearchSelectionPending = false;
function selectDefaultDiagnosticCode(file) {
    if (typeof file !== 'string' || !file) return;
    document.getElementById('dxCode').value = file.split('|')[0];
    var modal = bootstrap.Modal.getInstance(document.getElementById('dxSearchModal'));
    if (dxSearchModalShown) {
        if (modal) modal.hide();
    } else {
        // Bootstrap ignores hide() while a fading modal is opening.
        dxSearchSelectionPending = true;
    }
}

document.getElementById('dxSearchModal').addEventListener('shown.bs.modal', function() {
    dxSearchModalShown = true;
    if (dxSearchSelectionPending) {
        dxSearchSelectionPending = false;
        var modal = bootstrap.Modal.getInstance(this);
        if (modal) modal.hide();
    }
});

document.getElementById('dxSearchModal').addEventListener('show.bs.modal', function() {
    dxSearchModalShown = false;
    dxSearchSelectionPending = false;
    var code = document.getElementById('dxCode').value;
    document.getElementById('dxSearchFrame').src = _i18n.base + '/billing/CA/ON/ViewBillingDigSearch?name='
        + encodeURIComponent(code) + '&search=';
});

document.getElementById('dxSearchModal').addEventListener('hidden.bs.modal', function() {
    dxSearchModalShown = false;
    dxSearchSelectionPending = false;
    document.getElementById('dxSearchFrame').src = 'about:blank';
});

document.forms.UPDATEPRE.addEventListener('submit', function (event) {
    if (!checkTypeInAll()) event.preventDefault();
});
document.querySelectorAll('[data-remove-quick-link]').forEach(button => {
    button.addEventListener('click', () => submitQuickLinkAction('remove', button.dataset.removeQuickLink, ''));
});
document.querySelector('[data-pref-action="addQuickLink"]')?.addEventListener('click', addQuickLink);
document.querySelector('[data-pref-action="closePreferences"]')?.addEventListener('click', closePreferences);
document.getElementById('chartspace_template')?.addEventListener('click', function () {
    window.open(this.dataset.templateUrl, 'chartspaceTemplate', 'width=1400,height=900,resizable=yes,scrollbars=yes');
});
