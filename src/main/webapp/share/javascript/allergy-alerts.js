/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later. */
(function (root) {
    'use strict';
    function render(document, id, result) {
        var cell = document.getElementById('alleg_' + id);
        var container = document.getElementById('alleg_tbl_' + id);
        if (!cell || !container) return; // The prescription may have been removed during the request.
        cell.textContent = '';
        function line(text, color, severe) {
            var row = document.createElement('span');
            row.style.display = 'block';
            row.style.color = color;
            if (severe) row.style.fontWeight = 'bold';
            row.textContent = text;
            cell.appendChild(row);
        }
        function details(allergy) {
            return allergy.DESCRIPTION + ' Reaction: ' + (allergy.reaction.trim() || 'not recorded')
                + ' Severity: ' + (allergy.severity || 'Unknown');
        }
        if (result && result.pending) {
            line('Checking allergies…', '#754900');
        } else if (result && result.disabled) {
            line('Allergy checking is disabled. Review the patient’s allergies before prescribing.', '#754900');
        } else if (!result || !Array.isArray(result.results) || !Array.isArray(result.unchecked)
                || result.results.concat(result.unchecked).some(function (item) {
                    return !item || typeof item.DESCRIPTION !== 'string' || typeof item.reaction !== 'string';
                })) {
            line('Allergy check unavailable. Review the patient’s allergies before prescribing.', '#754900');
        } else {
            result.results.forEach(function (allergy) {
                line('Allergy: ' + details(allergy), '#a40000', allergy.severity === 'Severe');
            });
            if (result.additionalMatches > 0) {
                line('Only the highest severity match is shown. Additional matches: ' + result.additionalMatches
                    + '. Review the allergy list.', '#754900');
            }
            result.unchecked.forEach(function (allergy) {
                line('Not checked: ' + details(allergy)
                    + '. Review this allergy before prescribing.', '#754900');
            });
            if (result.checkFailed || (result.checkComplete !== true && result.unchecked.length === 0)) {
                line('Allergy check incomplete. Review the patient’s allergies before prescribing.', '#754900');
            }
        }
        container.dataset.checkStatus = result && result.pending ? 'pending'
            : cell.childNodes.length ? 'review' : 'checked';
        container.style.display = cell.childNodes.length ? 'block' : 'none';
    }
    var api = {render: render};
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
    else root.CarlosAllergyAlert = api;
}(typeof window === 'undefined' ? globalThis : window));
