/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: extracted from HealthTrackerPage.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = null;
    let deleteModal = null;
    const renderedCharts = {};

    function trackerUrl(extra) {
        return settings.trackerRoute + '&template=' + encodeURIComponent(settings.template) + (extra || '');
    }

    function openFsPopup(width, height, url, windowName) {
        if (!settings || !settings.canWriteFlowsheet) {
            return null;
        }
        return window.popup(width, height, url, windowName);
    }

    function showAddBox(card) {
        if (!card) {
            return;
        }
        const box = card.querySelector('.add-box');
        if (box) {
            box.style.display = '';
        }
    }

    function showValidationAlert(prefix, message) {
        const alertBox = document.getElementById('validation-alert');
        const body = document.getElementById('validation-alert-body');
        if (!alertBox || !body) {
            return;
        }
        body.replaceChildren();
        const strong = document.createElement('strong');
        strong.textContent = prefix;
        body.appendChild(strong);
        body.appendChild(document.createTextNode(' ' + message));
        alertBox.style.display = '';
    }

    function buildPopoverContent(el) {
        const container = document.createElement('div');
        const recommendation = el.getAttribute('data-recommendation');
        const guideline = el.getAttribute('data-guideline');
        const enteredBy = el.getAttribute('data-entered-by');
        const comment = el.getAttribute('data-comment');

        if (recommendation !== null || guideline !== null) {
            if (recommendation) {
                const span = document.createElement('span');
                span.style.color = 'red';
                span.textContent = recommendation;
                container.appendChild(span);
                container.appendChild(document.createElement('br'));
            }
            if (guideline) {
                container.appendChild(document.createTextNode(guideline));
            }
            return container;
        }

        if (enteredBy) {
            container.appendChild(document.createTextNode(enteredBy));
            if (comment) {
                container.appendChild(document.createElement('br'));
                container.appendChild(document.createTextNode(comment));
            }
            return container;
        }
        return '';
    }

    function isNumeric(value) {
        return value !== '' && !isNaN(parseFloat(value)) && isFinite(value);
    }

    function convertWeight(input) {
        if (!isNumeric(input.value)) {
            return;
        }
        const kg = Math.round(parseFloat(input.value) * 10 * 0.4536) / 10;
        if (window.confirm('Are you sure you want to change ' + input.value + ' pounds to ' + kg + 'kg?')) {
            input.value = kg;
        }
    }

    function convertHeight(input) {
        const height = input.value;
        if (height.length <= 1 || height.indexOf("'") < 0) {
            return;
        }
        const feet = parseFloat(height.substring(0, height.indexOf("'")));
        const inchPart = height.substring(height.indexOf("'") + 1).replace('"', '');
        const inch = inchPart === '' ? 0 : parseFloat(inchPart);
        if (isNaN(feet) || isNaN(inch)) {
            return;
        }
        const cm = Math.round((feet * 30.48 + inch * 2.54) * 10) / 10;
        if (window.confirm('Are you sure you want to change ' + feet + ' feet ' + inch + ' inch(es) to ' + cm + 'cm?')) {
            input.value = cm;
        }
    }

    function convertWeeklyDose(input) {
        if (!isNumeric(input.value)) {
            return;
        }
        const weekly = Math.round(parseFloat(input.value) * 7 * 10) / 10;
        if (window.confirm('Are you sure you want to change ' + input.value + 'mg daily to ' + weekly + 'mg weekly?')) {
            input.value = weekly;
        }
    }

    function recalculateBmi() {
        const weight = document.getElementById('WT');
        const height = document.getElementById('HT');
        const bmi = document.getElementById('BMI');
        if (!weight || !height || !bmi) {
            return;
        }
        if (!isNumeric(weight.value) || !isNumeric(height.value) || parseFloat(height.value) <= 0) {
            return;
        }
        const metres = parseFloat(height.value) / 100;
        bmi.value = (parseFloat(weight.value) / (metres * metres)).toFixed(1);
        showAddBox(bmi.closest('.measurement-card'));
    }

    function toggleGraph(link) {
        const card = link.closest('.measurement-card');
        if (!card) {
            return;
        }
        const footer = card.querySelector('.graph-view');
        if (!footer) {
            return;
        }
        footer.style.display = '';
        const measure = card.getAttribute('data-measure');
        if (renderedCharts[measure]) {
            return;
        }
        renderedCharts[measure] = true;

        let points = JSON.parse(footer.getAttribute('data-points') || '[]');
        points = points.slice().reverse();
        const labels = points.map((p) => p.d);
        let datasets;

        if (footer.getAttribute('data-is-bp') === 'true') {
            datasets = [
                {
                    label: 'Systolic',
                    data: points.map((p) => parseFloat(String(p.v).split('/')[0])),
                    borderColor: '#0d6efd',
                    tension: 0.2
                },
                {
                    label: 'Diastolic',
                    data: points.map((p) => parseFloat(String(p.v).split('/')[1])),
                    borderColor: '#198754',
                    tension: 0.2
                }
            ];
        } else {
            datasets = [{
                label: footer.getAttribute('data-title'),
                data: points.map((p) => parseFloat(p.v)),
                borderColor: '#0d6efd',
                tension: 0.2
            }];
        }

        new window.Chart(footer.querySelector('canvas').getContext('2d'), {
            type: 'line',
            data: { labels: labels, datasets: datasets },
            options: {
                responsive: true,
                maintainAspectRatio: false,
                spanGaps: true,
                plugins: { legend: { display: true } }
            }
        });
    }

    // Called by encounter/oscarMeasurements/close.jsp after saving from a popup window.
    window.refreshEncounter = function () {
        const opener = carlosPage.opener();
        if (opener) {
            opener.location.reload();
        }
    };

    carlosPage.start('healthTracker', (root) => {
        settings = JSON.parse(root.dataset.settings || '{}');

        root.querySelectorAll('[data-top-html]').forEach((el) => {
            el.innerHTML = carlosPage.clean(el.dataset.topHtml);
            el.removeAttribute('data-top-html');
        });

        root.querySelectorAll('[data-bs-toggle="popover"]').forEach((el) => {
            const content = buildPopoverContent(el);
            new window.bootstrap.Popover(el, { html: true, content: content, sanitize: false });
        });

        if (settings.undiagnosedFlowsheetInUse) {
            const unDxEl = document.getElementById('unDxModal');
            if (unDxEl) {
                new window.bootstrap.Modal(unDxEl).show();
            }
        }

        const ycoord = document.getElementById('ycoord');
        if (ycoord && parseInt(ycoord.value, 10) > 0) {
            window.scrollTo(0, parseInt(ycoord.value, 10));
        }

        window.addEventListener('scroll', () => {
            const y = window.pageYOffset || document.documentElement.scrollTop;
            if (ycoord) {
                ycoord.value = Math.round(y);
            }
            const scrollBtn = document.getElementById('scrollToTop');
            if (scrollBtn) {
                scrollBtn.style.display = y > 60 ? 'block' : 'none';
            }
        });

        const deleteModalEl = document.getElementById('deleteModal');
        if (deleteModalEl) {
            deleteModal = new window.bootstrap.Modal(deleteModalEl);
            deleteModalEl.addEventListener('hidden.bs.modal', () => {
                document.getElementById('deleteModalLabel').textContent = 'Delete measurement';
                document.getElementById('deleteMeas').textContent = '';
                document.getElementById('deleteObsDate').textContent = '';
                document.getElementById('deleteComment').textContent = '';
                document.getElementById('deleteId').value = '';
            });
        }

        const trackerForm = document.getElementById('trackerForm');
        if (trackerForm) {
            trackerForm.addEventListener('submit', (event) => {
                const errors = document.querySelectorAll('#trackerForm .input-error').length;
                if (errors > 0) {
                    event.preventDefault();
                    showValidationAlert(
                        'Error!',
                        'There was an error saving your data, please review and correct. Total errors: ' + errors
                    );
                    return;
                }
                const save = document.querySelector('button[form="trackerForm"][value="Save All"]');
                if (save) {
                    save.disabled = true;
                    window.setTimeout(() => { save.disabled = false; }, 10000);
                }
            });
        }
    });

    carlosPage.on('click', {
        'healthTracker.popup': (control, event) => {
            event.preventDefault();
            const url = control.dataset.popupUrl || control.href;
            const width = parseInt(control.dataset.windowWidth || '700', 10);
            const height = parseInt(control.dataset.windowHeight || '900', 10);
            const windowName = control.dataset.windowName || 'trackerPopup';
            if (control.dataset.requireWrite === 'true') {
                openFsPopup(width, height, url, windowName);
            } else {
                window.popup(width, height, url, windowName);
            }
        },
        'healthTracker.applyDateRange': () => {
            const sdate = document.getElementById('flowsheetStartDate').value;
            const edate = document.getElementById('flowsheetEndDate').value;
            if (!sdate || !edate) {
                window.alert('Please choose both a start and an end date.');
                return;
            }
            window.location = trackerUrl('&sdate=' + encodeURIComponent(sdate)
                + '&edate=' + encodeURIComponent(edate));
        },
        'healthTracker.revealAddBox': (input) => {
            showAddBox(input.closest('.measurement-card'));
        },
        'healthTracker.addOverdue': () => {
            const plus = document.getElementById('plus-overdue');
            const minus = document.getElementById('minus-overdue');
            if (plus) {
                plus.style.display = plus.style.display === 'none' ? '' : 'none';
            }
            if (minus) {
                minus.style.display = minus.style.display === 'none' ? '' : 'none';
            }
            (settings.overdueMeasures || []).forEach((measure) => {
                const card = document.querySelector('.measurement-card[data-measure="' + CSS.escape(measure) + '"]');
                if (card) {
                    card.style.display = '';
                    showAddBox(card);
                }
            });
        },
        'healthTracker.expandAll': () => {
            document.querySelectorAll('.add-box').forEach((b) => { b.style.display = ''; });
        },
        'healthTracker.collapseAll': () => {
            document.querySelectorAll('.add-box').forEach((b) => { b.style.display = 'none'; });
        },
        'healthTracker.openDelete': (el) => {
            document.getElementById('deleteModalLabel').textContent = el.getAttribute('data-label') || 'Delete measurement';
            document.getElementById('deleteMeas').textContent = el.getAttribute('data-value');
            document.getElementById('deleteObsDate').textContent =
                el.getAttribute('data-entered-by') + ' \u2014 Date: ' + el.getAttribute('data-observed');
            document.getElementById('deleteComment').textContent =
                el.getAttribute('data-comment') ? 'Comment: ' + el.getAttribute('data-comment') : '';
            document.getElementById('deleteId').value = el.getAttribute('data-measurement-id');
            const button = document.getElementById('deleteButton');
            if (button) {
                button.disabled = false;
            }
            if (deleteModal) {
                deleteModal.show();
            }
        },
        'healthTracker.confirmDelete': async () => {
            const id = document.getElementById('deleteId').value;
            const ycoordValue = document.getElementById('ycoord').value;
            try {
                const response = await carlosPage.send(settings.deleteUrl, {
                    demographicNo: settings.demographicNo,
                    deleteCheckbox: id
                });
                await response.text();
                window.location = trackerUrl('&ycoord=' + encodeURIComponent(ycoordValue));
            } catch (error) {
                if (deleteModal) {
                    deleteModal.hide();
                }
                showValidationAlert('Error!', 'The measurement could not be deleted.');
                if (window.console) {
                    window.console.error(error);
                }
            }
        },
        'healthTracker.toggleGraph': (link) => {
            toggleGraph(link);
        },
        'healthTracker.closeGraph': (button) => {
            const footer = button.closest('.graph-view');
            if (footer) {
                footer.style.display = 'none';
            }
        }
    });

    carlosPage.on('keydown', {
        'healthTracker.activateKey': (control, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                control.click();
            }
        }
    });

    carlosPage.on('change', {
        'healthTracker.changeDisplay': (select) => {
            const v = select.value;
            if (v === 'All') {
                window.location = trackerUrl('');
            } else if (v === 'outOfRange') {
                window.location = trackerUrl('&show=outOfRange');
            } else if (v === 'dateRange') {
                const filter = document.getElementById('date-filter');
                if (filter) {
                    filter.style.display = filter.style.display === 'none' ? '' : 'none';
                }
            } else {
                window.location = trackerUrl('&numEle=' + encodeURIComponent(v));
            }
        }
    });

    carlosPage.on('input', {
        'healthTracker.entryInput': (input) => {
            showAddBox(input.closest('.measurement-card'));
            const kind = input.getAttribute('data-convert');
            if (kind === 'weight' || kind === 'height') {
                recalculateBmi();
            }
        }
    });

    carlosPage.on('dblclick', {
        'healthTracker.convertUnit': (input) => {
            const kind = input.getAttribute('data-convert');
            if (kind === 'weight') {
                convertWeight(input);
            } else if (kind === 'height') {
                convertHeight(input);
            } else if (kind === 'weeklyDose') {
                convertWeeklyDose(input);
            }
            recalculateBmi();
        }
    });

    carlosPage.on('blur', {
        'healthTracker.validateInput': (input) => {
            const value = input.value.trim();
            input.classList.remove('input-error', 'input-success');
            if (value === '') {
                return;
            }
            const pattern = input.getAttribute('pattern');
            const max = input.getAttribute('max');
            const min = input.getAttribute('min');
            let ok = true;
            if (pattern) {
                ok = new RegExp('^(?:' + pattern + ')$').test(value);
            } else if (max !== null || min !== null) {
                const numeric = parseFloat(value);
                ok = !isNaN(numeric)
                    && (max === null || numeric <= parseFloat(max))
                    && (min === null || numeric >= parseFloat(min));
            }
            input.classList.add(ok ? 'input-success' : 'input-error');
        }
    });
}());
