/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
(function () {
    'use strict';

    const pharmacyFilters = [
        ['#pharmacySearch', '.pharmacyName'],
        ['#pharmacyAddressSearch', '.address'],
        ['#pharmacyCitySearch', '.city'],
        ['#pharmacyPostalCodeSearch', '.postalCode'],
        ['#pharmacyFaxSearch', '.fax'],
        ['#pharmacyPhoneSearch', '.phone']
    ];

    let settings = {};
    let demo = '';
    let preferredListReady = false;
    let routeMatcher = null;
    let changingMatcher = null;

    function withPatient(url) {
        return window.RxPatientContext ? window.RxPatientContext.withPatient(url) : url;
    }

    function escapePattern(text) {
        return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    }

    function preferenceButton(cell, action, handlerName, label) {
        const button = document.createElement('button');
        button.type = 'button';
        button.className = 'prefAction ' + action;
        button.dataset.onClick = handlerName;
        button.textContent = label;
        cell.appendChild(button);
    }

    function formatTimestamp(timestamp) {
        if (!timestamp || typeof timestamp !== 'number' || Number.isNaN(timestamp)) {
            return 'Unavailable';
        }
        const date = new Date(timestamp);
        if (Number.isNaN(date.getTime())) {
            return 'Unavailable';
        }
        const year = date.getFullYear();
        const month = String(date.getMonth() + 1).padStart(2, '0');
        const day = String(date.getDate()).padStart(2, '0');
        const hours = String(date.getHours()).padStart(2, '0');
        const minutes = String(date.getMinutes()).padStart(2, '0');
        return year + '-' + month + '-' + day + ' ' + hours + ':' + minutes;
    }

    function reportPharmacyFailure(_event, transport, ajaxSettings) {
        if (!ajaxSettings || !routeMatcher || !routeMatcher.test(ajaxSettings.url || '')) {
            return;
        }
        if (typeof window.HideSpin === 'function') {
            window.HideSpin(true);
        }
        if (changingMatcher && changingMatcher.test(ajaxSettings.url || '') && transport && transport.status >= 500) {
            alert(settings.incompleteMessage);
        } else {
            alert(settings.refusedMessage);
        }
    }

    function filterPharmacies() {
        const $ = window.jQuery;
        const filters = pharmacyFilters.map((pair) => ({
            column: pair[1],
            value: String($(pair[0]).val() || '').toLocaleLowerCase(),
            numeric: pair[1] === '.phone' || pair[1] === '.fax'
        }));
        $('.pharmacyItem').each(function () {
            const row = $(this);
            // Apply every active column as literal text; ignore formatting on phone/fax.
            row.toggle(filters.every((filter) => {
                const text = row.find(filter.column).text();
                if (filter.numeric) {
                    const value = filter.value.trim();
                    if (value === '') {
                        return true;
                    }
                    const digits = value.replace(/\D/g, '').replace(/^1(?=\d{10}$|310\d{4}$)/, '');
                    return digits !== '' && text.replace(/\D/g, '').includes(digits);
                }
                return text.toLocaleLowerCase().includes(filter.value);
            }));
        });
    }

    function openPharmacyModal(url) {
        const iframe = document.getElementById('pharmacyModalIframe');
        const demoField = document.getElementById('demographicNo');
        const currentDemo = demoField ? demoField.value : '';
        let target = url;
        if (currentDemo) {
            target += (target.indexOf('?') >= 0 ? '&' : '?') + 'demographicNo=' + encodeURIComponent(currentDemo);
        }
        iframe.src = withPatient(target);
        const modal = new window.bootstrap.Modal(document.getElementById('pharmacyModal'));
        modal.show();
    }

    function promotePharmacy(row, target) {
        if (!preferredListReady) {
            return;
        }
        preferredListReady = false;
        if (typeof window.ShowSpin === 'function') {
            window.ShowSpin(true);
        }
        const data = {
            pharmId: row.attr('pharmId'),
            demographicNo: demo,
            preferredOrder: target.attr('prefOrder')
        };
        window.jQuery.post(settings.setPreferredPharmacyUrl, data, (result) => {
            if (!result || !result.id) {
                alert(settings.refusedMessage);
            }
        }, 'json').always(() => {
            window.location.reload(false);
        });
    }

    function renderPreferredList(data) {
        const list = document.getElementById('preferredList');
        if (!list || !data || !data.length) {
            return;
        }
        list.replaceChildren();
        for (let idx = 1; idx <= data.length; ++idx) {
            const info = data[idx - 1];
            const wrapper = document.createElement('div');
            wrapper.setAttribute('prefOrder', idx);
            wrapper.setAttribute('pharmId', info.id);

            const tbl = document.createElement('table');
            tbl.className = 'rx-preferred-entry-table';

            const row1 = tbl.insertRow();
            const upCell = row1.insertCell();
            preferenceButton(upCell, 'prefUp', 'rx.selectPharmacy.moveUp', 'Move Up');

            const infoCell = row1.insertCell();
            infoCell.rowSpan = 3;
            infoCell.className = 'rx-preferred-info-cell';

            infoCell.appendChild(document.createTextNode(info.name || ''));
            infoCell.appendChild(document.createElement('br'));
            infoCell.appendChild(document.createTextNode((info.address || '') + ', ' + (info.city || '') + ' ' + (info.province || '')));
            infoCell.appendChild(document.createElement('br'));
            infoCell.appendChild(document.createTextNode(info.postalCode || ''));
            infoCell.appendChild(document.createElement('br'));
            infoCell.appendChild(document.createTextNode('Main Phone: ' + (info.phone1 || '')));
            infoCell.appendChild(document.createElement('br'));
            infoCell.appendChild(document.createTextNode('Fax: ' + (info.fax || '')));
            infoCell.appendChild(document.createElement('br'));

            const viewBtn = document.createElement('button');
            viewBtn.type = 'button';
            viewBtn.className = 'btn btn-link p-0 rx-pharmacy-view-link';
            viewBtn.textContent = 'View More';
            viewBtn.dataset.pharmId = String(info.id);
            viewBtn.dataset.onClick = 'rx.selectPharmacy.view';
            infoCell.appendChild(viewBtn);

            const addDateP = document.createElement('p');
            addDateP.className = 'add-date rx-preferred-add-date';
            const addDateI = document.createElement('i');
            const addDateSmall = document.createElement('small');
            addDateSmall.textContent = 'Added: ' + formatTimestamp(info.demoAddDate);
            addDateI.appendChild(addDateSmall);
            addDateP.appendChild(addDateI);
            infoCell.appendChild(addDateP);

            const row2 = tbl.insertRow();
            const unlinkCell = row2.insertCell();
            preferenceButton(unlinkCell, 'prefUnlink', 'rx.selectPharmacy.unlink', 'Remove from List');

            const row3 = tbl.insertRow();
            const downCell = row3.insertCell();
            preferenceButton(downCell, 'prefDown', 'rx.selectPharmacy.moveDown', 'Move Down');

            wrapper.appendChild(tbl);
            list.appendChild(wrapper);
        }
    }

    function returnToRx() {
        if (settings.returnUsesHistoryBack && settings.referrerPrefix) {
            const fullPrefix = window.location.origin + settings.referrerPrefix;
            if ((document.referrer || '').indexOf(fullPrefix) === 0) {
                window.history.back();
                return;
            }
        }
        window.location.href = withPatient(settings.returnUrl);
    }

    carlosPage.start('rx.selectPharmacy', (root) => {
        const $ = window.jQuery;
        settings = JSON.parse(root.dataset.settings || '{}');
        routeMatcher = new RegExp(escapePattern(settings.basePath || '/rx') + '/\\w*[Pp]harmac');
        changingMatcher = /\/(?:delete|unlink|setPreferred)Pharmacy(?:\?|$)/;
        $(document).ajaxError(reportPharmacyFailure);

        const demoField = document.getElementById('demographicNo');
        demo = demoField ? demoField.value : '';
        preferredListReady = false;
        $('.pharmacyItem').attr('aria-disabled', 'true').css('pointer-events', 'none');
        if (typeof window.ShowSpin === 'function') {
            window.ShowSpin(true);
        }
        if (demo) {
            $.post(settings.patientPharmaciesUrl + '?demographicNo=' + encodeURIComponent(demo), (data) => {
                renderPreferredList(data);
                preferredListReady = true;
                $('.pharmacyItem').attr('aria-disabled', 'false').css('pointer-events', '');
                if (typeof window.HideSpin === 'function') {
                    window.HideSpin(true);
                }
            }, 'json');
        } else {
            preferredListReady = true;
            $('.pharmacyItem').attr('aria-disabled', 'false').css('pointer-events', '');
            if (typeof window.HideSpin === 'function') {
                window.HideSpin(true);
            }
        }
        filterPharmacies();
    });

    carlosPage.on('input', {
        'rx.selectPharmacy.filter': () => filterPharmacies()
    });

    carlosPage.on('click', {
        'rx.selectPharmacy.return': () => returnToRx(),
        'rx.selectPharmacy.add': () => openPharmacyModal(settings.addPharmacyUrl),
        'rx.selectPharmacy.edit': (button, event) => {
            event.stopPropagation();
            openPharmacyModal(settings.editPharmacyBaseUrl + encodeURIComponent(button.dataset.pharmId || ''));
        },
        'rx.selectPharmacy.view': (button, event) => {
            event.stopPropagation();
            openPharmacyModal(settings.viewPharmacyBaseUrl + encodeURIComponent(button.dataset.pharmId || ''));
        },
        'rx.selectPharmacy.unlink': (button) => {
            if (!preferredListReady) {
                return;
            }
            preferredListReady = false;
            const $ = window.jQuery;
            const data = 'pharmacyId=' + encodeURIComponent($(button).closest('div').attr('pharmId') || '')
                + '&demographicNo=' + encodeURIComponent(demo);
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
            $.post(settings.unlinkPharmacyUrl, data, (result) => {
                if (!result || !result.id) {
                    alert('Unable to unlink pharmacy');
                }
                window.location.reload(false);
            }, 'json').fail(() => {
                window.location.reload(false);
            });
        },
        'rx.selectPharmacy.moveUp': (button) => {
            const $ = window.jQuery;
            const row = $(button).closest('div');
            const previous = row.prev();
            if (previous.length) {
                promotePharmacy(row, previous);
            } else {
                alert("This pharmacy is already this patient's most preferred pharmacy.");
            }
        },
        'rx.selectPharmacy.moveDown': (button) => {
            const $ = window.jQuery;
            const row = $(button).closest('div');
            const next = row.next();
            if (next.length) {
                promotePharmacy(next, row);
            } else {
                alert("This pharmacy is already this patient's least preferred pharmacy.");
            }
        },
        'rx.selectPharmacy.choose': (rowEl, event) => {
            if (event.target.closest('.pharmacy-action')) {
                return;
            }
            if (!preferredListReady) {
                return;
            }
            const $ = window.jQuery;
            const pharmId = $(rowEl).attr('pharmId');
            const preferredPharmacies = $('#preferredList > div[pharmId]');
            let alreadySelected = false;
            preferredPharmacies.each(function () {
                if ($(this).attr('pharmId') == pharmId) {
                    alreadySelected = true;
                    return false;
                }
                return true;
            });
            if (alreadySelected) {
                alert('Selected pharmacy is already selected');
                return;
            }
            const data = 'pharmId=' + encodeURIComponent(pharmId || '')
                + '&demographicNo=' + encodeURIComponent(demo)
                + '&preferredOrder=' + (preferredPharmacies.length + 1);
            preferredListReady = false;
            $('.pharmacyItem').attr('aria-disabled', 'true').css('pointer-events', 'none');
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
            $.post(settings.setPreferredPharmacyUrl, data, (result) => {
                if (result && result.id) {
                    $('html, body').animate({scrollTop: 0}, 1000);
                } else {
                    alert('There was an error setting your preferred Pharmacy');
                }
                window.location.reload(false);
            }, 'json').fail(() => {
                window.location.reload(false);
            });
        },
        'rx.selectPharmacy.delete': (button, event) => {
            event.stopPropagation();
            const $ = window.jQuery;
            const pharmacyData = 'pharmacyId=' + encodeURIComponent($(button).closest('tr').attr('pharmId') || '');
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
            $.post(settings.countPharmacyPatientsUrl, pharmacyData, (data) => {
                if (typeof window.HideSpin === 'function') {
                    window.HideSpin(true);
                }
                let deletingWarningStr = "WARNING - proceeding will delete this pharmacy from the clinic's database for all users. Only proceed if you are absolutely sure.\n\nType \"yes\" in the box below to proceed.";
                if (data.totalDemographics && data.totalDemographics > 0) {
                    deletingWarningStr = 'This pharmacy is currently listed as a preferred pharmacy for [' + data.totalDemographics
                        + "] patients.\n\nDeleting this pharmacy from the clinic's database will also remove it as a preferred pharmacy for all of these patients.\n\nOnly proceed if you are absolutely sure. Type \"yes\" in the box below to proceed";
                }
                const userInput = prompt(deletingWarningStr);
                if (userInput == null || userInput.toLowerCase() !== 'yes') {
                    alert('This pharmacy has not been deleted because you did not type "yes" in the previous box.');
                    return false;
                }
                if (typeof window.ShowSpin === 'function') {
                    window.ShowSpin(true);
                }
                $.post(settings.deletePharmacyUrl, pharmacyData, (result) => {
                    if (result.success) {
                        window.location.reload(false);
                    } else {
                        alert('There was an error deleting the Pharmacy');
                        if (typeof window.HideSpin === 'function') {
                            window.HideSpin(true);
                        }
                    }
                }, 'json');
                return true;
            }, 'json');
        }
    });
}());
