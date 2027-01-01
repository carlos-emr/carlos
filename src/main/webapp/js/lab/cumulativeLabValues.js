/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CumulativeLabValues.jsp.
 */
(function () {
    'use strict';

    let settings = {};
    let statusOutput = null;
    let nodeCounter = 0;

    carlosPage.start('lab.cumulativeLabValues', (root) => {
        settings = JSON.parse(root.dataset.settings || '{}');
        statusOutput = document.getElementById('cumulativeLabStatus');
    });

    function showStatus(text) {
        if (statusOutput) {
            statusOutput.textContent = text;
        }
    }

    carlosPage.on('click', {
        'lab.addCumulativeRow': async (button) => {
            const container = document.getElementById('cumulativeLab');
            if (!container) return;

            nodeCounter += 1;
            const node = document.createElement('div');
            node.id = 'd' + nodeCounter;
            const spinner = document.createElement('img');
            spinner.src = settings.spinnerUrl || '';
            spinner.width = 100;
            spinner.height = 77;
            spinner.alt = '';
            const loading = document.createElement('span');
            loading.setAttribute('role', 'status');
            loading.textContent = settings.loadingMessage || 'Loading...';
            node.appendChild(spinner);
            node.appendChild(loading);
            container.appendChild(node);

            showStatus('');
            try {
                const response = await carlosPage.send(settings.rowUrl, {
                    demographicNo: settings.demographicNo,
                    rand: Math.round(Math.random() * 1000000),
                    labType: button.dataset.labType || '',
                    testName: button.dataset.testName || '',
                    identCode: button.dataset.identCode || ''
                });
                const html = await response.text();
                await carlosPage.insert(node, html);
            } catch (error) {
                node.remove();
                showStatus(error && error.status === 401
                    ? (settings.loginRequiredMessage || 'Your session has ended. Sign in again.')
                    : (settings.loadErrorMessage || 'Unable to load the lab values. Reload this window and try again.'));
            }
        }
    });
}());
