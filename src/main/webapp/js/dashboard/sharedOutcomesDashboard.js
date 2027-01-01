/*
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/web/dashboard/display/sharedOutcomesDashboard.jsp.
SPDX-License-Identifier: GPL-3.0-or-later
*/
(function () {
    'use strict';

    // The server decodes UTF-8 JSON from Base64. btoa() accepts only Latin-1, so encode to UTF-8 bytes first
    // (metric names can be non-ASCII). URLSearchParams then form-encodes the value, so "+" in Base64 survives.
    function encodeRefreshRequest(params) {
        const bytes = new TextEncoder().encode(JSON.stringify(params));
        let binary = '';
        for (let i = 0; i < bytes.length; i++) {
            binary += String.fromCharCode(bytes[i]);
        }
        return btoa(binary);
    }

    function resolveOrigin(host) {
        try {
            return host ? new URL(host).origin : null;
        } catch {
            return null;
        }
    }

    carlosPage.start('dashboard.sharedOutcomes', function (root) {
        const settings = JSON.parse(root.dataset.settings || '{}');
        // Origin of the shared outcomes dashboard window. Only messages from it may drive a refresh,
        // which publishes provider metrics to the configured destination (an HTTP POST per metric set).
        const outcomesOrigin = resolveOrigin(settings.outcomesHost);
        const frame = document.getElementById('drillDownFrame');
        let outcomesWindow = null;
        let outcomesTimeout = null;

        function closeDashboardChannel() {
            clearInterval(outcomesTimeout);
            if (outcomesWindow && !outcomesWindow.closed) {
                outcomesWindow.postMessage({response: 'CLOSE'}, outcomesOrigin);
            }
        }

        function launchOutcomesDashboard1() {
            const url = settings.launchUrl;
            if (!url || !outcomesOrigin || outcomesOrigin === 'null') return;
            outcomesWindow = window.open(
                url,
                'OutcomesWindow',
                'toolbar=1,scrollbars=1,status=1,statusbar=1,copyhistory=1,resizable=1,width=1280,height=1024');
            if (!outcomesWindow) return;
            outcomesWindow.focus();

            outcomesTimeout = setInterval(function () {
                if (outcomesWindow.closed) {
                    clearInterval(outcomesTimeout);
                    return;
                }
                outcomesWindow.postMessage({response: 'CONNECT'}, outcomesOrigin);
            }, 500);
        }

        function receiveOutcomesMessage1(event) {
            if (!outcomesWindow || event.source !== outcomesWindow || event.origin !== outcomesOrigin) return;
            const outcomesData = event.data && event.data.outcomes;
            if (!outcomesData) return;
            const params = outcomesData.request;
            switch (outcomesData.interaction) {
                case 'CONNECTED':
                    clearInterval(outcomesTimeout);
                    break;
                case 'handlePiePieceClick':
                    if (params && Object.prototype.hasOwnProperty.call(params, 'query')
                            && Object.prototype.hasOwnProperty.call(params, 'group')
                            && Object.prototype.hasOwnProperty.call(params, 'username')) {
                        if (frame) {
                            frame.src = settings.drilldownUrl
                                + '?sharedMetricSetName=' + encodeURIComponent(params.query)
                                + '&sharedMetricSetLabel=' + encodeURIComponent(params.group)
                                + '&providerNo=' + encodeURIComponent(params.username);
                        }
                        outcomesWindow.postMessage(outcomesData.onSuccess, outcomesOrigin);
                    }
                    break;
                case 'submitQuery':
                    if (params && Object.prototype.hasOwnProperty.call(params, 'queryList')) {
                        carlosPage.send(settings.refreshUrl, {data: encodeRefreshRequest(params)})
                            .then(function () {
                                outcomesWindow.postMessage(outcomesData.onSuccess, outcomesOrigin);
                            })
                            .catch(function (error) {
                                // No success message is sent, so the dashboard does not report a refresh that did not happen.
                                console.error('Shared outcomes refresh failed with HTTP status ' + (error.status || 'unknown'));
                            });
                    }
                    break;
            }
        }

        window.addEventListener('message', receiveOutcomesMessage1);
        window.addEventListener('pagehide', closeDashboardChannel);
        launchOutcomesDashboard1();
    });
}());
