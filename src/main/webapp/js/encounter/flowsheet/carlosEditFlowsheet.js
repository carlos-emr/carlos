/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var settings = {
        flowsheet: '',
        displayName: '',
        fromTracker: false,
        trackerMode: '',
        appointmentNo: '',
        openAddTab: false,
        invalidDemographic: false,
        csrfUnavailableMessage: 'The security token is unavailable. Reload this page and try again.',
        invalidDemographicMessage: 'Invalid demographic number. Please enter a valid number.',
        promptDemographicMessage: 'Enter demographic no:',
        revertConfirmMessage: 'Revert this measurement to settings from higher scope?'
    };
    var contextPath = '';

    function appendCsrfToken(form) {
        var csrfElement = document.querySelector('input[name="CSRF-TOKEN"]');
        if (csrfElement && csrfElement.value) {
            var csrfInput = document.createElement('input');
            csrfInput.type = 'hidden';
            csrfInput.name = 'CSRF-TOKEN';
            csrfInput.value = csrfElement.value;
            form.appendChild(csrfInput);
            return true;
        }
        window.alert(settings.csrfUnavailableMessage);
        return false;
    }

    function submitFlowsheetCustom(address, params) {
        var form = document.createElement('form');
        form.method = 'post';
        form.action = contextPath + '/encounter/oscarMeasurements/adminFlowsheet/' + address;
        if (settings.fromTracker) {
            params.htracker = settings.trackerMode;
            params.appointmentNo = settings.appointmentNo;
        }
        Object.keys(params).forEach(function (key) {
            if (params[key] !== null && params[key] !== undefined && params[key] !== '') {
                var input = document.createElement('input');
                input.type = 'hidden';
                input.name = key;
                input.value = params[key];
                form.appendChild(input);
            }
        });
        if (!appendCsrfToken(form)) {
            return;
        }
        document.body.appendChild(form);
        form.submit();
    }

    function initPage(root) {
        contextPath = root.dataset.contextPath || '';
        if (root.dataset.settings) {
            try {
                settings = JSON.parse(root.dataset.settings);
            } catch (_error) {
                // Keep defaults.
            }
        }

        if (settings.invalidDemographic) {
            return;
        }

        if (window.bootstrap && window.bootstrap.Popover) {
            document.querySelectorAll('[data-bs-toggle="popover"]').forEach(function (el) {
                new window.bootstrap.Popover(el);
            });
        }

        if (window.self !== window.top) {
            var h = window.jQuery ? window.jQuery(document).height() : document.documentElement.scrollHeight;
            var trackerSlim = document.getElementById('trackerSlim');
            if (trackerSlim) {
                trackerSlim.style.height = h + 'px';
            }
            var demoHeader = document.getElementById('demoHeader');
            if (demoHeader) {
                demoHeader.style.display = 'none';
            }
        }

        if (window.jQuery) {
            var $ = window.jQuery;
            $('html, body', window.parent.document).animate({scrollTop: 0}, 'slow');

            if (settings.openAddTab && window.bootstrap && window.bootstrap.Tab) {
                var addTab = document.querySelector('#myTab a[href="#add"]');
                if (addTab) {
                    window.bootstrap.Tab.getOrCreateInstance(addTab).show();
                }
            }

            $(document).on('scroll', function () {
                if ($(this).scrollTop() > 60) {
                    $('#scrollToTop').fadeIn();
                } else {
                    $('#scrollToTop').fadeOut();
                }
            });

            if ($.fn && $.fn.validate) {
                $('#FlowSheetCustomActionForm').validate();
                $.validator.addMethod('maxlength', function (value, _element, len) {
                    return value === '' || value.length <= len;
                });
            }

            if ($.fn && $.fn.DataTable && document.getElementById('measurementTbl')) {
                $('#measurementTbl').DataTable({
                    order: [[1, 'asc']],
                    pageLength: 25,
                    columnDefs: [{orderable: false, targets: [0]}]
                });
            }
        }
    }

    carlosPage.start('editFlowsheet.init', initPage);

    carlosPage.on('change', {
        'editFlowsheet.selectMeasurement': function (select) {
            var displayName = document.getElementById('display_name');
            var valueName = document.getElementById('value_name');
            if (displayName) {
                displayName.value = select.value;
            }
            if (valueName) {
                valueName.value = select.value;
            }
        }
    });

    carlosPage.on('click', {
        'editFlowsheet.customAction': function (control, event) {
            event.preventDefault();
            if (control.dataset.confirm && !window.confirm(control.dataset.confirm)) {
                return;
            }
            var params = {
                flowsheet: control.dataset.flowsheet || '',
                measurement: control.dataset.measurement || '',
                id: control.dataset.id || ''
            };
            if (control.dataset.demographic) {
                params.demographic = control.dataset.demographic;
            }
            if (control.dataset.scope) {
                params.scope = control.dataset.scope;
            }
            submitFlowsheetCustom(control.dataset.action, params);
        },
        'editFlowsheet.pickPatient': function (control, event) {
            event.preventDefault();
            var flowsheet = control.dataset.flowsheet || settings.flowsheet;
            var demographicNo = window.prompt(settings.promptDemographicMessage);
            if (demographicNo && !isNaN(demographicNo) && demographicNo.trim() !== '') {
                var target = contextPath
                    + '/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?flowsheet='
                    + encodeURIComponent(flowsheet)
                    + '&demographic=' + encodeURIComponent(demographicNo)
                    + '&displayName=' + encodeURIComponent(settings.displayName);
                if (settings.fromTracker) {
                    target += (settings.trackerMode === 'slim' ? '&htracker=slim' : '&htracker')
                        + '&appointmentNo=' + encodeURIComponent(settings.appointmentNo);
                }
                window.location.href = target;
            } else {
                window.alert(settings.invalidDemographicMessage);
            }
        }
    });
}());
