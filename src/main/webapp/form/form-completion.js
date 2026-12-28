/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
(function (root) {
    'use strict';

    function patientId(value) {
        if ((typeof value !== 'string' && typeof value !== 'number') || !/^\d{1,10}$/.test(String(value))) return null;
        var number = Number(value);
        return number > 0 && number <= 2147483647 ? String(number) : null;
    }

    function isOwnChart(opener, patient) {
        var identities = [];
        ['demographicNo', 'demographic_no'].forEach(function (name) {
            if (typeof opener[name] !== 'undefined') identities.push(opener[name]);
        });
        if (opener.encounterConfig) identities.push(opener.encounterConfig.demographicNo);
        var address = new URL(opener.location.href);
        ['demographicNo', 'demographic_no'].forEach(function (name) {
            address.searchParams.getAll(name).forEach(function (value) { identities.push(value); });
        });
        opener.document.querySelectorAll('input[type="hidden"][name="demographicNo"], input[type="hidden"][name="demographic_no"]')
            .forEach(function (field) { identities.push(field.value); });
        // A popup may outlive navigation of its opener. Every available identity must agree;
        // neither a stale global nor a hidden field alone can override the current URL.
        return identities.length > 0 && identities.every(function (value) { return patientId(value) === patient; });
    }

    function refreshPanel(opener, patient, context, panel, completed) {
        if (!opener.document.getElementById(panel)) return;
        if (typeof opener.loadDiv !== 'function' || typeof context !== 'string') {
            completed(false);
            return;
        }
        var route = panel === 'forms' ? 'displayForms' : 'displayMeasurements';
        var url = new URL(context + '/encounter/' + route, opener.location.href);
        if (url.origin !== opener.location.origin) {
            completed(false);
            return;
        }
        url.searchParams.set('demographicNo', patient);
        url.searchParams.set('cmd', panel);
        // Match the chart's normal collapsed view of the first six entries.
        url.searchParams.set('numToDisplay', '6');
        if (opener.Colour && opener.Colour[panel]) url.searchParams.set('hC', opener.Colour[panel]);
        // loadDiv returns false even on dispatch. Its fourth argument reports the outcome.
        opener.loadDiv(panel, url.href, 0, completed);
    }

    function refreshChart(opener, patient, onFailure) {
        if (opener.location.pathname.endsWith('/encounter/ViewFormlist')) {
            opener.location.reload();
            return true;
        }
        var context = typeof opener.ctx === 'string' ? opener.ctx : opener.encounterConfig && opener.encounterConfig.ctx;
        var dispatching = true;
        var failed = false;
        function completed(ok) {
            if (ok !== false || failed) return;
            failed = true;
            if (!dispatching && typeof onFailure === 'function') onFailure();
        }
        ['forms', 'measurements'].forEach(function (panel) {
            try {
                refreshPanel(opener, patient, context, panel, completed);
            } catch (ignored) {
                // Still try the other panel. The form has already been saved.
                completed(false);
            }
        });
        dispatching = false;
        return !failed;
    }

    // No matching chart is a no-op. Return false for an immediate failure so the
    // caller can combine its notices. Report a later failure at most once.
    function refreshEncounterForms(formWindow, demographicNo, onFailure) {
        try {
            var patient = patientId(demographicNo);
            var opener = formWindow.opener;
            if (!patient || !opener || opener.closed || !isOwnChart(opener, patient)) return undefined;
        } catch (ignored) {
            return undefined; // Closed, cross-origin or navigated opener.
        }
        try {
            return refreshChart(opener, patient, onFailure);
        } catch (ignored) {
            return false;
        }
    }

    // Capture the editor before the popup waits for the trailing logout script.
    // A WindowProxy alone survives navigation, even between visits for the same patient.
    function encounterTarget(popup) {
        try {
            var opener = popup.opener;
            if (!opener || opener.closed) return null;
            var doc = opener.document;
            return {
                document: doc,
                url: opener.location.href,
                modern: doc.querySelector('textarea[name="caseNote_note"]'),
                legacy: doc.querySelector('form[name="encForm"] textarea[name="enTextarea"]'),
                visit: JSON.stringify(Array.from(doc.querySelectorAll('input[name="noteId"], input[name="appointmentNo"]'),
                    function (input) { return input.value; }))
            };
        } catch (ignored) {
            return null;
        }
    }

    function completeEncounterForm(completionWindow, demographicNo, text, expected) {
        var keepOpen = typeof text === 'string' && text.length > 0;
        var refreshing = true;
        try {
            var patient = patientId(demographicNo);
            var opener = completionWindow.opener;
            if (!patient || !opener || opener.closed || !isOwnChart(opener, patient)) return;
            var target = encounterTarget(completionWindow);
            if (!target || (expected !== undefined && (!expected || expected.document !== target.document ||
                    expected.url !== target.url || expected.visit !== target.visit ||
                    expected.modern !== target.modern || expected.legacy !== target.legacy))) return;
            var modernEditor = target.modern;
            var editor = modernEditor || target.legacy;
            if (keepOpen) {
                // The form has already been saved. Keep its reference available until the
                // intended editor actually receives it, including during an asynchronous save.
                var inserted = function (target) {
                    keepOpen = false;
                    target.dispatchEvent(new opener.Event('input', {bubbles: true}));
                    target.dispatchEvent(new opener.Event('change', {bubbles: true}));
                    target.scrollTop = target.scrollHeight;
                    if (!refreshing) completionWindow.close();
                };
                if (editor && !editor.readOnly) {
                    if (modernEditor && typeof opener.pasteToEncounterNote === 'function') {
                        opener.pasteToEncounterNote(text, editor, inserted);
                    } else if (!editor.disabled) {
                        editor.value += '\n' + text;
                        inserted(editor);
                    }
                }
            }
            refreshChart(opener, patient);
        } catch (ignored) {
            // The opener may have closed or navigated while the form was saving.
        } finally {
            refreshing = false;
            if (keepOpen) {
                completionWindow.document.getElementById('encounterFormReference').value = text;
                completionWindow.document.getElementById('encounterFormRecovery').hidden = false;
            } else {
                try { completionWindow.close(); } catch (ignored) { /* Already closed. */ }
            }
        }
    }

    if (typeof module === 'object' && module.exports) module.exports = {encounterTarget: encounterTarget, completeEncounterForm: completeEncounterForm, refreshEncounterForms: refreshEncounterForms};
    else {
        root.encounterTarget = encounterTarget;
        root.completeEncounterForm = completeEncounterForm;
        root.refreshEncounterForms = refreshEncounterForms;
    }
}(typeof window === 'undefined' ? globalThis : window));
