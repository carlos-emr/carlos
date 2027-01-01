/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};
    let tags = [];
    let popupSequence = 0;

    function nextPopupName() {
        popupSequence += 1;
        return 'addPreventionData' + popupSequence;
    }

    function openPopup(width, height, url, name) {
        if (typeof window.popup === 'function') {
            window.popup(Number(height), Number(width), url, name || nextPopupName());
        } else {
            window.open(url, name || '_blank', 'width=' + width + ',height=' + height + ',scrollbars=yes,resizable=yes');
        }
    }

    function displayAll(elements) {
        for (let idx = 0; idx < elements.length; idx += 1) {
            elements[idx].classList.remove('prevention-initially-hidden');
            elements[idx].style.display = 'block';
        }
    }

    // The same history may appear in more than one classic set. A type
    // is printed once, so all its checkboxes must reflect the same choice.
    function syncPrintSelection(source) {
        for (const box of document.getElementsByName('printHP')) {
            if (box.value === source.value) {
                box.checked = source.checked;
            }
        }
    }

    function onPrint() {
        const checked = document.getElementsByName('printHP');
        for (let idx = 0; idx < checked.length; idx += 1) {
            if (checked[idx].checked) {
                return true;
            }
        }
        window.alert(settings.selectOneToPrintMessage || 'You should check at least one prevention by selecting a checkbox next to a prevention');
        return false;
    }

    /*
     * The only way the print form is sent. Its submit handler refuses every submission, because
     * the vaccine search boxes sit inside it: Enter in one of them used to submit the form
     * implicitly, so typing a vaccine printed. form.submit() fires no submit event and the
     * CARLOS CSRFGuard client adds the token to it. The form posts only the ticked type
     * names; the server reads what it prints from the chart.
     */
    function submitPrint(immunizationsOnly) {
        if (!onPrint()) {
            return;
        }
        const form = document.printFrm;
        form.immunizationOnly.value = immunizationsOnly ? 'true' : 'false';
        try {
            form.submit();
        } finally {
            form.immunizationOnly.value = 'false';
        }
    }

    function printImmOnly() {
        submitPrint(true);
    }

    function showImmunizationOnlyPrintButton() {
        const container = document.getElementById('print_buttons');
        if (!container || container.querySelector('input[name="printImmButton"]')) {
            return;
        }
        const button = document.createElement('input');
        button.type = 'button';
        button.className = 'noPrint btn btn-secondary';
        button.name = 'printImmButton';
        button.value = settings.printImmunizationsOnlyLabel || 'Print Immunizations Only';
        button.dataset.onClick = 'prevention.printImmOnly';
        container.appendChild(button);
    }

    function enablePrint(button) {
        if (button.value === 'Enable Print') {
            button.value = settings.printButtonLabel || 'Print';
            displayAll(document.getElementsByName('printHP'));
            displayAll(document.getElementsByName('printSp'));
            showImmunizationOnlyPrintButton();
        } else {
            submitPrint(false);
        }
    }

    function parseVaccineBrands(data) {
        if (!Array.isArray(data) || !data.length) {
            return null;
        }
        function toStr(v) {
            return (v !== null && v !== undefined) ? String(v) : '';
        }
        const parsed = data
            .map((item) => {
                if (!item) {
                    return null;
                }
                const name = toStr(item.name).trim();
                const value = toStr(item.value).trim();
                if (!name || !value) {
                    return null;
                }
                return {
                    name: name,
                    value: value,
                    manufacture: toStr(item.manufacture),
                    dose: toStr(item.dose),
                    units: toStr(item.units),
                    route: toStr(item.route),
                    din: toStr(item.din)
                };
            })
            .filter(Boolean);
        return parsed.length ? parsed : null;
    }

    function loadVaccineBrands() {
        return carlosPage.get(settings.customBrandsUrl)
            .then((r) => r.json())
            .then((data) => {
                const parsed = parseVaccineBrands(data);
                if (parsed) {
                    tags = parsed;
                } else {
                    return Promise.reject('empty or invalid');
                }
            })
            .catch(() => {
                console.warn('Could not load custom vaccine-brands.json, falling back to bundled catalogue');
                return carlosPage.get(settings.bundledBrandsUrl)
                    .then((r) => r.json())
                    .then((data) => {
                        tags = parseVaccineBrands(data) || [];
                    })
                    .catch(() => {
                        console.error('Could not load bundled vaccine-brands.json');
                        tags = [];
                    });
            });
    }

    function initAutocomplete(input, dropdown, getResults, appendItemContent, onSelect, minLen) {
        minLen = minLen || 2;
        const dropdownId = dropdown.id || ('ac-dropdown-' + nextPopupName());
        dropdown.id = dropdownId;
        input.setAttribute('role', 'combobox');
        input.setAttribute('aria-expanded', 'false');
        input.setAttribute('aria-controls', dropdownId);
        input.setAttribute('aria-autocomplete', 'list');
        dropdown.setAttribute('role', 'listbox');
        dropdown.setAttribute('aria-hidden', 'true');
        let activeIdx = -1;

        function closeDropdown() {
            dropdown.style.display = 'none';
            input.setAttribute('aria-expanded', 'false');
            dropdown.setAttribute('aria-hidden', 'true');
            input.removeAttribute('aria-activedescendant');
            activeIdx = -1;
        }

        function clearActive(items) {
            items.forEach((el) => {
                el.classList.remove('active');
                el.setAttribute('aria-selected', 'false');
            });
        }

        function renderDropdown(results) {
            dropdown.replaceChildren();
            activeIdx = -1;
            if (!results || results.length === 0) {
                closeDropdown();
                return;
            }
            results.forEach((item, idx) => {
                const div = document.createElement('div');
                div.className = 'ac-item';
                div.id = dropdownId + '-opt-' + idx;
                div.setAttribute('role', 'option');
                div.setAttribute('aria-selected', 'false');
                appendItemContent(div, item);
                div.addEventListener('mousedown', (e) => {
                    e.preventDefault();
                    onSelect(item);
                    closeDropdown();
                });
                dropdown.appendChild(div);
            });
            input.setAttribute('aria-expanded', 'true');
            dropdown.setAttribute('aria-hidden', 'false');
            dropdown.style.display = 'block';
        }

        input.addEventListener('input', () => {
            const q = input.value.trim();
            if (q.length < minLen) {
                closeDropdown();
                return;
            }
            renderDropdown(getResults(q));
        });

        input.addEventListener('keydown', (e) => {
            const items = dropdown.querySelectorAll('.ac-item');
            if (e.key === 'Enter') {
                // An IME's Enter confirms the composed text; it neither picks nor submits.
                if (e.isComposing || e.keyCode === 229) return;
                // The box sits inside the print form: Enter must never submit it. Enter picks
                // the highlighted suggestion, else the first one shown, else does nothing.
                e.preventDefault();
                if (items.length && dropdown.style.display !== 'none') {
                    items[activeIdx >= 0 ? activeIdx : 0].dispatchEvent(new MouseEvent('mousedown'));
                }
                return;
            }
            if (!items.length) {
                return;
            }
            if (e.key === 'ArrowDown') {
                e.preventDefault();
                activeIdx = Math.min(activeIdx + 1, items.length - 1);
                clearActive(items);
                items[activeIdx].classList.add('active');
                items[activeIdx].setAttribute('aria-selected', 'true');
                input.setAttribute('aria-activedescendant', items[activeIdx].id);
            } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                activeIdx = Math.max(activeIdx - 1, 0);
                clearActive(items);
                items[activeIdx].classList.add('active');
                items[activeIdx].setAttribute('aria-selected', 'true');
                input.setAttribute('aria-activedescendant', items[activeIdx].id);
            } else if (e.key === 'Escape') {
                closeDropdown();
            }
        });

        document.addEventListener('click', (e) => {
            if (!input.contains(e.target) && !dropdown.contains(e.target)) {
                closeDropdown();
            }
        });
    }

    function initVaccineAutocomplete() {
        const input = document.getElementById('immunization');
        const dropdown = document.getElementById('immunization_choices');
        if (!input || !dropdown) {
            return;
        }
        function filterTags(q) {
            const lower = q.toLowerCase();
            return tags.filter((t) =>
                t.value.toLowerCase().indexOf(lower) !== -1
                || t.name.toLowerCase().indexOf(lower) !== -1
            ).slice(0, 25);
        }
        initAutocomplete(
            input,
            dropdown,
            filterTags,
            (div, item) => {
                const strong = document.createElement('strong');
                strong.textContent = item.name;
                div.appendChild(strong);
                div.appendChild(document.createTextNode(' \u2013 ' + item.value));
            },
            (item) => {
                input.value = '';
                const url = settings.addPreventionUrl + '?1=1'
                    + '&prevention=' + encodeURIComponent(item.name)
                    + '&demographic_no=' + encodeURIComponent(settings.demographicNo)
                    + '&brandName=' + encodeURIComponent(item.value || '')
                    + '&din=' + encodeURIComponent(item.din || '')
                    + '&dose=' + encodeURIComponent(item.dose || '')
                    + '&route=' + encodeURIComponent(item.route || '')
                    + '&doseUnit=' + encodeURIComponent(item.units || '')
                    + '&manufacture=' + encodeURIComponent(item.manufacture || '');
                openPopup(900, 600, url, 'AddPreventionWindow');
            },
            2
        );
    }

    function initCvcAutocomplete() {
        const input = document.getElementById('lotNumberToAdd2');
        const dropdown = document.getElementById('lotNumberToAdd2_choices');
        if (!input || !dropdown) {
            return;
        }
        const dropdownId = dropdown.id || 'lotNumberToAdd2_choices';
        dropdown.id = dropdownId;
        input.setAttribute('role', 'combobox');
        input.setAttribute('aria-expanded', 'false');
        input.setAttribute('aria-controls', dropdownId);
        input.setAttribute('aria-autocomplete', 'list');
        dropdown.setAttribute('role', 'listbox');
        dropdown.setAttribute('aria-hidden', 'true');

        let activeIdx = -1;
        let debounceTimer;
        let requestSeq = 0;

        function closeDropdown() {
            dropdown.style.display = 'none';
            input.setAttribute('aria-expanded', 'false');
            dropdown.setAttribute('aria-hidden', 'true');
            input.removeAttribute('aria-activedescendant');
            activeIdx = -1;
        }

        function clearActive(items) {
            items.forEach((el) => {
                el.classList.remove('active');
                el.setAttribute('aria-selected', 'false');
            });
        }

        function fetchResults(q, callback) {
            clearTimeout(debounceTimer);
            const seq = ++requestSeq;
            debounceTimer = setTimeout(() => {
                carlosPage.send(settings.findVaccinesUrl, {query: q})
                    .then((r) => r.json())
                    .then((data) => {
                        if (seq !== requestSeq) {
                            return;
                        }
                        callback(data.results || []);
                    })
                    .catch((err) => {
                        console.error('CVC lot number lookup failed:', err);
                        if (seq !== requestSeq) {
                            return;
                        }
                        callback([]);
                    });
            }, 250);
        }

        input.addEventListener('input', () => {
            const q = input.value.trim();
            if (q.length < 3) {
                clearTimeout(debounceTimer);
                requestSeq += 1;
                dropdown.replaceChildren();
                closeDropdown();
                return;
            }
            fetchResults(q, (results) => {
                dropdown.replaceChildren();
                activeIdx = -1;
                if (!results.length) {
                    closeDropdown();
                    return;
                }
                results.slice(0, 25).forEach((item, idx) => {
                    const div = document.createElement('div');
                    div.className = 'ac-item';
                    div.id = dropdownId + '-opt-' + idx;
                    div.setAttribute('role', 'option');
                    div.setAttribute('aria-selected', 'false');
                    if (item.generic) {
                        div.textContent = item.name;
                    } else {
                        const strong = document.createElement('strong');
                        strong.textContent = item.name;
                        div.appendChild(strong);
                    }
                    div.addEventListener('mousedown', (e) => {
                        e.preventDefault();
                        clearTimeout(debounceTimer);
                        requestSeq += 1;
                        input.value = '';
                        closeDropdown();
                        const lotNum = item.lotNumber || '';
                        const base = settings.addPreventionUrl;
                        const url = lotNum.length > 0
                            ? base + '?demographic_no=' + encodeURIComponent(settings.demographicNo) + '&lotNumber=' + encodeURIComponent(lotNum)
                            : base + '?search=true&demographic_no=' + encodeURIComponent(settings.demographicNo)
                                + '&snomedId=' + encodeURIComponent(item.genericSnomedId || '')
                                + '&brandSnomedId=' + encodeURIComponent(item.snomedId || '');
                        openPopup(635, 465, url, nextPopupName());
                    });
                    dropdown.appendChild(div);
                });
                input.setAttribute('aria-expanded', 'true');
                dropdown.setAttribute('aria-hidden', 'false');
                dropdown.style.display = 'block';
            });
        });

        input.addEventListener('keydown', (e) => {
            const items = dropdown.querySelectorAll('.ac-item');
            if (e.key === 'Enter') {
                // An IME's Enter confirms the composed text; it neither picks nor submits.
                if (e.isComposing || e.keyCode === 229) return;
                // The box sits inside the print form: Enter must never submit it. Enter picks
                // the highlighted suggestion, else the first one shown, else does nothing.
                e.preventDefault();
                if (items.length && dropdown.style.display !== 'none') {
                    items[activeIdx >= 0 ? activeIdx : 0].dispatchEvent(new MouseEvent('mousedown'));
                }
                return;
            }
            if (!items.length) {
                return;
            }
            if (e.key === 'ArrowDown') {
                e.preventDefault();
                activeIdx = Math.min(activeIdx + 1, items.length - 1);
                clearActive(items);
                items[activeIdx].classList.add('active');
                items[activeIdx].setAttribute('aria-selected', 'true');
                input.setAttribute('aria-activedescendant', items[activeIdx].id);
            } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                activeIdx = Math.max(activeIdx - 1, 0);
                clearActive(items);
                items[activeIdx].classList.add('active');
                items[activeIdx].setAttribute('aria-selected', 'true');
                input.setAttribute('aria-activedescendant', items[activeIdx].id);
            } else if (e.key === 'Escape') {
                closeDropdown();
            }
        });

        document.addEventListener('click', (e) => {
            if (!input.contains(e.target) && !dropdown.contains(e.target)) {
                closeDropdown();
            }
        });
    }

    function dismissWarning(button) {
        if (!window.confirm(settings.disableWarningConfirm)) {
            return;
        }
        const key = button.dataset.preferenceKey;
        const targetId = button.dataset.target;
        const body = new Blob([JSON.stringify({key: key, value: 'true'})], {type: 'application/json'});
        carlosPage.send(settings.updatePreferenceUrl, body)
            .then(() => {
                const banner = document.getElementById(targetId);
                if (banner) {
                    banner.style.display = 'none';
                }
            })
            .catch(() => {
                console.warn('Could not save warning preference');
            });
    }

    function toggleElement(control, event) {
        event.preventDefault();
        const el = document.getElementById(control.dataset.target);
        if (!el) {
            return;
        }
        const hidden = el.style.display === 'none' || el.classList.contains('prevention-initially-hidden');
        if (hidden) {
            el.classList.remove('prevention-initially-hidden');
            el.style.display = '';
        } else {
            el.classList.add('prevention-initially-hidden');
            el.style.display = 'none';
        }
    }

    carlosPage.start('prevention.index', (root) => {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        loadVaccineBrands().finally(initVaccineAutocomplete);
        initCvcAutocomplete();
    });

    carlosPage.on('click', {
        'prevention.openPopup': (control, event) => {
            event.preventDefault();
            const url = control.dataset.url || control.href;
            if (!url) {
                return;
            }
            openPopup(control.dataset.width || 900, control.dataset.height || 600, url, control.dataset.windowName);
        },
        'prevention.openExternal': (link, event) => {
            event.preventDefault();
            openPopup(800, 600, link.href, '_blank');
        },
        'prevention.dismissWarning': (button) => {
            dismissWarning(button);
        },
        'prevention.toggleElement': (control, event) => {
            toggleElement(control, event);
        },
        'prevention.enableOrPrint': (button) => {
            enablePrint(button);
        },
        'prevention.printImmOnly': () => {
            printImmOnly();
        }
    });

    carlosPage.on('change', {
        'prevention.syncPrintSelection': (box) => {
            syncPrintSelection(box);
        }
    });

    carlosPage.on('submit', {
        'prevention.preventSubmit': (form, event) => {
            event.preventDefault();
        }
    });
}());
