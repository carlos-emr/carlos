/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
 * The DHDR page's five views (plan section 11.3): drug and pharmacy service summaries, their
 * comparative views beside the CARLOS prescriptions, and the in-place detail of any event.
 *
 * The server sends every event already ordered most recent first, with its group key, the
 * values each filter offers, and the totals. This script only arranges what it was given:
 * it filters, then groups what the filter leaves, sorts, and writes the rows. Every value is
 * written with textContent; nothing from DHDR is ever parsed as markup.
 *
 * Requirements served here: DHDR03.01 (views and totals), DHDR03.04 (filters and their chips),
 * DHDR03.05 (sort, both directions, marked), DHDR04.02 and DHDR07.02 (groups after filtering),
 * DHDR04.03 and DHDR07.03 (collapsed by default, expand and collapse one or all), DHDR05.01,
 * DHDR05.03, DHDR08.01 and DHDR08.02 (comparative views and the show or hide toggle), DHDR06.01
 * (detail) and decision D14 (the columns a user may hide, the current-prescriptions switch).
 *
 * @since 2026-12-08
 */
(function (window) {
    'use strict';

    var doc = window.document;
    var ALL = '__all__';
    var NONE = '__none__';
    var FILTERS = ['genericName', 'dispensedDay', 'prescriber'];
    var FILTER_LABELS = {
        genericName: 'label.filter.genericName',
        dispensedDay: 'label.filter.dispensedDate',
        prescriber: 'label.filter.prescriber'
    };

    /** Columns of the drug views (DHDR04.01 a to p). */
    var DRUG_COLUMNS = [
        {field: 'dispensedDate', label: 'col.dispensedDate', sort: 'date', render: dispensedDateCell},
        {field: 'pickupDate', label: 'col.pickupDate'},
        {field: 'genericName', label: 'col.genericName', sort: 'name', render: genericNameCell},
        {field: 'strength', label: 'col.strength', render: strengthCell},
        {field: 'dosageForm', label: 'col.dosageForm'},
        {field: 'dose', label: 'col.dose'},
        {field: 'frequency', label: 'col.frequency', render: frequencyCell},
        {field: 'daysSupply', label: 'col.daysSupply'},
        {field: 'quantity', label: 'col.quantity'},
        {field: 'refillsRemaining', label: 'col.refillsRemaining'},
        {field: 'quantityRemaining', label: 'col.quantityRemaining'},
        {field: 'prescriber', label: 'col.prescriber'},
        {field: 'prescriberPhone', label: 'col.prescriberPhone', hide: 'prescriberPhone'},
        {field: 'pharmacyName', label: 'col.pharmacy'},
        {field: 'pharmacyFax', label: 'col.pharmacyFax'}
    ];

    /** Columns of the pharmacy service views (DHDR07.01 a to h). */
    var SERVICE_COLUMNS = [
        {field: 'dispensedDate', label: 'col.dispensedDate', sort: 'date', render: dispensedDateCell},
        {field: 'pickupDate', label: 'col.pickupDate'},
        {field: 'serviceType', label: 'col.serviceType'},
        {field: 'serviceDescription', label: 'col.serviceDescription', sort: 'name'},
        {field: 'rxNumber', label: 'col.rxNumber'},
        {field: 'pharmacyName', label: 'col.pharmacy', hide: 'pharmacy'},
        {field: 'pharmacist', label: 'col.pharmacist', hide: 'pharmacist'},
        {field: 'pharmacyFax', label: 'col.pharmacyFax', hide: 'pharmacyFax'}
    ];

    /** Columns of the CARLOS prescriptions (DHDR05.02 a to j). */
    var EMR_COLUMNS = [
        {field: 'prescribedDate', label: 'emr.prescribedDate', sort: 'date'},
        {field: 'din', label: 'emr.din'},
        {field: 'name', label: 'emr.name', sort: 'name'},
        {field: 'strength', label: 'emr.strength'},
        {field: 'dose', label: 'emr.dose'},
        {field: 'frequency', label: 'emr.frequency'},
        {field: 'duration', label: 'emr.duration'},
        {field: 'quantity', label: 'emr.quantity'},
        {field: 'repeats', label: 'emr.repeats'},
        {field: 'refillDuration', label: 'emr.refillDuration'},
        {field: 'refillQuantity', label: 'emr.refillQuantity'},
        {field: 'prescriber', label: 'emr.prescriber'},
        {field: 'current', label: 'emr.status', render: emrStatusCell}
    ];

    /** Everything a drug dispense's detail shows: summary a to p and detail b to h (DHDR06.01). */
    var DRUG_DETAIL = [
        ['status', 'col.status'], ['dispensedDate', 'col.dispensedDate'], ['pickupDate', 'col.pickupDate'],
        ['genericName', 'col.genericName'], ['productName', 'col.productName'],
        ['ingredients', 'col.ingredients'], ['strength', 'col.strength'], ['dosageForm', 'col.dosageForm'],
        ['dose', 'col.dose'], ['frequency', 'col.frequency'], ['instructions', 'col.instructions'],
        ['route', 'col.route'], ['patientInstruction', 'col.patientInstruction'],
        ['daysSupply', 'col.daysSupply'], ['quantity', 'col.quantity'],
        ['refillsRemaining', 'col.refillsRemaining'], ['quantityRemaining', 'col.quantityRemaining'],
        ['prescriberFirstName', 'col.prescriberFirstName'], ['prescriberLastName', 'col.prescriberLastName'],
        ['prescriberPhone', 'col.prescriberPhone'], ['pharmacyName', 'col.pharmacy'],
        ['pharmacyFax', 'col.pharmacyFax'], ['drugIdentifier', 'col.din'], ['reasonsForUse', 'col.reasonsForUse'],
        ['rxNumber', 'col.rxNumber'], ['otherRxNumber', 'col.otherRxNumber'], ['prescriberId', 'col.prescriberId'],
        ['regulatoryBody', 'col.regulatoryBody'], ['pharmacist', 'col.pharmacist'],
        ['pharmacyPhone', 'col.pharmacyPhone'], ['category', 'col.category']
    ];

    /** Everything a pharmacy service's detail shows. */
    var SERVICE_DETAIL = [
        ['status', 'col.status'], ['dispensedDate', 'col.dispensedDate'], ['pickupDate', 'col.pickupDate'],
        ['serviceType', 'col.serviceType'], ['serviceDescription', 'col.serviceDescription'],
        ['rxNumber', 'col.rxNumber'], ['otherRxNumber', 'col.otherRxNumber'], ['pharmacyName', 'col.pharmacy'],
        ['pharmacist', 'col.pharmacist'], ['pharmacyFax', 'col.pharmacyFax'], ['pharmacyPhone', 'col.pharmacyPhone'],
        ['genericName', 'col.genericName'], ['productName', 'col.productName'], ['ingredients', 'col.ingredients'],
        ['prescriber', 'col.prescriber'], ['drugIdentifier', 'col.din'],
        ['category', 'col.category']
    ];

    // ------------------------------------------------------------------ helpers

    function text(labels, key, values) {
        var template = Object.prototype.hasOwnProperty.call(labels, key) ? labels[key] : key;
        var args = values || [];
        return String(template).replace(/\{(\d+)\}/g, function (match, index) {
            var i = parseInt(index, 10);
            return i < args.length ? String(args[i]) : match;
        });
    }

    /** How long the live region stays empty before a message, so it is read as a new one. */
    var ANNOUNCE_DELAY_MS = 50;

    /**
     * Says a message through the page's live region. Messages that come within a moment of each
     * other, from either DHDR script, are said together: one written over another before a
     * screen reader read it would be lost. A passing message (work under way) is said only when
     * nothing else comes in that moment: a quick answer replaces it, rather than being read after
     * news that is already out of date.
     *
     * @param {?Element} region the live region
     * @param {string} message what to say; nothing is said for an empty message
     * @param {boolean} [passing] true for a message that what follows makes out of date
     */
    function announce(region, message, passing) {
        if (!region || !message) {
            return;
        }
        var pending = region.dhdrPending || [];
        pending.push({text: message, passing: !!passing});
        region.dhdrPending = pending;
        region.textContent = '';
        window.clearTimeout(region.dhdrAnnounceTimer);
        region.dhdrAnnounceTimer = window.setTimeout(function () {
            var said = region.dhdrPending || [];
            region.dhdrPending = [];
            var lasting = said.filter(function (entry) {
                return !entry.passing;
            });
            var spoken = lasting.length ? lasting : said.slice(-1);
            region.textContent = spoken.map(function (entry) {
                return entry.text;
            }).join(' ');
        }, ANNOUNCE_DELAY_MS);
    }

    /**
     * Drops passing messages not yet said: news that reaches the user another way, such as an
     * alert, makes them out of date as a message said through the region would.
     *
     * @param {?Element} region the live region
     */
    function dropPassing(region) {
        if (region && region.dhdrPending) {
            region.dhdrPending = region.dhdrPending.filter(function (entry) {
                return !entry.passing;
            });
        }
    }

    function element(tag, className, content) {
        var node = doc.createElement(tag);
        if (className) {
            node.className = className;
        }
        if (content !== undefined && content !== null) {
            node.textContent = String(content);
        }
        return node;
    }

    function icon(name) {
        var node = element('i', 'fa-solid ' + name);
        node.setAttribute('aria-hidden', 'true');
        return node;
    }

    function value(row, field) {
        var v = row[field];
        return v === undefined || v === null ? '' : String(v);
    }

    /**
     * Whether a row's value is the one a filter chose. The server merges the generic-name and
     * prescriber options without regard to case (one option for "FAKEDRUG" and "Fakedrug"), so
     * those two compare without case here too; the dispensed day is a date and compares exactly.
     */
    function filterMatches(name, rowValue, chosen) {
        if (name === 'dispensedDay') {
            return rowValue === chosen;
        }
        return rowValue.toUpperCase().toLowerCase() === String(chosen).toUpperCase().toLowerCase();
    }

    /** Whether an event counts: a reversed or uncompleted one is listed, but not as something the patient received. */
    function counts(row) {
        return !row.notCompleted;
    }

    /** The first column of every list, which cannot be hidden, so it carries the event's mark. */
    function dispensedDateCell(td, row) {
        td.appendChild(doc.createTextNode(value(row, 'dispensedDate')));
        if (row.status) {
            td.appendChild(doc.createTextNode(' '));
            td.appendChild(element('span', 'badge ' + (counts(row) ? 'text-bg-light border' : 'text-bg-danger'),
                row.status));
        }
    }

    /**
     * The generic name with the product's own name and its ingredients beneath it. Without a generic
     * name the first of those stands in the cell, under its own label: it is not a generic name.
     */
    function genericNameCell(td, row, labels) {
        var others = [['productName', 'col.productName'], ['ingredients', 'col.ingredients']].filter(function (item) {
            return value(row, item[0]);
        });
        var generic = value(row, 'genericName');
        td.appendChild(doc.createTextNode(generic || (others.length ? value(row, others[0][0]) : '')));
        if (row.category) {
            td.appendChild(doc.createTextNode(' '));
            td.appendChild(element('span', 'badge text-bg-light border', row.category));
        }
        others.forEach(function (item, index) {
            var name = text(labels, item[1]);
            td.appendChild(element('div', 'small text-body-secondary',
                generic || index > 0 ? name + ': ' + value(row, item[0]) : name));
        });
    }

    function strengthCell(td, row, labels) {
        td.appendChild(doc.createTextNode(value(row, 'strength')));
        if (row.strengthIsProductDescription && row.strength) {
            td.appendChild(element('div', 'small text-body-secondary', text(labels, 'col.productDescription')));
        }
    }

    function frequencyCell(td, row, labels) {
        td.appendChild(doc.createTextNode(value(row, 'frequency')));
        if (row.instructions) {
            td.appendChild(element('div', 'small text-body-secondary', row.instructions));
        }
        if (row.patientInstruction) {
            td.appendChild(element('div', 'small text-body-secondary',
                text(labels, 'col.patientInstruction') + ': ' + row.patientInstruction));
        }
    }

    function emrStatusCell(td, row, labels) {
        var key = row.archived ? 'label.emr.archived' : (row.current ? 'label.emr.current' : 'label.emr.past');
        var css = row.archived ? 'text-bg-secondary' : (row.current ? 'text-bg-success' : 'text-bg-light border');
        td.appendChild(element('span', 'badge ' + css, text(labels, key)));
    }

    function compareText(a, b) {
        return a < b ? -1 : (a > b ? 1 : 0);
    }

    // ------------------------------------------------------------------ the views

    /**
     * Binds the views to the DHDR page.
     *
     * @param {HTMLElement} root the page's results section
     * @param {Object} labels the page's labels, keys without the "dhdr.history." prefix
     * @param {HTMLElement} toolbar the toolbar the four views share
     * @return {{show: function(Object), clear: function(), refreshScope: function()}}
     */
    function create(root, labels, toolbar) {
        var state = {
            result: null,
            view: 'drugSummary',
            sort: {key: 'date', dir: 'desc'},
            hidden: {},
            dhdrHidden: false,
            emrCurrentOnly: false,
            scopes: {
                drug: {filters: {}, expanded: {}, details: {}},
                service: {filters: {}, expanded: {}, details: {}}
            }
        };

        function scopeOf(view) {
            return view.indexOf('service') === 0 ? 'service' : 'drug';
        }

        function isComparative(view) {
            return /Comparative$/.test(view);
        }

        function events(scope) {
            if (!state.result) {
                return [];
            }
            return (scope === 'service' ? state.result.serviceEvents : state.result.drugEvents) || [];
        }

        function filterOptions(scope) {
            var options = state.result && (scope === 'service' ? state.result.serviceFilters : state.result.drugFilters);
            return options || {genericNames: [], prescribers: [], dispensedDates: []};
        }

        function matches(row, filters) {
            for (var i = 0; i < FILTERS.length; i++) {
                var name = FILTERS[i];
                if (Object.prototype.hasOwnProperty.call(filters, name) && filters[name] !== null) {
                    if (!filterMatches(name, value(row, name), filters[name])) {
                        return false;
                    }
                }
            }
            return true;
        }

        function filtered(scope) {
            var filters = state.scopes[scope].filters;
            return events(scope).filter(function (row) {
                return matches(row, filters);
            });
        }

        function hasActiveFilter(scope) {
            var filters = state.scopes[scope].filters;
            return FILTERS.some(function (name) {
                return Object.prototype.hasOwnProperty.call(filters, name) && filters[name] !== null;
            });
        }

        /** Most recent first, the order the server sent; ties keep that order. */
        function byDateDesc(a, b) {
            if (a.dispensedSort !== b.dispensedSort) {
                return b.dispensedSort - a.dispensedSort;
            }
            return a.__order - b.__order;
        }

        function sortRows(rows, dateOf, nameOf) {
            var dir = state.sort.dir === 'asc' ? 1 : -1;
            return rows.slice().sort(function (a, b) {
                var result;
                if (state.sort.key === 'name') {
                    result = compareText(nameOf(a), nameOf(b)) * dir;
                    if (result === 0) {
                        result = dateOf(b) - dateOf(a);
                    }
                } else {
                    result = (dateOf(a) - dateOf(b)) * dir;
                }
                return result !== 0 ? result : a.__order - b.__order;
            });
        }

        function eventDate(row) {
            return row.dispensedSort;
        }

        function eventName(row) {
            return row.genericSort || '';
        }

        /**
         * Groups the events the filter left (DHDR04.02, DHDR07.02). A group is two or more events
         * with one key, shown as its most recent event that counts; the entries are ordered as the
         * sort says, a group by the event it is shown as or by its name.
         */
        function grouped(rows) {
            var byKey = {};
            var keys = [];
            rows.forEach(function (row) {
                var key = row.groupKey || row.id;
                if (!byKey[key]) {
                    byKey[key] = [];
                    keys.push(key);
                }
                byKey[key].push(row);
            });
            var entries = keys.map(function (key) {
                var members = byKey[key].slice().sort(byDateDesc);
                var head = members.filter(counts)[0] || members[0];
                return {key: key, head: head, members: members, dispensedSort: head.dispensedSort,
                    genericSort: head.genericSort, __order: head.__order};
            });
            return sortRows(entries, eventDate, eventName);
        }

        // -------------------------------------------------------------- headers

        function columnsFor(list) {
            if (list === 'emr') {
                return EMR_COLUMNS;
            }
            return list === 'service' ? SERVICE_COLUMNS : DRUG_COLUMNS;
        }

        function visibleColumns(list) {
            return columnsFor(list).filter(function (column) {
                return !column.hide || !state.hidden[column.hide];
            });
        }

        function renderHead(table, list, summary) {
            var thead = table.tHead;
            thead.textContent = '';
            var tr = element('tr');
            if (summary) {
                var groupTh = element('th');
                groupTh.scope = 'col';
                groupTh.appendChild(element('span', 'visually-hidden', text(labels, 'col.group')));
                tr.appendChild(groupTh);
            }
            visibleColumns(list).forEach(function (column) {
                var th = element('th', 'text-nowrap', text(labels, column.label));
                th.scope = 'col';
                if (column.sort) {
                    th.setAttribute('aria-sort', state.sort.key === column.sort
                        ? (state.sort.dir === 'asc' ? 'ascending' : 'descending') : 'none');
                }
                tr.appendChild(th);
            });
            if (list !== 'emr') {
                var detailTh = element('th');
                detailTh.scope = 'col';
                detailTh.appendChild(element('span', 'visually-hidden', text(labels, 'col.details')));
                tr.appendChild(detailTh);
            }
            thead.appendChild(tr);
        }

        // -------------------------------------------------------------- rows

        function cellsFor(tr, row, list) {
            visibleColumns(list).forEach(function (column) {
                var td = element('td');
                if (column.render) {
                    column.render(td, row, labels);
                } else {
                    td.textContent = value(row, column.field);
                }
                tr.appendChild(td);
            });
        }

        function detailButton(row, scope, tableId) {
            var open = !!state.scopes[scope].details[tableId + row.id];
            var button = element('button', 'btn btn-link btn-sm p-0 text-nowrap');
            button.type = 'button';
            button.setAttribute('data-detail', row.id);
            button.setAttribute('aria-expanded', open ? 'true' : 'false');
            button.appendChild(icon(open ? 'fa-chevron-down' : 'fa-chevron-right'));
            button.appendChild(doc.createTextNode(' ' + text(labels, 'btn.details')));
            return button;
        }

        function detailRow(row, scope, span) {
            var tr = element('tr', 'dhdr-detail');
            var td = element('td');
            td.colSpan = span;
            var dl = element('dl', 'row mb-0 small');
            (scope === 'service' ? SERVICE_DETAIL : DRUG_DETAIL).forEach(function (item) {
                var field = item[0];
                var key = item[1];
                if ((field === 'status' || field === 'ingredients') && !row[field]) {
                    return;
                }
                if (field === 'drugIdentifier' && row.drugIdentifierType === 'PIN') {
                    key = 'col.pin';
                }
                if (field === 'strength' && row.strengthIsProductDescription) {
                    key = 'col.productDescription';
                }
                dl.appendChild(element('dt', 'col-sm-4 col-lg-3', text(labels, key)));
                dl.appendChild(element('dd', 'col-sm-8 col-lg-9 mb-1', value(row, field)));
            });
            td.appendChild(dl);
            tr.appendChild(td);
            return tr;
        }

        /**
         * Whose record the event above it is, when that is not the chart's patient. Always shown: a
         * user cannot check what is behind a button nothing points to.
         */
        function patientRow(patient, span) {
            var danger = patient.level === 'danger';
            var tr = element('tr', 'dhdr-event-patient ' + (danger ? 'table-danger' : 'table-warning'));
            var td = element('td', 'small');
            td.colSpan = span;
            var line = element('div');
            line.appendChild(icon(danger ? 'fa-triangle-exclamation' : 'fa-not-equal'));
            line.appendChild(doc.createTextNode(' '));
            line.appendChild(element('strong', null, patient.text));
            (patient.items || []).forEach(function (item, index) {
                var shown = item.value || '';
                if (item.mark) {
                    shown = shown ? shown + ' (' + item.mark + ')' : item.mark;
                }
                line.appendChild(doc.createTextNode(index ? ' | ' : ' '));
                line.appendChild(element(item.mark ? 'strong' : 'span', null, item.label + ': ' + shown));
            });
            td.appendChild(line);
            tr.appendChild(td);
            return tr;
        }

        function eventRow(tbody, row, scope, summary, tableId, span, child) {
            var tr = element('tr', child ? 'dhdr-group-member' : '');
            tr.classList.toggle('dhdr-not-completed', !counts(row));
            tr.setAttribute('data-row', row.id);
            if (summary) {
                tr.appendChild(element('td'));
            }
            cellsFor(tr, row, scope);
            var last = element('td', 'text-end');
            last.appendChild(detailButton(row, scope, tableId));
            tr.appendChild(last);
            tbody.appendChild(tr);
            if (row.patient) {
                tbody.appendChild(patientRow(row.patient, span));
            }
            if (state.scopes[scope].details[tableId + row.id]) {
                tbody.appendChild(detailRow(row, scope, span));
            }
        }

        function groupRow(tbody, entry, scope, tableId, span) {
            var open = !!state.scopes[scope].expanded[entry.key];
            var tr = element('tr', 'table-light dhdr-group');
            tr.classList.toggle('dhdr-not-completed', !counts(entry.head));
            var counted = entry.members.filter(counts).length;
            var first = element('td', 'text-nowrap');
            var button = element('button', 'btn btn-sm btn-outline-secondary py-0');
            button.type = 'button';
            button.setAttribute('data-group', entry.key);
            button.setAttribute('aria-expanded', open ? 'true' : 'false');
            button.appendChild(icon(open ? 'fa-chevron-down' : 'fa-chevron-right'));
            button.appendChild(doc.createTextNode(' '));
            button.appendChild(icon('fa-layer-group'));
            button.appendChild(doc.createTextNode(' '));
            button.appendChild(element('span', 'badge text-bg-primary', counted));
            if (counted < entry.members.length) {
                button.appendChild(doc.createTextNode(' '));
                button.appendChild(element('span', 'badge text-bg-danger',
                    text(labels, 'label.notCounted', [entry.members.length - counted])));
            }
            var patients = entry.members.filter(function (member) {
                return member.patient;
            });
            if (patients.length) {
                var danger = patients.some(function (member) {
                    return member.patient.level === 'danger';
                });
                button.appendChild(doc.createTextNode(' '));
                button.appendChild(element('span', 'badge ' + (danger ? 'text-bg-danger' : 'text-bg-warning'),
                    text(labels, 'label.eventPatient.group', [patients.length])));
            }
            button.appendChild(element('span', 'visually-hidden',
                text(labels, open ? 'label.group.collapse' : 'label.group.expand', [entry.members.length])));
            first.appendChild(button);
            tr.appendChild(first);
            cellsFor(tr, entry.head, scope);
            tr.appendChild(element('td'));
            tbody.appendChild(tr);
            if (open) {
                entry.members.forEach(function (member) {
                    eventRow(tbody, member, scope, true, tableId, span, true);
                });
            }
        }

        function renderEventTable(table, scope, layout) {
            var summary = layout === 'summary';
            var tableId = scope + '-' + layout + '-';
            renderHead(table, scope, summary);
            var tbody = table.tBodies[0];
            tbody.textContent = '';
            var span = visibleColumns(scope).length + (summary ? 2 : 1);
            var rows = filtered(scope);
            if (rows.length === 0) {
                var empty = element('tr');
                var td = element('td', 'text-body-secondary fst-italic',
                    text(labels, events(scope).length === 0 ? 'label.noEvents' : 'label.noEventsMatch'));
                td.colSpan = span;
                empty.appendChild(td);
                tbody.appendChild(empty);
                return;
            }
            if (summary) {
                grouped(rows).forEach(function (entry) {
                    if (entry.members.length > 1) {
                        groupRow(tbody, entry, scope, tableId, span);
                    } else {
                        eventRow(tbody, entry.head, scope, true, tableId, span, false);
                    }
                });
            } else {
                sortRows(rows, eventDate, eventName).forEach(function (row) {
                    eventRow(tbody, row, scope, false, tableId, span, false);
                });
            }
        }

        function emrRows() {
            var rows = (state.result && state.result.emrMedications) || [];
            rows.forEach(function (row, index) {
                row.__order = index;
            });
            if (state.emrCurrentOnly) {
                rows = rows.filter(function (row) {
                    return row.current && !row.archived;
                });
            }
            return sortRows(rows, function (row) {
                return row.dateSort;
            }, function (row) {
                return row.genericSort || '';
            });
        }

        function renderEmrTable(table) {
            renderHead(table, 'emr', false);
            var tbody = table.tBodies[0];
            tbody.textContent = '';
            var rows = emrRows();
            if (rows.length === 0) {
                var empty = element('tr');
                var td = element('td', 'text-body-secondary fst-italic', text(labels, 'label.noEmrMedications'));
                td.colSpan = EMR_COLUMNS.length;
                empty.appendChild(td);
                tbody.appendChild(empty);
                return;
            }
            rows.forEach(function (row) {
                var tr = element('tr', row.archived ? 'text-body-secondary' : '');
                cellsFor(tr, row, 'emr');
                tbody.appendChild(tr);
            });
        }

        // -------------------------------------------------------------- toolbar

        function optionLabel(raw) {
            return raw === '' ? text(labels, 'label.filter.none') : raw;
        }

        function fillFilters() {
            var scope = scopeOf(state.view);
            var options = filterOptions(scope);
            var sources = {genericName: options.genericNames, dispensedDay: options.dispensedDates,
                prescriber: options.prescribers};
            FILTERS.forEach(function (name) {
                var select = toolbar.querySelector('select[data-filter="' + name + '"]');
                if (!select) {
                    return;
                }
                select.textContent = '';
                var all = element('option', null, text(labels, 'label.filter.all'));
                all.value = ALL;
                select.appendChild(all);
                (sources[name] || []).forEach(function (raw) {
                    var option = element('option', null, optionLabel(raw));
                    option.value = raw === '' ? NONE : raw;
                    select.appendChild(option);
                });
                var current = state.scopes[scope].filters[name];
                select.value = current === undefined || current === null ? ALL : (current === '' ? NONE : current);
            });
        }

        function renderChips() {
            var holder = toolbar.querySelector('#dhdrFilterChips');
            holder.textContent = '';
            var scope = scopeOf(state.view);
            var filters = state.scopes[scope].filters;
            FILTERS.forEach(function (name) {
                if (!Object.prototype.hasOwnProperty.call(filters, name) || filters[name] === null) {
                    return;
                }
                var chipText = text(labels, FILTER_LABELS[name]) + ': ' + optionLabel(filters[name]);
                var chip = element('span', 'badge rounded-pill text-bg-primary d-inline-flex align-items-center gap-1');
                chip.appendChild(element('span', null, chipText));
                var close = element('button', 'btn-close btn-close-white');
                close.type = 'button';
                close.setAttribute('data-remove-filter', name);
                close.setAttribute('aria-label', text(labels, 'btn.removeFilter', [chipText]));
                chip.appendChild(close);
                holder.appendChild(chip);
            });
        }

        function renderCounts() {
            var drug = events('drug').filter(counts).length;
            var service = events('service').filter(counts).length;
            var emr = ((state.result && state.result.emrMedications) || []).length;
            root.querySelectorAll('[data-count]').forEach(function (badge) {
                var kind = badge.getAttribute('data-count');
                badge.textContent = String(kind === 'drug' ? drug : (kind === 'service' ? service : emr));
            });
            var scope = scopeOf(state.view);
            var shown = toolbar.querySelector('#dhdrShownCount');
            var total = events(scope).filter(counts).length;
            var rows = filtered(scope);
            var counted = rows.filter(counts).length;
            shown.textContent = hasActiveFilter(scope)
                ? text(labels, 'label.shownOf', [counted, total]) + (counted < rows.length
                    ? ' (' + text(labels, 'label.notCounted', [rows.length - counted]) + ')' : '') : '';
        }

        function renderSortButtons() {
            toolbar.querySelectorAll('[data-sort]').forEach(function (button) {
                var active = button.getAttribute('data-sort') === state.sort.key;
                button.classList.toggle('active', active);
                button.setAttribute('aria-pressed', active ? 'true' : 'false');
                var glyph = button.querySelector('i');
                if (glyph) {
                    glyph.className = 'fa-solid ' + (active && state.sort.dir === 'asc'
                        ? 'fa-arrow-up-wide-short' : 'fa-arrow-down-wide-short');
                }
                button.title = active ? text(labels, state.sort.dir === 'asc' ? 'label.sort.ascending'
                    : 'label.sort.descending') : '';
            });
        }

        function renderToolbarScope() {
            var scope = scopeOf(state.view);
            var comparative = isComparative(state.view);
            toolbar.querySelectorAll('[data-summary-only]').forEach(function (node) {
                node.hidden = comparative;
            });
            toolbar.querySelectorAll('[data-comparative-only]').forEach(function (node) {
                node.hidden = !comparative;
            });
            toolbar.querySelectorAll('[data-column-scope]').forEach(function (node) {
                node.hidden = node.getAttribute('data-column-scope') !== scope;
            });
            var toggle = toolbar.querySelector('#dhdrToggleDhdrSide');
            if (toggle) {
                toggle.setAttribute('aria-pressed', state.dhdrHidden ? 'false' : 'true');
                toggle.querySelector('i').className = 'fa-solid ' + (state.dhdrHidden ? 'fa-eye' : 'fa-eye-slash');
                toggle.querySelector('span').textContent = text(labels, state.dhdrHidden ? 'btn.showDhdr' : 'btn.hideDhdr');
            }
            root.querySelectorAll('[data-dhdr-side]').forEach(function (side) {
                side.hidden = state.dhdrHidden;
            });
            fillFilters();
            renderChips();
            renderSortButtons();
            renderCounts();
        }

        function renderTables() {
            root.querySelectorAll('table[data-list]').forEach(function (table) {
                var list = table.getAttribute('data-list');
                if (list === 'emr') {
                    renderEmrTable(table);
                } else {
                    renderEventTable(table, list, table.getAttribute('data-layout'));
                }
            });
        }

        function render() {
            renderTables();
            renderToolbarScope();
        }

        // -------------------------------------------------------------- events

        toolbar.addEventListener('change', function (event) {
            var target = event.target;
            var scope = scopeOf(state.view);
            if (target.matches('select[data-filter]')) {
                var name = target.getAttribute('data-filter');
                var chosen = target.value;
                state.scopes[scope].filters[name] = chosen === ALL ? null : (chosen === NONE ? '' : chosen);
                render();
            } else if (target.matches('input[data-column]')) {
                state.hidden[target.getAttribute('data-column')] = !target.checked;
                renderTables();
            }
        });

        toolbar.addEventListener('click', function (event) {
            var target = event.target.closest('button');
            if (!target || !toolbar.contains(target)) {
                return;
            }
            var scope = scopeOf(state.view);
            if (target.hasAttribute('data-sort')) {
                var key = target.getAttribute('data-sort');
                if (state.sort.key === key) {
                    state.sort.dir = state.sort.dir === 'asc' ? 'desc' : 'asc';
                } else {
                    state.sort = {key: key, dir: key === 'name' ? 'asc' : 'desc'};
                }
                render();
            } else if (target.hasAttribute('data-remove-filter')) {
                state.scopes[scope].filters[target.getAttribute('data-remove-filter')] = null;
                render();
                var select = toolbar.querySelector('select[data-filter]');
                if (select) {
                    select.focus();
                }
            } else if (target.id === 'dhdrExpandAll' || target.id === 'dhdrCollapseAll') {
                var expand = target.id === 'dhdrExpandAll';
                var expanded = {};
                if (expand) {
                    grouped(filtered(scope)).forEach(function (entry) {
                        if (entry.members.length > 1) {
                            expanded[entry.key] = true;
                        }
                    });
                }
                state.scopes[scope].expanded = expanded;
                renderTables();
            } else if (target.id === 'dhdrToggleDhdrSide') {
                state.dhdrHidden = !state.dhdrHidden;
                renderToolbarScope();
            }
        });

        root.addEventListener('click', function (event) {
            var button = event.target.closest('button[data-group], button[data-detail]');
            if (!button || !root.contains(button) || toolbar.contains(button)) {
                return;
            }
            var table = button.closest('table[data-list]');
            var scope = table.getAttribute('data-list');
            var tableId = scope + '-' + table.getAttribute('data-layout') + '-';
            var selector;
            if (button.hasAttribute('data-group')) {
                var key = button.getAttribute('data-group');
                state.scopes[scope].expanded[key] = !state.scopes[scope].expanded[key];
                selector = 'button[data-group="' + cssEscape(key) + '"]';
            } else {
                var id = tableId + button.getAttribute('data-detail');
                state.scopes[scope].details[id] = !state.scopes[scope].details[id];
                selector = 'button[data-detail="' + cssEscape(button.getAttribute('data-detail')) + '"]';
            }
            renderEventTable(table, scope, table.getAttribute('data-layout'));
            var again = table.querySelector(selector);
            if (again) {
                again.focus();
            }
        });

        root.addEventListener('change', function (event) {
            var target = event.target;
            if (target.matches('#dhdrEmrCurrentOnly, #dhdrEmrCurrentOnlyService')) {
                state.emrCurrentOnly = target.checked;
                root.querySelectorAll('#dhdrEmrCurrentOnly, #dhdrEmrCurrentOnlyService').forEach(function (box) {
                    box.checked = state.emrCurrentOnly;
                });
                root.querySelectorAll('table[data-list="emr"]').forEach(renderEmrTable);
            }
        });

        root.querySelectorAll('[data-view]').forEach(function (tab) {
            tab.addEventListener('shown.bs.tab', function () {
                state.view = tab.getAttribute('data-view');
                renderToolbarScope();
            });
        });

        function cssEscape(raw) {
            if (window.CSS && typeof window.CSS.escape === 'function') {
                return window.CSS.escape(raw);
            }
            return String(raw).replace(/["\\]/g, '\\$&');
        }

        return {
            /**
             * Shows a search's events. Filters, open groups and open details start afresh; the
             * sort, the hidden columns and the switches stay as the user left them.
             *
             * @param {Object} result the search's JSON reply
             */
            show: function (result) {
                state.result = result;
                ['drugEvents', 'serviceEvents'].forEach(function (name) {
                    (result[name] || []).forEach(function (row, index) {
                        row.__order = index;
                    });
                });
                state.scopes = {
                    drug: {filters: {}, expanded: {}, details: {}},
                    service: {filters: {}, expanded: {}, details: {}}
                };
                render();
            },
            /** Empties every view. */
            clear: function () {
                state.result = null;
                render();
            }
        };
    }

    window.CarlosDhdrViews = {
        create: create, text: text, announce: announce, dropPassing: dropPassing, filterMatches: filterMatches
    };
})(window);
