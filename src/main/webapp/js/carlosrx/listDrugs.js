/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    let settings = null;

    function readCsrfToken() {
        const csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
        return csrfEl ? csrfEl.value : '';
    }

    window.carlosPage.start('carlosrx.listDrugs', (root) => {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        if (window.RxHideCpp && typeof window.RxHideCpp.isPending === 'function') {
            root.querySelectorAll('input[data-on-change="carlosrx.toggleHideCpp"]').forEach((checkbox) => {
                if (!checkbox.disabled && window.RxHideCpp.isPending(checkbox.dataset.drugId)) {
                    checkbox.disabled = true;
                    const row = checkbox.closest('tr');
                    const longTerm = row ? row.querySelector('.drug-maintenance-switch-input') : null;
                    if (longTerm) {
                        longTerm.disabled = true;
                    }
                }
            });
        }
        if (typeof window.sortables_init === 'function') {
            window.sortables_init();
        }
    });

    window.carlosPage.on('click', {
        'carlosrx.showPreviousPrints': (button, event) => {
            event.preventDefault();
            if (typeof window.showPreviousPrints === 'function') {
                window.showPreviousPrints(button.dataset.script);
            }
        },
        'carlosrx.reprint': (button, event) => {
            event.preventDefault();
            if (typeof window.reprint2 === 'function') {
                window.reprint2(button.dataset.script);
            }
        },
        'carlosrx.toggleLongTerm': (checkbox) => {
            if (typeof window.changeLt === 'function') {
                window.changeLt(checkbox, checkbox.dataset.drugId);
            }
        },
        'carlosrx.toggleReRx': (checkbox) => {
            if (typeof window.updateReRxStatusForPrescribedDrug === 'function') {
                window.updateReRxStatusForPrescribedDrug(checkbox, Number(checkbox.dataset.drugId));
            }
        },
        'carlosrx.deleteDrug': (button) => {
            if (typeof window.Delete2 === 'function') {
                window.Delete2(button);
            }
        },
        'carlosrx.discontinueDrug': (button, event) => {
            if (typeof window.Discontinue === 'function') {
                window.Discontinue(event, button);
            }
        },
        'carlosrx.popupReason': (button, event) => {
            event.preventDefault();
            if (typeof window.popupRxReasonWindow === 'function') {
                window.popupRxReasonWindow(Number(button.dataset.demographicNo), Number(button.dataset.drugId));
            }
        },
        'carlosrx.moveDrug': (button) => {
            if (typeof window.moveDrug === 'function') {
                window.moveDrug(
                    button.dataset.direction,
                    Number(button.dataset.drugId),
                    Number(button.dataset.neighborId),
                    Number(button.dataset.demographicNo));
            }
        }
    });

    window.carlosPage.on('change', {
        'carlosrx.toggleHideCpp': (checkbox) => {
            if (!settings || !window.RxHideCpp || typeof window.RxHideCpp.save !== 'function') {
                return;
            }
            const row = checkbox.closest('tr');
            const longTerm = row ? row.querySelector('.drug-maintenance-switch-input') : null;
            if (longTerm) {
                longTerm.disabled = true;
            }
            window.RxHideCpp.save({
                checkbox: checkbox,
                url: settings.hideCppUrl,
                prescriptId: checkbox.dataset.drugId,
                csrfToken: readCsrfToken(),
                failureMessage: settings.failureMessage,
                stagedMessage: settings.stagedMessage,
                fetch: (url, init) => fetch(url, init),
                alert: (message) => window.alert(message),
                reload: () => {
                    if (window.rxProfileLoader && typeof window.rxProfileLoader.refresh === 'function') {
                        window.rxProfileLoader.refresh();
                    }
                }
            });
        }
    });
}());
