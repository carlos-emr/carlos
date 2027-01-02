/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function setupCalendar(form) {
        var startDate = form.querySelector('#startDate');
        var calButton = form.querySelector('#startDateCal');
        if (!startDate || !calButton || !window.Calendar || typeof window.Calendar.setup !== 'function') {
            return;
        }
        if (calButton.dataset.calendarReady === 'true') {
            return;
        }
        calButton.dataset.calendarReady = 'true';
        window.Calendar.setup({
            inputField: 'startDate',
            partialDates: true,
            ifFormat: '%Y-%m-%d',
            showsTime: false,
            button: 'startDateCal',
            singleClick: true,
            step: 1
        });
    }

    function bindSubmitGuard() {
        if (document.carlosRxAddReactionBound === true) {
            return;
        }
        document.carlosRxAddReactionBound = true;
        document.addEventListener('submit', function (event) {
            if (!event.target || event.target.id !== 'RxAddAllergyForm' || event.defaultPrevented) {
                return;
            }
            if (typeof window.doSubmit === 'function' && !window.doSubmit(event.target)) {
                event.preventDefault();
            }
        }, true);
    }

    bindSubmitGuard();

    carlosPage.start('rx.addReaction', function (form) {
        bindSubmitGuard();
        setupCalendar(form);
        var reactionField = form.querySelector('#reactionDescription');
        if (reactionField && !document.querySelector('[data-start="rx.showAllergies"]')) {
            reactionField.focus();
        }
    });

    carlosPage.on('blur', {
        'rx.checkStartDate': function (field) {
            var value = field.value.trim();
            if (value !== '' && window.CarlosAllergyDialog && !window.CarlosAllergyDialog.isStartDate(value)) {
                window.alert('Invalid Start Date');
                setTimeout(function () {
                    field.focus();
                }, 100);
            }
        },
        'rx.checkAgeOfOnset': function (field) {
            // The server keeps an imported text that is left as it was.
            if (field.value.trim() !== '' && field.value !== field.defaultValue) {
                var pattern = /^\d{1,3}$/;
                if (!pattern.test(field.value.trim())) {
                    window.alert('Invalid Age of Onset (3-digit integer only)');
                    setTimeout(function () {
                        field.focus();
                    }, 100);
                }
            }
        }
    });

    carlosPage.on('click', {
        'rx.cancelAddReaction': function (control, event) {
            if (document.querySelector('[data-start="rx.showAllergies"]')) {
                event.preventDefault();
                var form = document.forms.RxAddAllergyForm;
                if (form) {
                    form.reactionDescription.value = '';
                    form.startDate.value = '';
                    form.ageOfOnset.value = '';
                }
                window.location.reload();
                return;
            }
            if (control.dataset.cancelUrl) {
                event.preventDefault();
                window.location.href = control.dataset.cancelUrl;
            }
        },
        'rx.navigateToUrl': function (control) {
            if (control.dataset.url) {
                window.location.href = control.dataset.url;
            }
        }
    });
}());
