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
        lastResultHandle: '',
        overrideApplied: false,
        lastBlockType: '',
        lastTransport: 'FHIR_R4',
        lastTransactionLogId: '',
        pcoiOrigin: '',
        viewletPatient: '',
        contextAttempt: 0,
        searchAttempt: 0,
        noSearchText: '',
        rows: []
    };

    /** What OLIS wants to know about an override over HL7 beside its basis. The page has the fields only for HL7. */
    var CONSENT_DETAILS = [
        {basis: 'SDM_EXPRESS', group: 'olisConsentSdm', input: 'olisConsentSdmFirstName', name: 'sdmFirstName'},
        {basis: 'SDM_EXPRESS', group: 'olisConsentSdm', input: 'olisConsentSdmLastName', name: 'sdmLastName'},
        {basis: 'EMERGENCY', group: 'olisConsentRisk', input: 'olisConsentRiskOf', name: 'emergencyRisk'}
    ];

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

    function isSafeRelativePath(url) {
        return typeof url === 'string' && url.length > 0
                && url.charAt(0) === '/' && url.indexOf('//') !== 0;
    }

    /** A text of the page in the user's language. */
    function pageText(name) {
        return el('olisSearchApp').getAttribute('data-' + name) || '';
    }

    /** Stands in for an answer that did not come, or that is an error page and not an answer. */
    function noAnswer(httpStatus) {
        return {
            ok: false,
            noAnswer: true,
            message: pageText('no-answer') + (httpStatus ? ' (HTTP ' + httpStatus + ')' : '')
        };
    }

    /** Always comes back with an answer, so that no lost request can end in silence. */
    function postForm(url, params, keepalive) {
        var body = new URLSearchParams();
        Object.keys(params).forEach(function (k) {
            var val = params[k];
            if (Array.isArray(val)) {
                val.forEach(function (item) {
                    if (item !== null && item !== undefined && item !== '') {
                        body.append(k, String(item));
                    }
                });
            } else if (val !== null && val !== undefined && val !== '') {
                body.append(k, String(val));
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
            body: body.toString(),
            keepalive: !!keepalive
        }).then(function (resp) {
            return resp.json().catch(function () {
                return noAnswer(resp.status);
            });
        }, function () {
            return noAnswer();
        });
    }

    /** The notices stand at the top. The search button, the results and the consent window are lower on the page. */
    function bringIntoView(notice) {
        if (notice.scrollIntoView) {
            notice.scrollIntoView({ block: 'nearest' });
        }
    }

    function showStatus(level, message) {
        var banner = el('olisStatusBanner');
        if (!banner) {
            return;
        }
        banner.className = 'alert alert-' + level;
        banner.textContent = message;
        bringIntoView(banner);
    }

    /** Says which results are new in the chart, which CARLOS already had and how many name somebody else. */
    function showImported(results, otherPatients, mergedInto) {
        function labNumbers(alreadyStored) {
            return results.filter(function (result) {
                return (result.status === 'DUPLICATE_SKIPPED') === alreadyStored;
            }).map(function (result) {
                return result.labNumber;
            }).join(', ');
        }
        var added = labNumbers(false);
        var stored = labNumbers(true);
        var messages = [];
        if (added || !stored) {
            messages.push('Imported OLIS result into chart and inbox (Lab #' + added + ').');
        }
        if (stored) {
            messages.push(pageText('already-stored').replace('{0}', stored));
        }
        if (otherPatients) {
            messages.push(pageText('left-out').replace('{0}', otherPatients));
        }
        if (mergedInto) {
            // The open chart does not list them.
            messages.push(pageText('merged-into').replace('{0}', mergedInto));
        }
        showStatus(otherPatients ? 'warning' : added || !stored ? 'success' : 'info', messages.join(' '));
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

    /** OLIS withholds the result until the patient agrees; the page says so in its place. */
    function isWithheld(obs) {
        return !!obs.blocked && !obs.sensitiveOverride;
    }

    function isDocument(obs) {
        return String(obs.valueType || '').toUpperCase() === 'ED';
    }

    function renderObservationRows(tbody, obs, depth, order) {
        var redacted = isWithheld(obs);
        var tr = createTextNodeElement('tr', redacted ? '' : severityClass(obs.severity), null);
        var indent = depth > 0 ? new Array(depth + 1).join('  ') + '\u2514 ' : '';
        var obsLabel = obs.observationName || obs.observationCode || '';
        var isEd = !redacted && isDocument(obs);
        var displayVal = redacted
                ? '[BLOCKED - Patient Consent Required]'
                : (isEd ? '[Embedded Document — import or print PDF to view]' : (obs.value || ''));
        tr.appendChild(createTextNodeElement('td', '', indent + obsLabel));
        tr.appendChild(createTextNodeElement('td', 'fw-semibold', displayVal));
        tr.appendChild(createTextNodeElement('td', '', redacted ? '' : (obs.units || '')));
        tr.appendChild(createTextNodeElement('td', '', redacted ? '' : (obs.referenceRange || '')));
        tr.appendChild(createTextNodeElement('td', '', redacted ? '' : (obs.abnormalFlag || '')));
        tr.appendChild(createTextNodeElement('td', '', resultStatusWord(obs.resultStatus || '')));
        tbody.appendChild(tr);

        if (!redacted && Array.isArray(obs.observationNotes) && obs.observationNotes.length > 0) {
            obs.observationNotes.forEach(function (note) {
                if (note) {
                    var noteTr = createTextNodeElement('tr', 'table-light small text-body-secondary', null);
                    var noteTd = createTextNodeElement('td', 'ps-4 fst-italic', 'Note: ' + String(note));
                    noteTd.colSpan = 6;
                    noteTr.appendChild(noteTd);
                    tbody.appendChild(noteTr);
                }
            });
        }

        inOrder(obs.childObservations, order).forEach(function (child) {
            renderObservationRows(tbody, child, depth + 1, order);
        });
    }

    /** A word of the result list in the user's language; the page carries them. */
    function word(name) {
        var words = el('olisResultWords');
        return (words && words.getAttribute('data-' + name)) || '';
    }

    /** The status of a test request in words. One that OLIS does not publish is shown as it came. */
    function statusWord(code) {
        return word('status-' + code.toLowerCase()) || code;
    }

    /** The status of a single result in words. OLIS gives some of the codes another meaning than for a test request. */
    function resultStatusWord(code) {
        return word('result-' + code.toLowerCase()) || statusWord(code);
    }

    /** A time to the minute; a date without a time stays a date. */
    function shownTime(time) {
        return String(time || '').replace(/^(\d{4}-\d\d-\d\d \d\d:\d\d):\d\d$/, '$1');
    }

    /** Results that belong to another one, such as the drugs tested on an organism, follow it. */
    function withNested(observations) {
        return (observations || []).reduce(function (all, obs) {
            return all.concat(obs, withNested(obs.childObservations));
        }, []);
    }

    /** One row for each test request, with what the list is sorted and filtered by. */
    function toRows(reports) {
        var rows = [];
        reports.forEach(function (report) {
            var requests = report.testRequests || [];
            (requests.length > 0 ? requests : [null]).forEach(function (request) {
                var req = request || {};
                rows.push({
                    report: report,
                    request: request,
                    results: withNested(req.observations),
                    collected: /^\d{4}/.test(req.specimenCollectedAt || '') ? req.specimenCollectedAt : '',
                    test: req.requestName || req.requestCode || '',
                    status: req.resultStatus || '',
                    discipline: req.discipline || '',
                    practitioners: [report.orderingProvider, report.attendingProvider, report.admittingProvider]
                            .concat(report.copiedToProviders || []).filter(Boolean),
                    lab: (report.reportingLab && report.reportingLab.name) || '',
                    patient: report.patient && report.patient.matched ? 'matched' : 'unmatched'
                });
            });
        });
        return rows;
    }

    /** Compares two things that may be unknown. What is unknown comes last. */
    function known(x, y, compare) {
        return x && y ? compare(x, y) : (x ? 0 : 1) - (y ? 0 : 1);
    }

    function byAlphabet(x, y) {
        return x.localeCompare(y, undefined, { numeric: true });
    }

    /** What a single result is sorted by. */
    var RESULT_KEYS = {
        result: function (obs) { return obs.observationName || obs.observationCode; },
        value: resultValue,
        units: function (obs) { return obs.units; },
        flag: function (obs) {
            return obs.abnormalFlag && ({ CRITICAL: '1', ABNORMAL: '2' }[obs.severity] || '3') + obs.abnormalFlag;
        },
        resultStatus: function (obs) { return resultStatusWord(obs.resultStatus || ''); }
    };

    /** The value as text. A withheld result and a document have none that can be compared. */
    function resultValue(obs) {
        return isWithheld(obs) || isDocument(obs) ? '' : String(obs.value || '');
    }

    /** Numbers by their size, with "<5" before 5 and ">5" after it, and then everything else by the alphabet. */
    function byValue(x, y) {
        function number(text) {
            var parts = /^\s*([<>]?)=?\s*(-?\d+(?:\.\d+)?)/.exec(text);
            return parts && { size: Number(parts[2]), side: { '<': -1, '>': 1 }[parts[1]] || 0 };
        }

        return known(number(x), number(y), function (a, b) {
            return a.size - b.size || a.side - b.side;
        }) || byAlphabet(x, y);
    }

    /** The order of single results that is chosen on the page, or null when tests are sorted and not results. */
    function resultOrder(by) {
        var key = RESULT_KEYS[by];
        return key ? function (a, b) {
            return known(key(a), key(b), by === 'value' ? byValue : byAlphabet);
        } : null;
    }

    function inOrder(observations, order) {
        return order ? (observations || []).slice().sort(order) : observations || [];
    }

    /** The order chosen on the page. What is unknown comes last, and equal rows keep the laboratory's order. */
    function rowOrder(by) {
        function oldestFirst(x, y) {
            return x === y ? 0 : (x < y ? -1 : 1);
        }

        function newest(a, b) {
            return known(a.collected, b.collected, function (x, y) {
                return oldestFirst(y, x);
            });
        }

        var texts = {
            test: function (row) { return row.test; },
            status: function (row) { return statusWord(row.status); },
            discipline: function (row) { return row.discipline; },
            practitioner: function (row) { return row.practitioners[0]; },
            lab: function (row) { return row.lab; },
            patient: function (row) { return row.patient === 'unmatched' ? '1' : '2'; }
        };
        if (by === 'oldest') {
            return function (a, b) {
                return known(a.collected, b.collected, oldestFirst);
            };
        }
        var order = resultOrder(by);
        if (order) {
            // A test stands where the first of its results belongs.
            var firsts = new Map(state.rows.map(function (row) {
                return [row, inOrder(row.results, order)[0]];
            }));
            return function (a, b) {
                return known(firsts.get(a), firsts.get(b), order) || newest(a, b);
            };
        }
        if (!texts[by]) {
            return newest;
        }
        return function (a, b) {
            return known(texts[by](a), texts[by](b), function (x, y) {
                return x.localeCompare(y);
            }) || newest(a, b);
        };
    }

    /** The filters that offer what the results hold, each with the values a row has for it. */
    var FILTERS = {
        olisFilterDiscipline: function (row) { return [row.discipline]; },
        olisFilterStatus: function (row) { return [row.status]; },
        olisFilterPractitioner: function (row) { return row.practitioners; },
        olisFilterLab: function (row) { return [row.lab]; },
        olisFilterPatient: function (row) { return [row.patient]; },
        olisFilterFlag: function (row) { return [].concat.apply([], row.results.map(flags)); },
        olisFilterResultStatus: function (row) {
            return row.results.map(function (obs) { return obs.resultStatus; });
        }
    };

    /** OLIS may send more than one flag for a result. */
    function flags(obs) {
        return (obs.abnormalFlag || '').split('~');
    }

    /** One and the same result has to meet the filters on results: a high glucose is no answer to "high potassium". */
    function holdsWantedResult(row) {
        var flag = controlValue('olisFilterFlag');
        var status = controlValue('olisFilterResultStatus');
        var wanted = controlValue('olisFilterText').trim().toLowerCase();
        var req = row.request || {};
        return (row.results.length > 0 ? row.results : [{}]).some(function (obs) {
            return (!flag || flags(obs).indexOf(flag) >= 0) && (!status || obs.resultStatus === status)
                    && [req.requestCode, req.requestName, obs.observationCode, obs.observationName, resultValue(obs),
                        obs.units].join('\n').toLowerCase().indexOf(wanted) >= 0;
        });
    }

    function controlValue(id) {
        return (el(id) && el(id).value) || '';
    }

    function passesFilters(row) {
        // Only as much of a date as is known can be compared, so no date filter hides an unknown one.
        var day = row.collected.substring(0, 10);
        var from = controlValue('olisFilterFrom').substring(0, day.length);
        var to = controlValue('olisFilterTo').substring(0, day.length);
        return (!from || day >= from) && (!to || day <= to) && Object.keys(FILTERS).every(function (id) {
            var chosen = controlValue(id);
            return !chosen || FILTERS[id](row).indexOf(chosen) >= 0;
        }) && holdsWantedResult(row);
    }

    /** Offers the values of the new results and drops the choices made for the earlier ones. */
    function resetFilters() {
        ['olisFilterFrom', 'olisFilterTo', 'olisFilterText'].forEach(function (id) {
            if (el(id)) {
                el(id).value = '';
            }
        });
        Object.keys(FILTERS).forEach(function (id) {
            var select = el(id);
            if (!select) {
                return;
            }

            function offer(value, text) {
                var option = createTextNodeElement('option', '', text);
                option.value = value;
                select.appendChild(option);
            }

            function text(value) {
                if (id === 'olisFilterStatus') {
                    return statusWord(value);
                }
                if (id === 'olisFilterResultStatus') {
                    return resultStatusWord(value);
                }
                return id === 'olisFilterPatient' ? word(value) : value;
            }

            var values = [];
            state.rows.forEach(function (row) {
                FILTERS[id](row).forEach(function (value) {
                    if (value && values.indexOf(value) < 0) {
                        values.push(value);
                    }
                });
            });
            clearChildren(select);
            offer('', word('all'));
            values.sort(function (x, y) {
                return text(x).localeCompare(text(y));
            }).forEach(function (value) {
                offer(value, text(value));
            });
            select.value = '';
        });
    }

    function appendFact(line, name, value) {
        if (value) {
            var fact = createTextNodeElement('span', 'me-3', null);
            fact.appendChild(createTextNodeElement('span', 'text-body-secondary', word(name) + ': '));
            fact.appendChild(createTextNodeElement('strong', '', value));
            line.appendChild(fact);
        }
    }

    function appendReportCard(container, row) {
        var report = row.report;
        var card = createTextNodeElement('article', 'card mb-3 olis-report-card', null);
        var header = createTextNodeElement('div', 'card-header d-flex justify-content-between align-items-center', null);
        var title = createTextNodeElement('strong', '',
                (report.placerGroupNumber || 'OLIS Report') + ' (' + (report.reportStatus || 'FINAL') + ')');
        header.appendChild(title);
        if (report.overrideApplied) {
            header.appendChild(createTextNodeElement('span', 'badge text-bg-warning', 'Consent Override Applied'));
        }
        if (report.receivedFromLaboratory) {
            header.appendChild(createTextNodeElement('span', 'badge text-bg-info', word('from-laboratory')));
        }
        card.appendChild(header);

        var body = createTextNodeElement('div', 'card-body p-2', null);
        if (report.patient) {
            var patientLine = createTextNodeElement('div', 'mb-1', null);
            appendFact(patientLine, 'patient', [report.patient.name, report.patient.birthDate, report.patient.sex,
                report.patient.hin].filter(Boolean).join(', ') || word('not-stated'));
            patientLine.appendChild(createTextNodeElement('span',
                    'badge ' + (row.patient === 'matched' ? 'text-bg-success' : 'text-bg-danger'), word(row.patient)));
            body.appendChild(patientLine);
        }
        var orderLine = createTextNodeElement('div', 'mb-1', null);
        appendFact(orderLine, 'ordered-by', report.orderingProvider || word('not-stated'));
        appendFact(orderLine, 'attending', report.attendingProvider);
        appendFact(orderLine, 'admitting', report.admittingProvider);
        appendFact(orderLine, 'copied-to', (report.copiedToProviders || []).join('; '));
        appendFact(orderLine, 'issued', shownTime(report.issuedTimestamp));
        body.appendChild(orderLine);
        if (row.lab) {
            body.appendChild(createTextNodeElement('div', 'small text-body-secondary mb-2', 'Reporting Lab: ' + row.lab));
        }

        (report.reportNotes || []).forEach(function (note) {
            body.appendChild(createTextNodeElement('div', 'small text-body-secondary fst-italic mb-1', 'Report Note: ' + String(note)));
        });

        card.appendChild(body);
        container.appendChild(card);
        return body;
    }

    function appendRequest(body, req, order) {
        var reqLabel = ((req.requestCode || '') + ' ' + (req.requestName || '')).trim();
        body.appendChild(createTextNodeElement('h3', 'h6 mt-2 mb-1', reqLabel || 'Test Request'));

        var facts = createTextNodeElement('div', 'mb-1', null);
        appendFact(facts, 'collected', shownTime(req.specimenCollectedAt) || word('not-stated'));
        appendFact(facts, 'status', req.resultStatus ? statusWord(req.resultStatus) : word('not-stated'));
        appendFact(facts, 'discipline', req.discipline || word('not-stated'));
        appendFact(facts, 'specimen', req.specimenType);
        body.appendChild(facts);

        if (Array.isArray(req.requestNotes) && req.requestNotes.length > 0) {
            req.requestNotes.forEach(function (rNote) {
                if (rNote) {
                    body.appendChild(createTextNodeElement('div', 'small text-body-secondary fst-italic mb-1', 'Order Note: ' + String(rNote)));
                }
            });
        }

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
        inOrder(req.observations, order).forEach(function (obs) {
            renderObservationRows(tbody, obs, 0, order);
        });
        table.appendChild(tbody);
        body.appendChild(table);
    }

    /** Shows the results as sorted and filtered on the page. A report is headed again where another came between. */
    function showRows() {
        var container = el('olisResultsContainer');
        if (!container) {
            return;
        }
        clearChildren(container);

        var by = controlValue('olisSortBy');
        var rows = state.rows.filter(passesFilters).sort(rowOrder(by));
        var body = null;
        rows.forEach(function (row, index) {
            if (index === 0 || rows[index - 1].report !== row.report) {
                body = appendReportCard(container, row);
            }
            if (row.request) {
                appendRequest(body, row.request, resultOrder(by));
            }
        });
        if (rows.length === 0) {
            container.appendChild(createTextNodeElement('p', 'mb-0 text-body-secondary', word('none-match')));
        }

        function tests(list) {
            return String(list.filter(function (row) {
                return row.request;
            }).length);
        }
        if (el('olisShownCount')) {
            el('olisShownCount').textContent = word('shown').replace('{0}', tests(rows)).replace('{1}', tests(state.rows));
        }
    }

    /** Puts one line in the place of the results. */
    function showInsteadOfResults(text) {
        var container = el('olisResultsContainer');
        if (container) {
            clearChildren(container);
            container.appendChild(createTextNodeElement('p', 'mb-0 text-body-secondary', text));
        }
    }

    function keepRows(reports) {
        state.rows = toRows(reports);
        var tools = el('olisResultTools');
        if (tools) {
            tools.classList[state.rows.length > 0 ? 'remove' : 'add']('d-none');
        }
    }

    /**
     * Says at the list that it is only a part of what OLIS has. The next message takes the place of the one in the
     * banner, but the list stays, and with it import and print.
     */
    function markIncomplete(level, message) {
        var mark = el('olisIncompleteNotice');
        if (mark) {
            mark.className = message ? 'alert alert-' + level : 'd-none';
            mark.textContent = message;
        }
    }

    function renderReports(reports, incomplete) {
        keepRows(reports);
        if (state.rows.length === 0) {
            showInsteadOfResults(incomplete ? state.noSearchText : 'No OLIS laboratory reports matched your query.');
            return;
        }
        resetFilters();
        showRows();
    }

    /**
     * Reads the answer of the consent viewlet as Ontario Health publishes it: codes in successes[].code,
     * errors[].code and utility.code. The reasons are for the user only; the server gets codes.
     *
     * @return the codes, or null for a message that is not an answer
     */
    function readViewletAnswer(data) {
        if (typeof data === 'string') {
            try {
                data = JSON.parse(data);
            } catch (e) {
                return null;
            }
        }
        if (!data || typeof data !== 'object') {
            return null;
        }
        var hasUtility = !!data.utility && typeof data.utility === 'object';
        if (!Array.isArray(data.successes) && !Array.isArray(data.errors) && !hasUtility) {
            return null;
        }
        var answer = { success: [], error: [], utility: [], dropped: 0, reasons: [] };

        function take(list, codes) {
            return (Array.isArray(codes) ? codes : [codes]).map(function (code) {
                return code === null || code === undefined ? '' : String(code).trim();
            }).filter(function (code) {
                if (!code || list.indexOf(code) >= 0) {
                    return !!code;
                }
                if (!/^[A-Z0-9_]{1,64}$/.test(code) || list.length >= 20) {
                    answer.dropped += 1;
                    return false;
                }
                list.push(code);
                return true;
            });
        }

        (Array.isArray(data.successes) ? data.successes : []).forEach(function (entry) {
            take(answer.success, entry && entry.code);
        });
        (Array.isArray(data.errors) ? data.errors : []).forEach(function (entry) {
            var parts = take(answer.error, entry && entry.code);
            if (entry && typeof entry.reason === 'string') {
                parts.push(entry.reason.trim().substring(0, 200));
            }
            answer.reasons.push(parts.join(' '));
        });
        if (hasUtility) {
            take(answer.utility, data.utility.code);
        }
        return answer;
    }

    function validateViewletUrl(urlStr, expectedOrigin, allowedOrigins) {
        if (typeof urlStr !== 'string' || !urlStr || typeof expectedOrigin !== 'string' || !expectedOrigin) {
            return null;
        }
        try {
            var parsed = new window.URL(urlStr);
            if (parsed.protocol !== 'https:') {
                return null;
            }
            if (parsed.origin !== expectedOrigin) {
                return null;
            }
            if (Array.isArray(allowedOrigins) && allowedOrigins.length > 0
                    && allowedOrigins.indexOf(parsed.origin) === -1) {
                return null;
            }
            return parsed;
        } catch (e) {
            return null;
        }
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
        var transportSelect = el('olisTransport');

        if (el('olisResultsContainer')) {
            state.noSearchText = (el('olisResultsContainer').textContent || '').trim();
        }

        /**
         * Tells the server how the consent step ended, which is what has it close the patient. A lost report is not
         * shown to the user: the server closes this patient before it opens another.
         */
        function reportEnding(patient, ending, keepalive) {
            return postForm(root.getAttribute('data-viewlet-outcome-url'), {
                demographicNo: patient,
                ending: ending
            }, keepalive);
        }

        function closeViewlet() {
            state.pcoiOrigin = '';
            if (pcoiFrame) {
                pcoiFrame.src = 'about:blank';
            }
            if (pcoiContainer) {
                pcoiContainer.classList.add('d-none');
            }
        }

        /** Ends the consent step when the user leaves it without an answer from the viewlet. */
        function endViewlet(ending, keepalive) {
            state.contextAttempt += 1;
            if (!state.pcoiOrigin) {
                return;
            }
            closeViewlet();
            reportEnding(state.viewletPatient, ending, keepalive);
        }

        /** What the user has to know about the consent step, or null when it simply succeeded. */
        function consentStepNotice(outcome, answer) {
            var reasons = answer.reasons.filter(Boolean).join('; ');
            function notice(level, name) {
                var text = root.getAttribute('data-consent-' + name) || '';
                return { level: level, text: reasons ? text + ' (' + reasons + ')' : text };
            }
            if (outcome === 'OVERRIDE_REPORTED') {
                return answer.reasons.length ? notice('warning', 'partly') : null;
            }
            if (answer.reasons.length) {
                return notice('danger', 'failed');
            }
            return notice('warning', outcome === 'VIEWLET_CANCELLED' ? 'cancelled' : 'none');
        }

        window.addEventListener('pagehide', function () {
            endViewlet('WINDOW_LEFT', true);
        });

        function syncTransportControls() {
            var isHl7 = transportSelect && transportSelect.value === 'HL7_SOAP';
            ['olisDateAxis', 'olisStatus', 'olisAbnormalFlag', 'olisBirthDate'].forEach(function (id) {
                var field = el(id);
                if (field) {
                    field.disabled = !!isHl7;
                }
            });
        }
        if (transportSelect) {
            transportSelect.addEventListener('change', syncTransportControls);
        }

        if (window.CarlosOlisResume && window.location && window.location.search
                && window.location.search.indexOf('resume=1') !== -1) {
            var waiting = window.CarlosOlisResume.consumeWaitingSearch(15);
            if (waiting) {
                if (waiting.transport && transportSelect) {
                    transportSelect.value = waiting.transport;
                }
                if (waiting.startDate && el('olisStartDate')) {
                    el('olisStartDate').value = waiting.startDate;
                }
                if (waiting.endDate && el('olisEndDate')) {
                    el('olisEndDate').value = waiting.endDate;
                }
            }
        }
        syncTransportControls();

        function askToSignInAgain() {
            if (reauthBanner) {
                reauthBanner.classList.remove('d-none');
                bringIntoView(reauthBanner);
            }
        }

        /** Import and print work on the results that the page shows, or not at all. */
        function holdResults(resultHandle) {
            state.lastResultHandle = resultHandle;
            [importBtn, pdfBtn].forEach(function (button) {
                if (button) {
                    button.disabled = !resultHandle;
                }
            });
        }

        /** What the page holds belongs to the search before. Under new search values it would pass for their answer. */
        function forgetEarlierSearch() {
            holdResults('');
            keepRows([]);
            markIncomplete('', '');
            showInsteadOfResults(word('searching'));
            state.overrideApplied = false;
            state.lastTransactionLogId = '';
            state.lastBlockType = '';
            if (consentPanel) {
                consentPanel.classList.add('d-none');
            }
        }

        function consentBasis() {
            return el('olisConsentBasis') ? el('olisConsentBasis').value : '';
        }

        function consentDetails() {
            return CONSENT_DETAILS.filter(function (detail) {
                return detail.basis === consentBasis() && el(detail.input);
            });
        }

        function showConsentDetails() {
            CONSENT_DETAILS.forEach(function (detail) {
                var group = el(detail.group);
                if (group && state.lastTransport === 'HL7_SOAP' && detail.basis === consentBasis()) {
                    group.classList.remove('d-none');
                } else if (group) {
                    group.classList.add('d-none');
                }
            });
        }
        if (el('olisConsentBasis')) {
            el('olisConsentBasis').addEventListener('change', showConsentDetails);
        }

        /** A notice about the consent step stays on the page while the search is repeated. */
        function executeQuery(overrideApplied, notice) {
            state.searchAttempt += 1;
            var attempt = state.searchAttempt;
            forgetEarlierSearch();
            if (notice) {
                showStatus(notice.level, notice.text);
            } else {
                hideStatus();
            }
            if (reauthBanner) {
                reauthBanner.classList.add('d-none');
            }
            var transportEl = el('olisTransport');
            state.lastTransport = transportEl ? transportEl.value : 'FHIR_R4';

            var params = {
                demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                hin: el('olisHin') ? el('olisHin').value : '',
                birthDate: el('olisBirthDate') ? el('olisBirthDate').value : '',
                transport: state.lastTransport,
                dateAxis: el('olisDateAxis') ? el('olisDateAxis').value : 'specimen.collected',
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
            if (overrideApplied && state.lastTransport === 'HL7_SOAP') {
                consentDetails().forEach(function (detail) {
                    params[detail.name] = el(detail.input).value;
                });
            }

            postForm(root.getAttribute('data-query-url'), params).then(function (data) {
                if (attempt !== state.searchAttempt) {
                    return;
                }
                var reports = data.reports || [];
                var incomplete = !data.ok || !!data.truncated;
                var level = data.ok ? 'warning' : 'danger';
                // Says whether the search failed, the list below is only a part, or an override had no effect.
                var message = data.message || data.errorCode || 'OLIS query failed.';
                if (data.reauthRequired) {
                    askToSignInAgain();
                } else if (incomplete || data.message) {
                    showStatus(level, (notice ? notice.text + ' ' : '') + message);
                }
                if (!data.ok && reports.length === 0) {
                    showInsteadOfResults(state.noSearchText);
                    return;
                }

                state.lastFormat = data.format || (data.transport === 'HL7_SOAP' ? 'HL7' : 'FHIR');
                state.overrideApplied = !!overrideApplied;
                state.lastTransactionLogId = data.transactionLogId ? String(data.transactionLogId) : '';
                renderReports(reports, incomplete);
                if (incomplete) {
                    markIncomplete(level, message);
                }
                holdResults(data.resultHandle || '');

                if (data.blocked320 || data.blocked920) {
                    if (consentPanel && consentNotice) {
                        if (data.blocked920) {
                            state.lastBlockType = 'PATIENT_920';
                        } else {
                            state.lastBlockType = state.lastTransport === 'HL7_SOAP'
                                    ? 'HL7_BLOCKED'
                                    : 'TEST_REQUEST_320';
                        }
                        consentNotice.textContent = (data.consentNotices && data.consentNotices.length > 0)
                                ? data.consentNotices.join(' ')
                                : 'Consent block detected.';
                        showConsentDetails();
                        consentPanel.classList.remove('d-none');
                    }
                } else if (consentPanel) {
                    consentPanel.classList.add('d-none');
                }
            });
        }

        ['olisSortBy', 'olisFilterFrom', 'olisFilterTo'].concat(Object.keys(FILTERS)).forEach(function (id) {
            if (el(id)) {
                el(id).addEventListener('change', showRows);
            }
        });
        if (el('olisFilterText')) {
            el('olisFilterText').addEventListener('input', showRows);
        }

        if (form) {
            form.addEventListener('submit', function (evt) {
                evt.preventDefault();
                endViewlet('CONTEXT_ABANDONED');
                // They belong to one override; the next search can be for another patient.
                CONSENT_DETAILS.forEach(function (detail) {
                    if (el(detail.input)) {
                        el(detail.input).value = '';
                    }
                });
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
                var connectForm = el('olisConnectOneIdForm');
                if (connectForm && isSafeRelativePath(connectForm.getAttribute('action'))) {
                    connectForm.submit();
                }
            });
        }

        function recordDecision(decision) {
            return postForm(root.getAttribute('data-consent-decision-url'), {
                demographicNo: el('olisDemographicNo') ? el('olisDemographicNo').value : '',
                decision: decision,
                consentBasis: el('olisConsentBasis') ? el('olisConsentBasis').value : 'PATIENT_EXPRESS',
                blockType: state.lastBlockType || (state.lastTransport === 'HL7_SOAP' ? 'HL7_BLOCKED' : 'TEST_REQUEST_320'),
                transport: state.lastTransport,
                reason: el('olisConsentReason') ? el('olisConsentReason').value : '',
                transactionLogId: state.lastTransactionLogId
            });
        }

        var continueBtn = el('olisConsentContinueBtn');
        if (continueBtn) {
            continueBtn.addEventListener('click', function () {
                if (state.lastTransport === 'HL7_SOAP') {
                    // A refused search takes the panel away, so the page asks for what is missing before.
                    var missing = ['olisConsentReason'].concat(consentDetails().map(function (detail) {
                        return detail.input;
                    })).filter(function (id) {
                        return el(id) && !el(id).checkValidity();
                    });
                    if (missing.length) {
                        el(missing[0]).reportValidity();
                        return;
                    }
                    executeQuery(true);
                    return;
                }
                // The field can change before the step ends; the server knows it by this patient.
                var patient = el('olisDemographicNo') ? el('olisDemographicNo').value : '';
                state.contextAttempt += 1;
                var attempt = state.contextAttempt;
                // One request at a time: ending an earlier one late would close the patient of a later one.
                continueBtn.disabled = true;
                postForm(root.getAttribute('data-consent-context-url'), {
                    demographicNo: patient,
                    blockType: state.lastBlockType || 'TEST_REQUEST_320',
                    consentBasis: el('olisConsentBasis') ? el('olisConsentBasis').value : 'PATIENT_EXPRESS',
                    reason: el('olisConsentReason') ? el('olisConsentReason').value : '',
                    transactionLogId: state.lastTransactionLogId
                }).then(function (ctxResp) {
                    if (ctxResp.reauthRequired) {
                        askToSignInAgain();
                        return;
                    }
                    if (ctxResp.ok && attempt !== state.contextAttempt) {
                        return reportEnding(patient, 'CONTEXT_ABANDONED');
                    }
                    var validatedUrl = ctxResp.ok
                            ? validateViewletUrl(ctxResp.viewletUrl, ctxResp.viewletOrigin, ctxResp.frameOrigins)
                            : null;
                    if (validatedUrl && pcoiContainer && pcoiFrame) {
                        state.pcoiOrigin = validatedUrl.origin;
                        state.viewletPatient = patient;
                        pcoiContainer.classList.remove('d-none');
                        pcoiFrame.src = validatedUrl.href;
                        postForm(root.getAttribute('data-viewlet-attempt-url'), {
                            demographicNo: patient,
                            status: 'LOADED'
                        });
                    } else {
                        showStatus('danger', ctxResp.message || ctxResp.errorCode
                                || 'Unable to launch the Ontario Health PCOI consent viewlet.');
                        if (ctxResp.ok) {
                            return reportEnding(patient, 'NOT_LOADED');
                        }
                    }
                }).finally(function () {
                    continueBtn.disabled = false;
                });
            });
        }

        var refuseBtn = el('olisConsentRefuseBtn');
        if (refuseBtn) {
            refuseBtn.addEventListener('click', function () {
                endViewlet('CONTEXT_ABANDONED');
                // The answer can take a while when OLIS has to end an override over HL7.
                refuseBtn.disabled = true;
                var attempt = state.searchAttempt;
                recordDecision('REFUSE').then(function (resp) {
                    refuseBtn.disabled = false;
                    if (!resp || !resp.ok) {
                        showStatus('danger', (resp && (resp.message || resp.errorCode))
                                || 'Unable to record consent refusal.');
                        return;
                    }
                    // By now the panel and the buttons can belong to a later search.
                    var current = attempt === state.searchAttempt;
                    // While OLIS has not confirmed the end of an override, the clinician can refuse again.
                    if (current && consentPanel && resp.withdrawn !== false) {
                        consentPanel.classList.add('d-none');
                    }
                    // The server no longer files or prints what was found under the refused override.
                    if (current && state.overrideApplied) {
                        [importBtn, pdfBtn].forEach(function (button) {
                            if (button) {
                                button.disabled = true;
                            }
                        });
                    }
                    showStatus(resp.withdrawn === false ? 'warning' : 'info',
                            resp.message || 'Consent override refused and recorded.');
                });
            });
        }

        var cancelBtn = el('olisConsentCancelBtn');
        if (cancelBtn) {
            cancelBtn.addEventListener('click', function () {
                endViewlet('CONTEXT_ABANDONED');
                recordDecision('CANCEL').then(function (resp) {
                    if (!resp || !resp.ok) {
                        showStatus('danger', (resp && (resp.message || resp.errorCode))
                                || 'Unable to record consent cancellation.');
                        return;
                    }
                    if (consentPanel) {
                        consentPanel.classList.add('d-none');
                    }
                });
            });
        }

        window.addEventListener('message', function (evt) {
            if (!state.pcoiOrigin || evt.origin !== state.pcoiOrigin
                    || !pcoiFrame || evt.source !== pcoiFrame.contentWindow) {
                return;
            }
            var answer = readViewletAnswer(evt.data);
            if (!answer) {
                return;
            }
            closeViewlet();
            if (continueBtn) {
                continueBtn.disabled = true;
            }
            postForm(root.getAttribute('data-viewlet-outcome-url'), {
                demographicNo: state.viewletPatient,
                ending: 'MESSAGE',
                success: answer.success,
                error: answer.error,
                utility: answer.utility,
                dropped: answer.dropped || ''
            }, true).then(function (resp) {
                if (resp.noAnswer) {
                    showStatus('danger', pageText('consent-not-recorded'));
                    return;
                }
                if (!resp.ok) {
                    showStatus('danger', resp.message || resp.errorCode || 'Unable to record PCOI viewlet outcome.');
                    return;
                }
                var notice = consentStepNotice(resp.finalOutcome, answer);
                if (resp.retrySearch) {
                    executeQuery(!!resp.overrideGranted, notice);
                } else if (notice) {
                    showStatus(notice.level, notice.text);
                }
            }).finally(function () {
                if (continueBtn) {
                    continueBtn.disabled = false;
                }
            });
        });

        if (importBtn) {
            var importResults = function (chart, resultHandle, patientConfirmed) {
                return postForm(root.getAttribute('data-import-url'), {
                    demographicNo: chart,
                    resultHandle: resultHandle,
                    patientConfirmed: patientConfirmed
                }).then(function (resp) {
                    if (resp.ok) {
                        showImported(resp.imported || [], resp.otherPatients, resp.mergedInto);
                    } else if (resp.noAnswer) {
                        // Reports are stored one by one, so any number of them can be in the chart by now.
                        showStatus('danger', pageText('import-unknown'));
                    } else if (resp.errorCode === 'PATIENT_NOT_CONFIRMED' && window.confirm(resp.message)) {
                        return importResults(chart, resultHandle, 'true');
                    } else {
                        showStatus('danger', resp.message || resp.errorCode || 'Import failed.');
                    }
                });
            };
            importBtn.addEventListener('click', function () {
                var resultHandle = state.lastResultHandle;
                // A large answer takes a moment to store. A second click in that time would send it again.
                importBtn.disabled = true;
                importResults(el('olisDemographicNo') ? el('olisDemographicNo').value : '', resultHandle, '').then(function () {
                    // A search made in the meantime has already set the button for its own results.
                    if (state.lastResultHandle === resultHandle) {
                        importBtn.disabled = false;
                    }
                });
            });
        }

        if (pdfBtn) {
            pdfBtn.addEventListener('click', function () {
                var pdfForm = el('olisPdfPostForm');
                if (!pdfForm || !state.lastResultHandle) {
                    return;
                }
                el('olisPdfDemographicNo').value = el('olisDemographicNo') ? el('olisDemographicNo').value : '';
                el('olisPdfResultHandle').value = state.lastResultHandle;
                el('olisPdfFormat').value = state.lastFormat;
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
