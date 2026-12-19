/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function () {
    'use strict';

    function validCode(code) {
        if (/^x/i.test(code)) return true;
        // Use the Luhn check digit for standard LOINC codes.
        const digits = code.replace(/\D/g, '');
        let checksum = 0;
        let doubleDigit = false;
        for (let index = digits.length - 1; index >= 0; index--) {
            let digit = Number(digits[index]);
            if (doubleDigit) digit *= 2;
            checksum += digit > 9 ? digit - 9 : digit;
            doubleDigit = !doubleDigit;
        }
        return checksum % 10 === 0;
    }

    function addCode(event) {
        const fields = event.currentTarget.elements;
        const code = fields.loinc_code.value;
        const name = fields.namedItem('name').value;
        if (!code || !name) {
            event.preventDefault();
            window.alert('Please specify both a loinc code and a name before adding.');
        } else if (!validCode(code)) {
            event.preventDefault();
            window.alert("The loinc code specified is not a valid loinc code, please start the code with an 'X' if you would like to make your own.");
        } else {
            fields.identifier.value = code + ',PATHL7,' + name;
        }
    }

    function searchCodes(event) {
        if (event.submitter?.id !== 'searchCodes') return;
        event.preventDefault();
        const form = event.currentTarget;
        // Search uses the read-only gate. Never put the POST form's CSRF token in the URL.
        const url = new URL('ViewRemapMeasurementMap', form.action);
        for (const name of ['id', 'identifier', 'name', 'type', 'searchstring']) {
            url.searchParams.set(name, form.elements.namedItem(name).value);
        }
        window.location.assign(url);
    }

    const form = document.getElementById('measurementMapForm');
    const adding = form.getAttribute('name') === 'LOINC';
    document.getElementById('closeMapping').addEventListener('click', () => window.close());
    form.addEventListener('submit', adding ? addCode : searchCodes);
    if (!adding) {
        document.getElementById('addCode').addEventListener('click', () => {
            const url = new URL('ViewNewMeasurementMap', form.action);
            window.open(url.href, 'Add New Loinc Code', 'height=300,width=600,scrollbars=yes,resizable=yes');
        });
    }

    // The response filters can add more linked scripts after the form.
    window.addEventListener('load', () => {
        const outcome = form.dataset.outcome;
        if (!outcome) return;
        if (outcome === 'success') {
            window.alert(adding ? 'Successfully added loinc code' : 'Successfully remapped the measurement');
            if (window.opener && !window.opener.closed) window.opener.location.reload();
            window.close();
        } else if (outcome === 'failedcheck') {
            window.alert(adding ? 'Unable to add code: The specified code already exists in the database'
                : 'Unable to remap the measurement: A measurement is already mapped to the specified code for that measurement type');
        } else {
            window.alert(adding ? 'Failed to add the new code' : 'Failed to remap the measurement');
        }
    }, {once: true});
})();
