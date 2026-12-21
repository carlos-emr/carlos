/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/**
 * Client-side controller for the OntarioMD OLIS v4.4 clinician search, consent override
 * (PCOI/CMS + HL7 inline), chart/inbox import, and PDF print workflows.
 *
 * Renders all result fields strictly through DOM textContent nodes (zero innerHTML) so
 * lab data, patient names, and comments are never interpreted as HTML.
 *
 * @since 2026-12-20
 */
(function (window, document) {
    'use strict';

    var state = {
        lastFormat: '',
        lastPayload: '',
        overrideApplied: false,
        lastBlockType: '',
        lastTransport: 'FHIR_R4',
        lastTransactionLogId: '',
        pcoiOrigin: ''
    };

    function el(id) {
        return document.getElementById(id);
    }

    function createTextNodeElement(tag, className, text) {
        var node = document.createElement(tag);
        if (className) {
            node.className = className;
        }
        if (text !== null && text !== undefined) {
            node.textContent = String(text);
        }
        return node;
    }

    function readCsrfHeader() {
        var meta = document.querySelector('meta[name="csrf-token"]');
        if (meta && meta.getAttribute('content')) {
            return meta.getAttribute('content');
        }
        var input = document.querySelector('input[name="CSRF-TOKEN"]');
        return input ? input.value : '';
    }

    function postForm(url, params) {
        var body = new URLSearchParams();
        Object.keys(params).forEach(function (k) {
            if (params[k] !== null && params[k] !== undefined && params[k] !== '') {
                body.append(k, String(params[k]));
            }
        });
        var headers = {
            'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
            'X-Requested-With': 'XMLHttpRequest'
        };
        var token = readCsrfHeader();
        if (token) {
            headers['CSRF-TOKEN'] = token;
        }
        return window.fetch(url, {
            method: 'POST',
            credentials: 'same-origin',
            headers: headers,
            body: body.toString()
        }).then(function (resp) {
            return resp.json().catch(function () {
                return { ok: false, error: 'HTTP ' + resp.status };
            });
        });
    }

    function showStatus(level, message) {
        var banner = el('olisStatusBanner');
        if (!banner) {
            return;
        }
        banner.className = 'alert alert-' + level;
        banner.textContent = message;
    }

    function hideStatus() {
        var banner = el('olisStatusBanner');
        if (banner) {
            banner.className = 'alert d-none';
            banner.textContent = '';
        }
    }

    function selectedCsv(selectId) {
        var select = el(selectId);
        if (!select) {
            return '';
        }
        var values = [];
        Array.prototype.forEach.call(select.options, function (opt) {
            if (opt.selected && opt.value) {
                values.push(opt.value);
            }
        });
        return values.join(',');
    }

    function clearChildren(node) {
        while (node.firstChild) {
            node.removeChild(node.firstChild);
        }
    }

    function severityClass(severity) {
        if (severity === 'CRITICAL') {
            return 'olis-obs-critical';
        }
        if (severity === 'ABNORMAL') {
            return 'olis-obs-abnormal';
        }
        return '';
    }

    function renderReports(reports) {
        var container = el('olisResultsContainer');
        if (!container) {
            return;
        }
        clearChildren(container);

        if (!reports || reports.length === 0) {
            container.appendChild(createTextNodeElement('p', 'mb-0 text-body-secondary', 'No OLIS laboratory reports matched your query.'));
            return;
        }

        reports.forEach(function (report) {
            var card = createTextNodeElement('article', 'card mb-3 olis-report-card', null);
            var header = createTextNodeElement('div', 'card-header d-flex justify-content-between align-items-center', null);
            var title = createTextNodeElement('strong', '', (report.placerGroupNumber || 'OLIS Report') + ' (' + (report.overallStatus || 'F') + ')');
            header.appendChild(title);
            if (report.sensitiveConsentOverride) {
                header.appendChild(createTextNodeElement('span', 'badge text-bg-warning', 'Consent Override Applied'));
            }
            card.appendChild(header);

            var body = createTextNodeElement('div', 'card-body p-2', null);
            if (report.reportingLabName) {
                body.appendChild(createTextNodeElement('div', 'small text-body-secondary mb-2', 'Reporting Lab: ' + report.reportingLabName));
            }

            (report.testRequests || []).forEach(function (req) {
                var reqHeader = createTextNodeElement('h3', 'h6 mt-2 mb-1', (req.testRequestCode || '') + ' ' + (req.testRequestName || ''));
                body.appendChild(reqHeader);

                var table = createTextNodeElement('table', 'table table-sm table-bordered mb-2 small', null);
                var thead = document.createElement('thead');
                thead.className = 'table-light';
                var headRow = document.createElement('tr');
                ['Test', 'Value', 'Units', 'Reference Range', 'Flag', 'Status'].forEach(function (col) {
                    headRow.appendChild(createTextNodeElement('th', '', col));
                });
                thead.appendChild(headRow);
                table.appendChild(thead);

                var tbody = document.createElement('tbody');
                (req.observations || []).forEach(function (obs) {
                    var tr = createTextNodeElement('tr', severityClass(obs.severity), null);
                    var indent = obs.subId && obs.subId.indexOf('.') >= 0 ? '  \u2514 ' : '';
                    tr.appendChild(createTextNodeElement('td', '', indent + (obs.testName || obs.testCode || '')));
                    tr.appendChild(createTextNodeElement('td', 'fw-semibold', obs.blocked ? '[Consent Blocked]' : (obs.value || '')));
                    tr.appendChild(createTextNodeElement('td', '', obs.units || ''));
                    tr.appendChild(createTextNodeElement('td', '', obs.referenceRange || ''));
                    tr.appendChild(createTextNodeElement('td', '', obs.abnormalFlag || ''));
                    tr.appendChild(createTextNodeElement('td', '', obs.resultStatus || ''));
                    tbody.appendChild(tr);
                });
                table.appendChild(tbody);
                body.appendChild(table);
            });

            card.appendChild(body);
            container.appendChild(card);
        });
    }

    function init() {
        var root = el('olisSearchApp');
        if (!root) {
            return;
        }
        var form = el('olisQueryForm');
        var consentPanel = el('olisConsentPanel');
        var consentNotice = el('olisConsentNotice');
        var reauthBanner = el('olisReauthBanner');
        var importBtn = el('olisImportBtn');
        var pdfBtn = el('olisPrintPdfBtn');
        var pcoiContainer = el('olisPcoiFrameContainer');
        var pcoiFrame = el('olisPcoiFrame');

        function executeQuery(overrideApplied) {
            hideStatus();
            if (reauthBanner) {
                reauthBanner.classList.add('d-none');
            }
            var transportEl = el('olisTransport');
            state.lastTransport = transportEl ? transportEl.value : 'FHIR_R4';
            state.overrideApplied = !!overrideApplied;

            var params = {
                demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                hin: el('olisHin') ? el('olisHin').value : '',
                birthDate: el('olisBirthDate') ? el('olisBirthDate').value : '',
                transport: state.lastTransport,
                dateAxis: el('olisDateAxis') ? el('olisDateAxis').value : 'OBSERVATION_DATE',
                startDate: el('olisStartDate') ? el('olisStartDate').value : '',
                endDate: el('olisEndDate') ? el('olisEndDate').value : '',
                status: el('olisStatus') ? el('olisStatus').value : '',
                abnormalFlag: el('olisAbnormalFlag') ? el('olisAbnormalFlag').value : '',
                requestCodes: selectedCsv('olisRequestCodes'),
                resultCodes: selectedCsv('olisResultCodes'),
                consentOverride: overrideApplied ? 'true' : 'false',
                consentBasis: el('olisConsentBasis') ? el('olisConsentBasis').value : '',
                consentReason: el('olisConsentReason') ? el('olisConsentReason').value : ''
            };

            postForm(root.getAttribute('data-query-url'), params).then(function (data) {
                if (data.reauthRequired) {
                    if (reauthBanner) {
                        reauthBanner.classList.remove('d-none');
                    }
                    return;
                }
                if (!data.ok) {
                    showStatus('danger', data.error || 'OLIS query failed.');
                    return;
                }

                state.lastFormat = data.transport === 'HL7_SOAP' ? 'HL7' : 'FHIR';
                state.lastPayload = data.rawPayload || '';
                state.lastTransactionLogId = data.transactionLogId ? String(data.transactionLogId) : '';
                renderReports(data.reports || []);

                if (importBtn) {
                    importBtn.disabled = !state.lastPayload;
                }
                if (pdfBtn) {
                    pdfBtn.disabled = !state.lastPayload;
                }

                if (data.blocked320 || data.blocked920) {
                    if (consentPanel && consentNotice) {
                        state.lastBlockType = data.blocked920 ? '920' : '320';
                        consentNotice.textContent = (data.consentNotices && data.consentNotices.length > 0)
                                ? data.consentNotices.join(' ')
                                : 'Consent block detected.';
                        consentPanel.classList.remove('d-none');
                    }
                } else if (consentPanel) {
                    consentPanel.classList.add('d-none');
                }
            });
        }

        if (form) {
            form.addEventListener('submit', function (evt) {
                evt.preventDefault();
                executeQuery(false);
            });
        }

        var connectBtn = el('olisConnectOneIdBtn');
        if (connectBtn) {
            connectBtn.addEventListener('click', function () {
                if (window.CarlosOlisResume) {
                    window.CarlosOlisResume.saveWaitingSearch({
                        demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                        transport: state.lastTransport,
                        startDate: el('olisStartDate') ? el('olisStartDate').value : '',
                        endDate: el('olisEndDate') ? el('olisEndDate').value : ''
                    });
                }
                var url = root.getAttribute('data-oneid-connect-url');
                if (url && url.charAt(0) === '/') {
                    window.location.assign(url);
                }
            });
        }

        function recordDecision(decision) {
            return postForm(root.getAttribute('data-consent-decision-url'), {
                demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                decision: decision,
                consentBasis: el('olisConsentBasis') ? el('olisConsentBasis').value : 'PATIENT_EXPRESS',
                blockType: state.lastBlockType || '320',
                transport: state.lastTransport,
                reason: el('olisConsentReason') ? el('olisConsentReason').value : '',
                transactionLogId: state.lastTransactionLogId
            });
        }

        var continueBtn = el('olisConsentContinueBtn');
        if (continueBtn) {
            continueBtn.addEventListener('click', function () {
                recordDecision('CONTINUE').then(function (resp) {
                    if (!resp.ok) {
                        showStatus('danger', resp.error || 'Unable to record consent decision.');
                        return;
                    }
                    if (state.lastTransport === 'HL7_SOAP') {
                        executeQuery(true);
                        return;
                    }
                    postForm(root.getAttribute('data-consent-context-url'), {
                        demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : ''
                    }).then(function (ctxResp) {
                        if (ctxResp.ok && ctxResp.viewletUrl && pcoiContainer && pcoiFrame) {
                            state.pcoiOrigin = ctxResp.viewletOrigin || '';
                            pcoiContainer.classList.remove('d-none');
                            pcoiFrame.src = ctxResp.viewletUrl;
                            postForm(root.getAttribute('data-viewlet-attempt-url'), {
                                demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                                status: 'LOADED'
                            });
                        } else {
                            executeQuery(true);
                        }
                    });
                });
            });
        }

        var refuseBtn = el('olisConsentRefuseBtn');
        if (refuseBtn) {
            refuseBtn.addEventListener('click', function () {
                recordDecision('REFUSE').then(function () {
                    if (consentPanel) {
                        consentPanel.classList.add('d-none');
                    }
                    showStatus('info', 'Consent override refused and recorded.');
                });
            });
        }

        var cancelBtn = el('olisConsentCancelBtn');
        if (cancelBtn) {
            cancelBtn.addEventListener('click', function () {
                recordDecision('CANCEL').then(function () {
                    if (consentPanel) {
                        consentPanel.classList.add('d-none');
                    }
                });
            });
        }

        window.addEventListener('message', function (evt) {
            if (!state.pcoiOrigin || evt.origin !== state.pcoiOrigin) {
                return;
            }
            var payload = typeof evt.data === 'string' ? evt.data : JSON.stringify(evt.data || {});
            postForm(root.getAttribute('data-viewlet-outcome-url'), {
                demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                payload: payload,
                ending: 'MESSAGE'
            }).then(function (resp) {
                if (pcoiContainer) {
                    pcoiContainer.classList.add('d-none');
                }
                if (resp.ok && resp.retrySearch) {
                    executeQuery(true);
                }
            });
        });

        if (importBtn) {
            importBtn.addEventListener('click', function () {
                postForm(root.getAttribute('data-import-url'), {
                    demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                    format: state.lastFormat,
                    payload: state.lastPayload,
                    overrideApplied: state.overrideApplied ? 'true' : 'false'
                }).then(function (resp) {
                    if (resp.ok) {
                        showStatus('success', 'Imported OLIS result into chart and inbox (Lab #' + (resp.labNo || '') + ').');
                    } else {
                        showStatus('danger', resp.error || 'Import failed.');
                    }
                });
            });
        }

        if (pdfBtn) {
            pdfBtn.addEventListener('click', function () {
                var pdfForm = el('olisPdfPostForm');
                if (!pdfForm) {
                    return;
                }
                el('olisPdfDemographicNo').value = el('olisDemographicNo') ? el('olisDemographicNo').value : '';
                el('olisPdfFormat').value = state.lastFormat;
                el('olisPdfPayload').value = state.lastPayload;
                el('olisPdfOverrideApplied').value = state.overrideApplied ? 'true' : 'false';
                pdfForm.submit();
            });
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
}(window, document));
