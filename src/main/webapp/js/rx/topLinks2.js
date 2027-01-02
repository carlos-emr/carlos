/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    let settings = null;
    let drugRefStatusChecks = 0;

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

    function recheckDrugRefWhenVisible() {
        if (drugRefStatusChecks !== 1) {
            return undefined;
        }
        if (document.hidden) {
            document.addEventListener('visibilitychange', recheckDrugRefWhenVisible, {once: true});
            return undefined;
        }
        return getDrugRefStatus(true);
    }

    function getDrugRefStatus(autoRefresh) {
        if (!settings) {
            return Promise.resolve();
        }
        const check = ++drugRefStatusChecks;
        const url = settings.statusUrl + (autoRefresh ? '?autoRefresh=true' : '');
        return fetch(url, {
            cache: 'no-store',
            headers: {'X-Requested-With': 'XMLHttpRequest'}
        })
            .then(async (response) => {
                if (!response.ok) {
                    throw new Error('DrugRef status request failed');
                }
                const json = await response.json();
                if (check !== drugRefStatusChecks) {
                    return;
                }
                if (check === 1 && settings.supportsAutoRefresh
                        && response.headers.get('X-DrugRef-Verify-Cache') === 'HIT') {
                    window.setTimeout(recheckDrugRefWhenVisible, 60000);
                }
                if (!json || !json.lastUpdate || json.lastUpdate === 'updating') {
                    setDrugRefHeaderWarning((json && json.lastUpdate === 'updating')
                        ? settings.msgUpdating
                        : settings.msgUnavailable);
                } else {
                    setDrugRefHeaderWarning('');
                    const dateEl = document.getElementById('dbDateTime');
                    if (dateEl) {
                        try {
                            const options = {
                                weekday: 'short',
                                month: 'short',
                                day: 'numeric',
                                hour: 'numeric',
                                minute: 'numeric'
                            };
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
                if (check === drugRefStatusChecks) {
                    setDrugRefHeaderWarning(settings.msgUnavailableContact);
                }
            });
    }

    window.carlosPage.start('top-links2.header', (header) => {
        settings = header.dataset.settings ? JSON.parse(header.dataset.settings) : null;
        if (settings) {
            getDrugRefStatus(false);
        }
        if (window.bootstrap && typeof window.bootstrap.Tooltip === 'function') {
            header.querySelectorAll('[data-bs-toggle="tooltip"]').forEach((el) => {
                new window.bootstrap.Tooltip(el);
            });
        }
    });

    window.carlosPage.on('click', {
        'top-links2.show-spin': () => {
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
        }
    });

    window.carlosPage.on('change', {
        'top-links2.select-pharmacy': (select) => {
            if (typeof window.populatePharmacy === 'function') {
                window.populatePharmacy(select.value);
            }
            if (typeof window.showpic === 'function') {
                window.showpic('Layer1');
            }
        }
    });
}());
