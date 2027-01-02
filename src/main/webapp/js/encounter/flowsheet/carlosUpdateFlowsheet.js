/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var messages = {
        valueRefused: '',
        answerRefused: ''
    };

    // The values RecommendationCondition and RuleThreshold accept on the server. A narrower check here
    // would keep a stored rule from being saved again; rule-value-cases.json tests both sides.
    function validateCondition(type, value, param) {
        if (type === 'isDataEqualToYes') {
            // The server takes every other text for No.
            return value === 'Yes' || value === 'No' ? '' : messages.answerRefused;
        }
        var blank = !value.trim();
        // The server skips a blank row; every rule has one for a new condition.
        var skipped = blank && !param.trim() && (type === 'monthrange' || type === 'lastValueAsInt');
        if (skipped || !['monthrange', 'lastValueAsInt', 'patientAge'].includes(type)) {
            return '';
        }

        var threshold = value.replaceAll('&gt;', '>').replaceAll('&lt;', '<');
        var number = '-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d{1,3})?';
        var range = new RegExp('^[ \\t]*(' + number + ')[ \\t]*-[ \\t]*(' + number + ')[ \\t]*$').exec(threshold);
        var single = new RegExp('^[ \\t]*(?:>=|<=|>|<' + (type === 'monthrange' ? '' : '|!=') + ')?[ \\t]*('
            + (type === 'patientAge' ? '-?\\d+' : number) + ')[ \\t]*$').test(threshold);
        var valid = range ? Number(range[1]) <= Number(range[2]) : single;
        return valid ? '' : messages.valueRefused;
    }

    function validateRuleValue(form) {
        var isValid = true;
        var root = form || document;
        var inputs = root.querySelectorAll('.ruleValue');
        for (var i = 0; i < inputs.length; i++) {
            var input = inputs[i];
            var ownerForm = input.form;
            var row = input.name.substring('value'.length);
            var typeEl = ownerForm ? ownerForm.elements['type' + row] : null;
            var paramEl = ownerForm ? ownerForm.elements['param' + row] : null;
            var type = typeEl ? typeEl.value : '';
            var param = paramEl ? paramEl.value : '';
            var errorMessage = validateCondition(type, input.value, param);
            var errorContainer = input.parentElement ? input.parentElement.querySelector('.errorRuleValue') : null;
            if (errorContainer) {
                errorContainer.textContent = errorMessage;
            }
            if (errorMessage) {
                isValid = false;
            }
        }
        return isValid;
    }

    function initPage(root) {
        if (root.dataset.settings) {
            try {
                messages = JSON.parse(root.dataset.settings);
            } catch (_error) {
                messages = {valueRefused: '', answerRefused: ''};
            }
        }

        if (window.jQuery) {
            var $ = window.jQuery;
            var h = $(document).height();
            var trackerSlim = window.parent && window.parent.parent && window.parent.parent.document
                ? window.parent.parent.document.getElementById('trackerSlim') : null;
            if (trackerSlim) {
                trackerSlim.style.height = h + 'px';
            }

            $(document).on('scroll', function () {
                if ($(this).scrollTop() > 60) {
                    $('#scrollToTop').fadeIn();
                } else {
                    $('#scrollToTop').fadeOut();
                }
            });
        }
    }

    carlosPage.start('updateFlowsheet.init', initPage);

    carlosPage.on('submit', {
        'updateFlowsheet.validate': function (form, event) {
            if (!validateRuleValue(form)) {
                event.preventDefault();
            }
        }
    });
}());
