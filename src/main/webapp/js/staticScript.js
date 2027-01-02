/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    let settings = null;

    function resolveContextUrl(url) {
        if (window.RxPatientContext && typeof window.RxPatientContext.withPatient === 'function') {
            return window.RxPatientContext.withPatient(url);
        }
        return url;
    }

    async function csrfToken() {
        if (window.CarlosCsrf && typeof window.CarlosCsrf.token === 'function') {
            try {
                return await window.CarlosCsrf.token();
            } catch (e) {
                return '';
            }
        }
        const el = document.querySelector('input[name="CSRF-TOKEN"]');
        return el ? el.value : '';
    }

    function showDrugInfo(genericName, din) {
        if (!settings) {
            return;
        }
        const url = settings.drugInfoUrl + '?GN=' + encodeURIComponent(genericName || '')
            + (din && din !== 'null' && din !== '0' ? '&DIN=' + encodeURIComponent(din) : '');
        window.open(url, '_blank',
            'location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes');
    }

    async function addFavorite(drugId, brandName) {
        if (!settings) {
            return;
        }
        const suggested = Array.from(brandName || '').slice(0, 50).join('');
        const favoriteName = window.prompt(settings.msgFavoritePrompt, suggested);
        if (favoriteName !== null && Array.from(favoriteName).length > 50) {
            window.alert(settings.msgFavoriteNameLength);
            return;
        }
        if (favoriteName === null || !favoriteName.trim()) {
            return;
        }
        const body = 'drugId=' + encodeURIComponent(drugId) + '&favoriteName=' + encodeURIComponent(favoriteName);
        try {
            const token = await csrfToken();
            const response = await fetch(settings.addFavoriteUrl, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': token
                },
                credentials: 'same-origin',
                body: body
            });
            if (!response.ok || response.redirected) {
                throw new Error('Favourite was not saved');
            }
            await response.text();
            window.location.reload();
        } catch (e) {
            window.alert(settings.msgRequestError);
        }
    }

    async function rePrescribe(reRxDrugId) {
        if (!settings) {
            return;
        }
        const demoParam = encodeURIComponent(settings.demographicNo);
        const body = 'drugId=' + encodeURIComponent(reRxDrugId) + '&demographicNo=' + demoParam;
        let response = null;
        try {
            const token = await csrfToken();
            response = await fetch(settings.rePrescribeUrl, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': token
                },
                credentials: 'same-origin',
                body: body
            });
        } catch (e) {
            response = null;
        }
        if (!response || !response.ok || response.redirected) {
            if (response) {
                try {
                    await response.text();
                } catch (e) {
                    // A truncated error page is still a refusal; report it and stay here.
                }
            }
            const review = response && response.status === 409 && response.headers
                && response.headers.get('X-Carlos-Rx-Review');
            const message = review === 'dose-range'
                ? settings.msgDoseRangeInvalid
                : review === 'dispensing'
                    ? settings.msgDispensingReview
                    : settings.msgReRxRefused + ' (HTTP ' + (response ? response.status : '?') + ')';
            window.alert(message);
            return;
        }
        try {
            await response.text();
        } catch (e) {
            // The stage was accepted (2xx); a truncated body changes nothing.
        }
        window.location.href = resolveContextUrl(settings.redirectAfterStageUrl + '?demographicNo=' + demoParam);
    }

    window.carlosPage.start('static-script.page', (root) => {
        settings = JSON.parse(root.dataset.settings);
    });

    window.carlosPage.on('click', {
        'static-script.drug-info': (link, event) => {
            event.preventDefault();
            showDrugInfo(link.dataset.gn, link.dataset.din);
        },
        'static-script.display-record': (control, event) => {
            event.preventDefault();
            if (!settings) {
                return;
            }
            const url = settings.displayRecordUrl + '?id=' + encodeURIComponent(control.dataset.drugId);
            if (typeof window.popup === 'function') {
                window.popup(600, 425, url, 'displayRxWindow');
            } else {
                window.open(url, 'displayRxWindow', 'height=600,width=425,scrollbars=yes,resizable=yes');
            }
        },
        'static-script.represcribe': (button) => {
            rePrescribe(button.dataset.drugId);
        },
        'static-script.add-favorite': (button) => {
            addFavorite(button.dataset.drugId, button.dataset.brandName);
        },
        'static-script.back-to-search': () => {
            if (!settings) {
                return;
            }
            const target = settings.searchDrugUrl + '?demographicNo=' + encodeURIComponent(settings.demographicNo);
            window.location.href = resolveContextUrl(target);
        }
    });
}());
