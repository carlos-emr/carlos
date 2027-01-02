/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    let settings = null;

    function setDrugRefHeaderWarning(message) {
        const alert = document.getElementById('drugrefHeaderAlert');
        const metadata = document.getElementById('drugrefHeaderMetadata');
        if (alert) {
            alert.textContent = message;
            alert.hidden = !message;
        }
        if (metadata) {
            metadata.hidden = Boolean(message);
        }
    }

    function getDrugRefStatus() {
        if (!settings) {
            return Promise.resolve();
        }
        return fetch(settings.statusUrl, {
            cache: 'no-store',
            headers: {'X-Requested-With': 'XMLHttpRequest'}
        })
            .then((response) => {
                if (!response.ok) {
                    throw new Error('DrugRef status request failed');
                }
                return response.json();
            })
            .then((json) => {
                if (!json || !json.lastUpdate || json.lastUpdate === 'updating') {
                    setDrugRefHeaderWarning((json && json.lastUpdate === 'updating')
                        ? settings.msgUpdating
                        : settings.msgUnavailable);
                } else {
                    setDrugRefHeaderWarning('');
                    const dateEl = document.getElementById('dbDateTime');
                    if (dateEl) {
                        try {
                            const options = {year: 'numeric', month: 'short', day: 'numeric'};
                            dateEl.textContent = new Intl.DateTimeFormat(undefined, options)
                                .format(new Date(json.lastUpdate));
                        } catch (e) {
                            dateEl.textContent = json.lastUpdate || '';
                        }
                    }
                    const versionEl = document.getElementById('drugDatabaseVersion');
                    if (versionEl) {
                        versionEl.textContent = json.version;
                    }
                    const databaseEl = document.getElementById('drugDatabase');
                    if (databaseEl) {
                        databaseEl.textContent = json.drugDatabase;
                    }
                }
            })
            .catch(() => {
                setDrugRefHeaderWarning(settings.msgUnavailableContact);
            });
    }

    window.carlosPage.start('carlosrx.top-links2.header', (header) => {
        settings = header.dataset.settings ? JSON.parse(header.dataset.settings) : null;
        if (settings) {
            getDrugRefStatus();
        }
        if (window.bootstrap && typeof window.bootstrap.Tooltip === 'function') {
            header.querySelectorAll('[data-bs-toggle="tooltip"]').forEach((el) => {
                new window.bootstrap.Tooltip(el);
            });
        }
    });

    window.carlosPage.on('change', {
        'carlosrx.top-links2.select-pharmacy': (select) => {
            if (typeof window.populatePharmacy === 'function') {
                window.populatePharmacy(select.value);
            }
            if (typeof window.showpic === 'function') {
                window.showpic('Layer1');
            }
        }
    });
}());
