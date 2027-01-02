/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var messages = {
        displayNameRequired: 'Display Name can not be blank.',
        dxcodeTriggersRequired: 'Dxcode Triggers can not be blank.',
        warningColourRequired: 'Warning colour can not be blank.',
        recommendationColourRequired: 'Recommendation Colour can not be blank.'
    };

    function initPage(root) {
        if (root.dataset.settings) {
            try {
                messages = JSON.parse(root.dataset.settings);
            } catch (_error) {
                // Keep defaults.
            }
        }
    }

    carlosPage.start('newFlowsheet.init', initPage);

    carlosPage.on('submit', {
        'newFlowsheet.check': function (_form, event) {
            var checks = [
                ['displayName', messages.displayNameRequired],
                ['dxcodeTriggers', messages.dxcodeTriggersRequired],
                ['warningColour', messages.warningColourRequired],
                ['recommendationColour', messages.recommendationColourRequired]
            ];
            for (var i = 0; i < checks.length; i++) {
                var field = document.getElementById(checks[i][0]);
                if (field && field.value === '') {
                    window.alert(checks[i][1]);
                    field.focus();
                    event.preventDefault();
                    return;
                }
            }
        }
    });
}());
