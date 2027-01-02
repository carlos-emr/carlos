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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduletemplatecodesetting.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const ALLOWED_ENTER_INPUT_TYPES = /^(submit|button|image|reset|file|color)$/;

    carlosPage.start('schedule.templateCodeSetting', () => {
        window.focus();
        const swatch = document.getElementById('colorSwatch');
        const field = document.getElementById('color');
        if (swatch && field && window.CarlosColourPicker) {
            window.CarlosColourPicker.bind({
                swatch,
                field,
                preview: field,
                fallbackSwatch: '#ffffff',
                fallbackPreview: 'white'
            });
        }
    });

    carlosPage.on('keydown', {
        // Enter in a field would press Save, replacing an existing code with the empty form.
        'schedule.blockEnter': (_form, event) => {
            if (event.key === 'Enter' && event.target.tagName === 'INPUT'
                    && !ALLOWED_ENTER_INPUT_TYPES.test(event.target.type)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'schedule.validateBookingLimit': (button, event) => {
            const node = document.getElementById('bookinglimit');
            if (node && isNaN(node.value)) {
                window.alert(button.dataset.msgInvalid || '');
                node.focus();
                event.preventDefault();
            }
        }
    });
}());
