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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduletemplatesetting.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.start('schedule.templateSetting', () => {
        window.focus();
    });

    function selectProvider(select) {
        if (!select || !select.form || select.selectedIndex < 0) {
            return;
        }
        // Use form submission instead of direct URL construction to prevent DOM text
        // from flowing into a navigation sink.
        const form = document.createElement('form');
        form.method = 'get';
        form.action = select.form.dataset.templateApplyingUrl || '';
        const providerNo = document.createElement('input');
        providerNo.type = 'hidden';
        providerNo.name = 'provider_no';
        providerNo.value = select.options[select.selectedIndex].value;
        form.appendChild(providerNo);
        const providerName = document.createElement('input');
        providerName.type = 'hidden';
        providerName.name = 'provider_name';
        providerName.value = select.options[select.selectedIndex].text;
        form.appendChild(providerName);
        document.body.appendChild(form);
        form.submit();
    }

    function openTemplateEditor(button) {
        const sourceForm = button.form;
        if (!sourceForm || !sourceForm.providerid || sourceForm.providerid.selectedIndex < 0) {
            return;
        }
        // Use a named popup window with form submission to prevent DOM text
        // from flowing into window.open() URL.
        const popupName = 'attachment';
        const popupProps = 'height=390,width=700,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        window.open('', popupName, popupProps);
        const select = sourceForm.providerid;
        const form = document.createElement('form');
        form.method = 'get';
        form.action = sourceForm.dataset.editTemplateUrl || '';
        form.target = popupName;
        const providerId = document.createElement('input');
        providerId.type = 'hidden';
        providerId.name = 'providerid';
        providerId.value = select.value;
        form.appendChild(providerId);
        const providerName = document.createElement('input');
        providerName.type = 'hidden';
        providerName.name = 'providername';
        providerName.value = select.options[select.selectedIndex].text;
        form.appendChild(providerName);
        document.body.appendChild(form);
        form.submit();
        document.body.removeChild(form);
    }

    carlosPage.on('change', {
        'schedule.selectProvider': (select) => selectProvider(select)
    });

    carlosPage.on('click', {
        'schedule.editTemplate': (button) => openTemplateEditor(button),
        'schedule.openPopup': (link, event) => {
            if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey
                    || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            popupPage(Number(link.dataset.popupHeight), Number(link.dataset.popupWidth), link.href);
        }
    });
}());
