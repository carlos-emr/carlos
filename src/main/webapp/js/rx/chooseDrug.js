/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for rx/ChooseDrug.jsp and carlosrx/ChooseDrug.jsp without inline scripts
 * or event-handler attributes.
 */
(function () {
    'use strict';

    var config = {
        drugInfoUrl: '',
        searchActionUrl: '',
        stalePickerWarning: '',
        customDrugWarning: '',
        carlosRx: false
    };

    function openDrugInfo(paramName, value) {
        if (!config.drugInfoUrl) {
            return;
        }
        window.open(
            config.drugInfoUrl + '?' + paramName + '=' + encodeURIComponent(value || ''),
            '_blank',
            'location=no, menubar=no, toolbar=no, scrollbars=yes, status=yes, resizable=yes'
        );
    }

    function matchesDrugEditor(editor) {
        try {
            var picker = window.RxPatientContext;
            var current = editor && !editor.closed && editor.RxPatientContext;
            var form = current && editor.document.getElementById('drugForm');
            var unblocked = !config.carlosRx || (form && !form.closest('[inert]'));
            return Boolean(
                picker && picker.demographicNo && form && unblocked &&
                current.demographicNo === picker.demographicNo &&
                current.chartContext === picker.chartContext &&
                form.getAttribute('action') === config.searchActionUrl &&
                typeof editor.setSearchedDrug === 'function'
            );
        } catch (_unavailable) {
            // The editor navigated away and its document is no longer accessible.
            return false;
        }
    }

    function chooseDrug(brandName, drugId) {
        var form = document.getElementById('chooseDrugForm');
        if (!form) {
            return;
        }
        form.elements.BN.value = brandName;
        form.elements.drugId.value = drugId;
        form.submit();
    }

    function customWarning() {
        if (window.confirm(config.customDrugWarning)) {
            chooseDrug('', '');
        }
    }

    function buildRoute(form) {
        if (!form.elements.searchRoute) {
            return;
        }
        var picked = '';
        var checkboxes = form.querySelectorAll('input[data-route-checkbox]');
        for (var i = 0; i < checkboxes.length; i++) {
            if (checkboxes[i].checked) {
                picked += ' ' + checkboxes[i].value;
            }
        }
        form.elements.searchRoute.value = picked;
    }

    window.carlosPage.start('rx.choose-drug', function (element) {
        config.drugInfoUrl = element.dataset.drugInfoUrl || '';
        config.searchActionUrl = element.dataset.searchActionUrl || '';
        config.stalePickerWarning = element.dataset.stalePickerWarning || '';
        config.customDrugWarning = element.dataset.customDrugWarning || '';
        config.carlosRx = element.dataset.carlosRx === 'true';
        var searchInput = document.getElementById('searchString');
        if (searchInput) {
            searchInput.focus();
        }
    });

    window.carlosPage.on('click', {
        'rx-choose.info-gn': function (control, event) {
            event.preventDefault();
            openDrugInfo('GN', control.dataset.drug);
        },
        'rx-choose.info-bn': function (control, event) {
            event.preventDefault();
            openDrugInfo('BN', control.dataset.drug);
        },
        'rx-choose.pick-popup': function (control, event) {
            event.preventDefault();
            var editor = window.opener;
            if (!matchesDrugEditor(editor)) {
                window.alert(config.stalePickerWarning);
                return;
            }
            editor.setSearchedDrug(control.dataset.drugId || '', control.dataset.drugName || '');
            window.close();
        },
        'rx-choose.pick': function (control) {
            chooseDrug(control.dataset.drugName || '', control.dataset.drugId || '');
        },
        'rx-choose.reset': function () {
            var form = document.forms.RxSearchDrugForm;
            if (form && form.elements.searchString) {
                form.elements.searchString.value = '';
                form.elements.searchString.focus();
            }
        },
        'rx-choose.custom': function (_control, event) {
            event.preventDefault();
            customWarning();
        }
    });

    window.carlosPage.on('submit', {
        'rx-choose.search-form': function (form, event) {
            var input = form.elements.searchString;
            if (!input || input.value.length === 0) {
                event.preventDefault();
                window.alert('Search Field is Empty');
                if (input) {
                    input.focus();
                }
                return;
            }
            buildRoute(form);
        }
    });
}());
