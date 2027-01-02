/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Derived from WEB-INF/jsp/oscarMDS/CreateLab.jsp and CreateLabTest.jsp.
 */
(function () {
    'use strict';

    let settings = {};
    let pendingTestRows = 0;

    function updateTestCount() {
        const container = window.jQuery('#test_container');
        const count = container.children("[id^='test_']").length;
        window.jQuery('#test_num').val(count);
        window.jQuery('#emptyTestsNotice').prop('hidden', count > 0);
        window.jQuery('form[name="testForm"] :submit').prop('disabled', count === 0 || pendingTestRows > 0);
    }

    function initCalendar(inputId, buttonId, showsTime) {
        if (typeof window.Calendar !== 'undefined' && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: inputId,
                ifFormat: showsTime ? '%Y-%m-%d %H:%M' : '%Y-%m-%d',
                showsTime: showsTime,
                button: buttonId
            });
        }
    }

    function splitName(value) {
        if (typeof value !== 'string') {
            return null;
        }
        const parts = value.split(',');
        if (parts.length > 1) {
            return [parts[0].trim(), parts[1].trim()];
        }
        return null;
    }

    carlosPage.start('mds.createLab', (root) => {
        settings = {
            searchDemoUrl: root.dataset.searchDemoUrl || '',
            searchProviderUrl: root.dataset.searchProviderUrl || '',
            createLabTestUrl: root.dataset.createLabTestUrl || '',
            confirmSave: root.dataset.confirmSave || ''
        };
        updateTestCount();
        initCalendar('lab_req_date', 'lab_req_date_cal', true);
        initCalendar('dob', 'dob_cal', false);

        const $last = window.jQuery('#lastname');
        if ($last.length && settings.searchDemoUrl) {
            $last.autocomplete({
                source: (req, res) => {
                    const url = settings.searchDemoUrl + '?' + new URLSearchParams({
                        jqueryJSON: 'true',
                        activeOnly: 'true',
                        term: req.term
                    }).toString();
                    carlosPage.get(url)
                        .then((response) => response.json())
                        .then(res)
                        .catch(() => res([]));
                },
                minLength: 2,
                focus: (event, ui) => {
                    const name = splitName(ui.item && ui.item.formattedName);
                    if (name) {
                        window.jQuery('#lastname').val(name[0]);
                        window.jQuery('#firstname').val(name[1]);
                    }
                    return false;
                },
                select: (event, ui) => {
                    const name = splitName(ui.item && ui.item.formattedName);
                    if (name) {
                        window.jQuery('#lastname').val(name[0]);
                        window.jQuery('#firstname').val(name[1]);
                    }
                    let dob = null;
                    if (ui.item && ui.item.fomattedDob) {
                        dob = ui.item.fomattedDob;
                    } else if (ui.item && ui.item.formattedDob) {
                        dob = ui.item.formattedDob;
                    } else if (ui.item && typeof ui.item.label === 'string') {
                        const dobMatch = ui.item.label.match(/\b(\d{4}-\d{2}-\d{2})\b/);
                        if (dobMatch && dobMatch[1]) {
                            dob = dobMatch[1];
                        }
                    }
                    if (dob) {
                        window.jQuery('#dob').val(dob);
                    }
                    return false;
                }
            }).autocomplete('instance')._renderItem = (ul, item) => {
                const li = window.jQuery('<li>');
                const div = window.jQuery('<div>');
                window.jQuery('<b>').text(item.label).appendTo(div);
                div.append(document.createElement('br'));
                window.jQuery('<span>').text(item.provider).appendTo(div);
                div.appendTo(li);
                return li.appendTo(ul);
            };
        }

        const $provLast = window.jQuery('#pLastname');
        if ($provLast.length && settings.searchProviderUrl) {
            $provLast.autocomplete({
                source: (req, res) => {
                    const url = settings.searchProviderUrl + '?' + new URLSearchParams({
                        term: req.term
                    }).toString();
                    carlosPage.get(url)
                        .then((response) => response.json())
                        .then(res)
                        .catch(() => res([]));
                },
                minLength: 2,
                focus: (event, ui) => {
                    const name = splitName(ui.item && ui.item.label);
                    if (name) {
                        window.jQuery('#pLastname').val(name[0]);
                        window.jQuery('#pFirstname').val(name[1]);
                    }
                    return false;
                },
                select: (event, ui) => {
                    const name = splitName(ui.item && ui.item.label);
                    if (name) {
                        window.jQuery('#pLastname').val(name[0]);
                        window.jQuery('#pFirstname').val(name[1]);
                    }
                    return false;
                }
            });
        }
    });

    carlosPage.start('mds.createLab.testRow', (row) => {
        const id = row.dataset.rowId;
        if (!id) {
            return;
        }
        initCalendar('test_' + id + '.valDate', 'test_' + id + '.valDate_cal', true);
    });

    carlosPage.on('click', {
        'mds.createLab.addTest': () => {
            const nextId = Number(window.jQuery('#next_test_id').val()) + 1;
            window.jQuery('#next_test_id').val(nextId);
            pendingTestRows++;
            updateTestCount();
            const url = (settings.createLabTestUrl || '') + '?id=' + encodeURIComponent(String(nextId));
            carlosPage.get(url)
                .then((response) => response.text())
                .then((html) => {
                    const container = document.getElementById('test_container');
                    const template = document.createElement('template');
                    template.innerHTML = html;
                    // Strip any script elements defensively; row widgets bind via data-start.
                    for (const script of template.content.querySelectorAll('script')) {
                        script.remove();
                    }
                    container.appendChild(template.content);
                    carlosPage.begin(container);
                    window.jQuery('#testLoadError').prop('hidden', document.getElementById('test_' + nextId) !== null);
                })
                .catch(() => {
                    window.jQuery('#testLoadError').prop('hidden', false);
                })
                .finally(() => {
                    pendingTestRows--;
                    updateTestCount();
                });
        },
        'mds.createLab.deleteTest': (button) => {
            const id = button.dataset.rowId;
            if (!id) {
                return;
            }
            const row = document.getElementById('test_' + id);
            if (row) {
                row.remove();
            }
            updateTestCount();
        }
    });

    carlosPage.on('submit', {
        'mds.createLab.confirmSave': (form, event) => {
            if (!form.checkValidity()) {
                form.classList.add('was-validated');
                event.preventDefault();
                event.stopPropagation();
                return;
            }
            form.classList.add('was-validated');
            if (!window.confirm(settings.confirmSave || '')) {
                event.preventDefault();
            }
        }
    });
}());
