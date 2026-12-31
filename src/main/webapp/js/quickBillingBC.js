/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
/** The page of BC quick billing (billing/CA/BC/quickBillingBC.jsp): the choice of the day and of the patient. */
(function () {
    'use strict';

    let sent = new WeakSet();

    // A page that comes back with the Back button can be sent again.
    window.addEventListener('pageshow', () => { sent = new WeakSet(); });

    carlosPage.on('submit', {
        'quickBilling.sendOnce': (form, event) => {
            if (sent.has(form)) event.preventDefault();
            sent.add(form);
        }
    });

    carlosPage.start('quickBilling', (form) => {
        const {ptName, ptNumber, visitDate} = form.elements;

        // The bill goes to the number, so a name without its number is not sent.
        const choose = (number) => {
            ptNumber.value = number;
            ptName.setCustomValidity(number ? '' : form.dataset.choosePatient);
        };
        choose(ptNumber.value);
        ptName.addEventListener('input', () => choose(''));
        const problem = document.getElementById('searchProblem');
        jQuery(ptName).autocomplete({
            minLength: 2,
            source: async ({term}, show) => {
                try {
                    const {results} = await (await carlosPage.send(form.dataset.searchAddress, {query: term})).json();
                    problem.textContent = '';
                    show(results.filter(({status}) => status === 'AC').map((patient) => ({
                        label: patient.formattedName + ' : ' + patient.fomattedDob,
                        value: patient.formattedName,
                        number: patient.demographicNo
                    })));
                } catch (failure) {
                    problem.textContent = form.dataset.searchFailed;
                    show([]);
                }
            },
            select: (event, {item}) => choose(item.number)
        });

        if (visitDate.disabled) ptName.focus();
        else startCalendar(form);
    });

    /** The rest of the page appears with the day, which is the last of the three choices. */
    function startCalendar(form) {
        const {provider, visitLocation, visitDate, ptName} = form.elements;
        const missing = () => [provider, visitLocation].find((field) => !field.value);
        flatpickr(visitDate, {
            dateFormat: 'd-m-Y',
            allowInput: true,
            onOpen: (days, text, calendar) => {
                if (!missing()) return;
                calendar.close();
                missing().reportValidity();
            },
            onClose: () => {
                if (missing()) return;
                document.getElementById('apeture').hidden = false;
                document.getElementById('saved')?.remove();
                ptName.focus();
            }
        });
    }
}());
