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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    // Ocean's toolbar replaces window.jQuery after load; keep the copy that owns the autocomplete widgets.
    const pageJQuery = window.jQuery;

    let settings = null;
    let formEl = null;
    let allServicesData = [];
    let allSpecialistsData = [];
    let consultationServices = [];
    let healthCareTeam = {};
    let lastResolvedServiceId = '';

    function emitFaxChanged(faxNumber) {
        if (!formEl) return;
        formEl.dispatchEvent(new CustomEvent('carlos:consult-fax-changed', {
            detail: { fax: faxNumber || '' }
        }));
    }

    function openPopup(location) {
        const win = window.open(location, '_blank', 'height=380,width=580');
        if (win && win.opener === null) {
            win.opener = window;
        }
    }

    function loadJson(url) {
        return carlosPage.get(url).then((response) => response.json());
    }

    function loadServicesAndSpecialists() {
        return loadJson(settings.lookupServicesUrl)
            .then((serviceList) => {
                allServicesData = Array.isArray(serviceList) ? serviceList : [];
            })
            .catch((err) => {
                console.error('Failed to load consultation services:', err);
            })
            .then(() => loadJson(settings.allSpecialistsUrl))
            .then((specialistList) => {
                allSpecialistsData = Array.isArray(specialistList) ? specialistList : [];
            })
            .catch((err) => {
                console.error('Failed to load all specialists:', err);
            });
    }

    function initServiceAutocomplete() {
        const jQuery = pageJQuery;
        const serviceInput = jQuery('#serviceInput');
        if (!serviceInput.length) return;

        serviceInput.autocomplete({
            minLength: 0,
            source: function (request, response) {
                const term = (request.term || '').toLowerCase();
                const results = allServicesData.filter(function (s) {
                    return !term || (s.serviceDesc || '').toLowerCase().indexOf(term) >= 0;
                });
                response(jQuery.map(results, function (s) {
                    return { label: s.serviceDesc, value: s.serviceDesc, id: s.serviceId };
                }));
            },
            select: function (_event, ui) {
                serviceInput.val(ui.item.label);
                jQuery('#service').val(ui.item.id);
                onServiceSelected(ui.item.id);
                return false;
            },
            focus: function () { return false; }
        });

        serviceInput.on('click', function () {
            jQuery(this).autocomplete('search', '');
        });

        // Re-resolve the hidden #service id on every edit so clearing the text clears the submitted id.
        serviceInput.on('input', function () {
            const previousServiceId = lastResolvedServiceId;
            const typed = jQuery(this).val().trim().toLowerCase();
            let matchedId = '';
            for (let i = 0; i < allServicesData.length; i++) {
                const description = (allServicesData[i].serviceDesc || '').trim().toLowerCase();
                if (description === typed) {
                    matchedId = allServicesData[i].serviceId;
                    break;
                }
            }
            jQuery('#service').val(matchedId);
            if (matchedId !== '') {
                if (String(matchedId) !== String(previousServiceId || '')) {
                    onServiceSelected(matchedId);
                }
            }
        });
    }

    function initSpecialistAutocomplete() {
        const jQuery = pageJQuery;
        const specialistInput = jQuery('#specialistInput');
        if (!specialistInput.length) return;

        const acWidget = specialistInput.autocomplete({
            minLength: 0,
            source: function (request, response) {
                const term = (request.term || '').toLowerCase();
                const digits = term.replace(/\D/g, '').replace(/^1(?=\d{10}$|310\d{4}$)/, '');
                function numberMatches(value) {
                    return digits !== '' && value && value.replace(/\D/g, '').indexOf(digits) >= 0;
                }
                const selectedServiceId = jQuery('#service').val();
                const filtered = allSpecialistsData.filter(function (s) {
                    if (selectedServiceId && selectedServiceId !== '' && selectedServiceId !== '-1') {
                        if (!s.serviceIds || s.serviceIds.indexOf(parseInt(selectedServiceId, 10)) === -1) {
                            return false;
                        }
                    }
                    if (!term) return true;
                    return (s.name && s.name.toLowerCase().indexOf(term) >= 0) ||
                           (s.address && s.address.toLowerCase().indexOf(term) >= 0) ||
                           numberMatches(s.phone) || numberMatches(s.fax) ||
                           (s.serviceNames && s.serviceNames.join(' ').toLowerCase().indexOf(term) >= 0);
                });
                response(filtered.slice(0, 25));
            },
            select: function (_event, ui) {
                specialistInput.val(ui.item.name);
                jQuery('#specialist').val(ui.item.specId);
                onSpecialistSelected(ui.item);
                return false;
            },
            focus: function () { return false; }
        }).data('ui-autocomplete');

        if (acWidget) {
            acWidget._renderItem = function (ul, item) {
                const li = document.createElement('li');
                const row = document.createElement('div');
                row.className = 'd-flex justify-content-between align-items-center';

                const nameEl = document.createElement('strong');
                nameEl.className = 'specialist-ac-name';
                nameEl.textContent = item.name || '';
                row.appendChild(nameEl);

                const badgeWrap = document.createElement('span');
                const serviceNames = item.serviceNames || [];
                for (let i = 0; i < serviceNames.length; i++) {
                    const badge = document.createElement('span');
                    badge.className = 'badge rounded-pill border border-primary text-primary ms-1 specialist-service-badge';
                    badge.textContent = serviceNames[i];
                    badgeWrap.appendChild(badge);
                }
                row.appendChild(badgeWrap);
                li.appendChild(row);

                const details = [];
                if (item.address) details.push(item.address);
                if (item.phone) details.push('Tel: ' + item.phone);
                if (item.fax) details.push('Fax: ' + item.fax);
                if (details.length > 0) {
                    const detailLine = document.createElement('div');
                    detailLine.className = 'specialist-ac-details';
                    detailLine.textContent = details.join(' \u2022 ');
                    li.appendChild(detailLine);
                }
                return jQuery(li).appendTo(ul);
            };
        }

        // Editing the visible name invalidates the previous hidden directory id.
        specialistInput.on('input', function () {
            jQuery('#specialist').val('');
        });
        specialistInput.on('click', function () {
            jQuery(this).autocomplete('search', '');
        });
    }

    function initContactSearchAutocomplete() {
        const jQuery = pageJQuery;
        const input = jQuery('#searchHealthCareTeamInput');
        if (!input.length) return;

        input.autocomplete({
            source: function (request, response) {
                const url = settings.contactSearchUrl + '?term=' + encodeURIComponent(request.term || '');
                carlosPage.get(url)
                    .then((res) => res.json())
                    .then((data) => {
                        response(jQuery.map(data || [], function (item) {
                            return {
                                label: item.lastName + ', ' + item.firstName
                                    + ' :: ' + item.residencePhone
                                    + ' :: ' + item.address
                                    + ' ' + item.city,
                                value: item.id,
                                contact: item
                            };
                        }));
                    })
                    .catch((err) => {
                        console.error('Failed to search contacts:', err);
                        response([]);
                    });
            },
            minLength: 2,
            focus: function (event) {
                event.preventDefault();
                return false;
            },
            select: function (event, ui) {
                event.preventDefault();
                const faxInput = document.getElementById('copytoSpecialistFax');
                if (faxInput) {
                    if (window.carlosPhoneInput) {
                        window.carlosPhoneInput.setValue(faxInput, ui.item.contact.fax);
                    } else {
                        faxInput.value = ui.item.contact.fax ?? '';
                    }
                }
                input.val(ui.item.contact.lastName + ', ' + ui.item.contact.firstName);
            }
        });
    }

    function updateEFormLink(eformId) {
        const btn = document.getElementById('eFormButton');
        if (!btn) return;
        if (eformId > 0) {
            const url = settings.eFormAddBaseUrl
                + '?fid=' + encodeURIComponent(eformId)
                + '&demographic_no=' + encodeURIComponent(settings.demographicNo || '')
                + '&appointment=null';
            btn.dataset.eformUrl = url;
            btn.style.display = 'inline';
        } else {
            delete btn.dataset.eformUrl;
            btn.style.display = 'none';
        }
    }

    function applySpecialistDetails(requestedSpecId, xml) {
        if (!xml) return;
        const currentSpec = pageJQuery('#specialist').val();
        if (String(currentSpec) !== String(requestedSpecId)) return;
        const annotation = document.getElementById('annotation');
        if (annotation) annotation.value = xml.annotation || '';
        updateEFormLink(xml.eformId);
    }

    function fetchSpecialistDetails(specId) {
        carlosPage.send(settings.specialistDetailsUrl, { id: specId })
            .then((res) => res.json())
            .then((xml) => applySpecialistDetails(specId, xml))
            .catch((err) => {
                console.error('Failed to load specialist details:', err);
            });
    }

    function onServiceSelected(serviceId) {
        lastResolvedServiceId = String(serviceId || '');
        pageJQuery('#specialistInput').val('');
        pageJQuery('#specialist').val('');
        if (formEl) {
            formEl.elements.phone.value = '';
            formEl.elements.fax.value = '';
            formEl.elements.address.value = '';
        }
        const annotation = document.getElementById('annotation');
        if (annotation) annotation.value = '';
        const eFormBtn = document.getElementById('eFormButton');
        if (eFormBtn) eFormBtn.style.display = 'none';
        if (settings.canFaxConsult) {
            emitFaxChanged('');
        }
    }

    function onSpecialistSelected(specData) {
        if (formEl) {
            formEl.elements.phone.value = specData.phone || '';
            formEl.elements.fax.value = specData.fax || '';
            formEl.elements.address.value = specData.address || '';
        }
        const currentService = pageJQuery('#service').val();
        if ((!currentService || currentService === '' || currentService === '-1')
                && specData.serviceIds && specData.serviceIds.length > 0) {
            pageJQuery('#service').val(specData.serviceIds[0]);
            pageJQuery('#serviceInput').val(specData.serviceNames ? specData.serviceNames[0] : '');
            lastResolvedServiceId = String(specData.serviceIds[0]);
        }
        const disclaimer = document.getElementById('consult-disclaimer');
        if (disclaimer) disclaimer.style.display = 'none';
        if (settings.canFaxConsult) {
            emitFaxChanged(specData.fax ? specData.fax.trim() : '');
        }
        fetchSpecialistDetails(specData.specId);
    }

    function resolveLaunchReferral(launch, servicesData, specialistsData) {
        const wantedId = String(launch.serviceId || '').trim();
        const wantedName = String(launch.serviceName || '').trim().toLowerCase();
        const wantedSpecialist = String(launch.specialistId || '').trim();
        let service = null;
        let specialist = null;
        for (let i = 0; i < servicesData.length && !service; i++) {
            const candidate = servicesData[i];
            if (wantedId !== '') {
                if (String(candidate.serviceId) === wantedId) service = candidate;
            } else if (wantedName !== ''
                    && String(candidate.serviceDesc || '').trim().toLowerCase() === wantedName) {
                service = candidate;
            }
        }
        const serviceMissing = !service && (wantedId !== '' || wantedName !== '');
        for (let i = 0; i < specialistsData.length && !specialist && wantedSpecialist !== '' && !serviceMissing; i++) {
            const person = specialistsData[i];
            if (String(person.specId) !== wantedSpecialist) continue;
            if (service && (person.serviceIds || []).map(String).indexOf(String(service.serviceId)) === -1) break;
            specialist = person;
        }
        return { service: service, specialist: specialist };
    }

    function preselectLaunchReferral(launch) {
        if (!launch) return;
        if (pageJQuery('#serviceInput').val() || pageJQuery('#specialistInput').val()) return;
        const chosen = resolveLaunchReferral(launch, allServicesData, allSpecialistsData);
        if (chosen.service) {
            pageJQuery('#serviceInput').val(chosen.service.serviceDesc);
            pageJQuery('#service').val(chosen.service.serviceId);
            onServiceSelected(chosen.service.serviceId);
        }
        if (chosen.specialist) {
            pageJQuery('#specialistInput').val(chosen.specialist.name);
            pageJQuery('#specialist').val(chosen.specialist.specId);
            onSpecialistSelected(chosen.specialist);
        }
    }

    function restoreDraftConsultant(id, unavailableLabel) {
        onServiceSelected(pageJQuery('#service').val());
        if (!id || id === 'null' || id === '-1') return;
        pageJQuery('#specialist').val(id);
        const chosen = allSpecialistsData.find((s) => String(s.specId) === String(id));
        if (chosen) {
            pageJQuery('#specialistInput').val(chosen.name);
            onSpecialistSelected(chosen);
        } else {
            pageJQuery('#specialistInput').val(unavailableLabel + ' (' + id + ')');
        }
    }

    function initializeConsultation(restore) {
        if (restore.savedService && restore.savedService !== 'null' && restore.savedService !== '-1') {
            pageJQuery('#service').val(restore.savedService);
            pageJQuery('#serviceInput').val(restore.savedServiceName || '');
            lastResolvedServiceId = String(restore.savedService);
        }
        if (restore.editConflict) {
            restoreDraftConsultant(restore.savedSpecialist, settings.messages.draftConsultantUnavailable);
            return;
        }
        if (restore.savedSpecialist && restore.savedSpecialist !== 'null') {
            pageJQuery('#specialist').val(restore.savedSpecialist);
            pageJQuery('#specialistInput').val(restore.savedSpecName || '');
            if (formEl) {
                if (restore.savedPhone) formEl.elements.phone.value = restore.savedPhone;
                if (restore.savedFax) formEl.elements.fax.value = restore.savedFax;
                if (restore.savedAddress) formEl.elements.address.value = restore.savedAddress;
            }
            if (settings.canFaxConsult && restore.savedFax) {
                emitFaxChanged(restore.savedFax.trim());
            }
            const foundInData = allSpecialistsData.some((s) => String(s.specId) === String(restore.savedSpecialist));
            if (!foundInData) {
                const disclaimer = document.getElementById('consult-disclaimer');
                if (disclaimer) disclaimer.style.display = 'inline';
            }
            fetchSpecialistDetails(restore.savedSpecialist);
        }
    }

    function applyHealthCareTeamSelection(selected) {
        if (!formEl) return;
        const specialistIndex = selected.value;
        if (Number(specialistIndex) < 0 || !healthCareTeam[specialistIndex]) {
            formEl.elements.phone.value = '';
            formEl.elements.fax.value = '';
            formEl.elements.address.value = '';
            emitFaxChanged('');
            return;
        }
        const entry = healthCareTeam[specialistIndex];
        const annotation = document.getElementById('annotation');
        if (annotation) annotation.value = entry.note || '';
        formEl.elements.phone.value = entry.phoneNum || '';
        formEl.elements.fax.value = entry.specFax || '';
        formEl.elements.address.value = entry.specAddress || '';
        emitFaxChanged(entry.specFax || '');

        const service = entry.service;
        formEl.elements.service.value = '0';
        if (service) {
            for (let i = 0; i < consultationServices.length; i++) {
                if (consultationServices[i].description === service) {
                    formEl.elements.service.value = consultationServices[i].id;
                }
            }
        }
    }

    function initHealthCareTeamState() {
        consultationServices = settings.consultationServices || [];
        healthCareTeam = settings.healthCareTeam || {};
        if (!formEl) return;
        const hctSelect = formEl.elements.specialist;
        const specialistVal = settings.hctSpecialistValue || '';
        const serviceVal = settings.hctServiceValue || '';
        const hctOnlyPlaceholder = hctSelect && hctSelect.options && hctSelect.options.length === 1
            && hctSelect.options[0].disabled && hctSelect.options[0].value === '';
        if (hctSelect && !hctOnlyPlaceholder) {
            hctSelect.value = specialistVal;
        }
        if (formEl.elements.service) {
            formEl.elements.service.value = serviceVal;
        }
        if (specialistVal && healthCareTeam[specialistVal]) {
            const entry = healthCareTeam[specialistVal];
            const annotation = document.getElementById('annotation');
            if (annotation) annotation.value = entry.note || '';
            formEl.elements.phone.value = entry.phoneNum || '';
            formEl.elements.fax.value = entry.specFax || '';
            formEl.elements.address.value = entry.specAddress || '';
        }
    }

    function checkFormHCT() {
        if (!formEl) return true;
        const specialistSelect = formEl.elements.specialist;
        const options = specialistSelect ? specialistSelect.options : null;
        const selectedSpecialist = options && options.selectedIndex >= 0 ? options[options.selectedIndex] : null;
        if (!selectedSpecialist || selectedSpecialist.disabled || !/^[1-9][0-9]*$/.test(selectedSpecialist.value)) {
            if (specialistSelect) specialistSelect.focus();
            window.alert(settings.messages.hctSelectConsultant);
            return false;
        }
        const serviceElement = formEl.elements.service;
        if (!serviceElement || serviceElement.value === '') {
            if (serviceElement) serviceElement.focus();
            window.alert(settings.messages.hctInvalidSpecialty);
            return false;
        }
        return true;
    }

    carlosPage.start('consultation.specialists', () => {
        const root = document.getElementById('consultationFormRoot');
        if (!root) return;
        settings = JSON.parse(root.dataset.settings);
        formEl = document.getElementById('EctConsultationFormRequest2Form');

        initContactSearchAutocomplete();

        if (settings.healthCareTeamEnabled) {
            initHealthCareTeamState();
            if (formEl) {
                formEl.addEventListener('carlos:consult-validate-hct', (event) => {
                    if (!checkFormHCT()) {
                        event.preventDefault();
                    }
                });
            }
        } else {
            loadServicesAndSpecialists().then(() => {
                initServiceAutocomplete();
                initSpecialistAutocomplete();
                const restoredService = settings.specialistRestore.savedService;
                if (!restoredService || restoredService === 'null' || restoredService === '-1') {
                    pageJQuery('#serviceInput').trigger('input');
                }
                initializeConsultation(settings.specialistRestore);
                if (settings.launchReferral) {
                    preselectLaunchReferral(settings.launchReferral);
                }
            });
        }
    });

    carlosPage.on('change', {
        'consultation.selectHctSpecialist': (select) => applyHealthCareTeamSelection(select)
    });

    carlosPage.on('click', {
        'consultation.openEForm': (button) => {
            if (button.dataset.eformUrl) {
                openPopup(button.dataset.eformUrl);
            }
        }
    });
}());
