/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    let settings = null;

    function readCsrfToken() {
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        return csrfEl ? csrfEl.value : '';
    }

    window.carlosPage.start('rx.listDrugs', (root) => {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        if (typeof window.sortables_init === 'function') {
            window.sortables_init();
        }
    });

    window.carlosPage.on('click', {
        'rx.toggleLongTerm': (checkbox) => {
            if (typeof window.changeLt === 'function') {
                window.changeLt(checkbox, checkbox.dataset.drugId);
            }
        },
        'rx.toggleReRx': (checkbox) => {
            if (typeof window.updateReRxStatusForPrescribedDrug === 'function') {
                window.updateReRxStatusForPrescribedDrug(checkbox, Number(checkbox.dataset.drugId));
            }
        },
        'rx.deleteDrug': (control, event) => {
            event.preventDefault();
            if (typeof window.Delete2 === 'function') {
                window.Delete2(control);
            }
        },
        'rx.discontinueDrug': (control, event) => {
            event.preventDefault();
            if (typeof window.Discontinue === 'function') {
                window.Discontinue(event, control);
            }
        },
        'rx.popupReason': (control, event) => {
            event.preventDefault();
            if (typeof window.popupRxReasonWindow === 'function') {
                window.popupRxReasonWindow(Number(control.dataset.demographicNo), Number(control.dataset.drugId));
            }
        },
        'rx.moveDrugDown': (control, event) => {
            event.preventDefault();
            if (typeof window.moveDrugDown === 'function') {
                window.moveDrugDown(
                    Number(control.dataset.drugId),
                    Number(control.dataset.neighborId),
                    Number(control.dataset.demographicNo));
            }
        },
        'rx.moveDrugUp': (control, event) => {
            event.preventDefault();
            if (typeof window.moveDrugUp === 'function') {
                window.moveDrugUp(
                    Number(control.dataset.drugId),
                    Number(control.dataset.neighborId),
                    Number(control.dataset.demographicNo));
            }
        }
    });

    window.carlosPage.on('change', {
        'rx.toggleHideCpp': (checkbox) => {
            if (!settings || !window.RxHideCpp || typeof window.RxHideCpp.save !== 'function') {
                return;
            }
            window.RxHideCpp.save({
                checkbox: checkbox,
                url: settings.hideCppUrl,
                prescriptId: checkbox.dataset.drugId,
                csrfToken: readCsrfToken(),
                failureMessage: settings.failureMessage,
                fetch: (url, init) => fetch(url, init),
                alert: (message) => window.alert(message),
                reload: typeof window.refreshDrugProfile === 'function' ? window.refreshDrugProfile : null
            });
        }
    });
}());
