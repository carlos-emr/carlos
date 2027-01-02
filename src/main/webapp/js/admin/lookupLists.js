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
 * Modifications by CARLOS Contributors, 2026: derived from admin/lookUpLists/index.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // One change at a time: the answer to the last one brings the list and the token for the next entry.
    let sending = false;

    function wrapper() {
        return document.getElementById('lookUpListWrapper');
    }

    function postData(address, data, target, notSavedMessage) {
        if (sending) {
            return;
        }
        sending = true;
        $.ajax({
            method: 'POST',
            url: address,
            data: data,
            success: (answer) => {
                $('.lookupListItemLabel').val('');
                $(target).replaceWith($(target, answer));
                $('#lookupListSubmission').val($('#lookupListSubmission', answer).val());
            },
            error: () => {
                // A used token stays refused until the page brings a new one.
                alert(notSavedMessage);
            },
            complete: () => {
                sending = false;
            }
        });
    }

    carlosPage.start('admin.lookupLists', () => {
        $('.lookupListItemWrapper').hide();
        $(document).off('click.lookupLists')
            .on('click.lookupLists', '.addLookupListItemButton', function () {
                const root = wrapper();
                if (!root) {
                    return;
                }
                const lookupListId = this.id.split('_')[1];
                const data = {
                    lookupListId: lookupListId,
                    lookupListItemLabel: $('#lookupListItemLabel_' + lookupListId).val(),
                    carlosFormSubmission: $('#lookupListSubmission').val()
                };
                postData(root.dataset.addUrl, data, '#lookupListItems_' + lookupListId, root.dataset.notSaved || '');
            })
            .on('click.lookupLists', '.removeLookupListItem', function (event) {
                event.preventDefault();
                const root = wrapper();
                if (!root) {
                    return;
                }
                const parts = this.id.split('_');
                const data = {lookupListItemId: parts[1]};
                postData(root.dataset.removeUrl, data, '#lookupListItems_' + parts[2], root.dataset.notSaved || '');
            })
            .on('click.lookupLists', '.showHideEdit', function (event) {
                event.preventDefault();
                const lookupListId = this.id.split('_')[1];
                $('#lookupListItemWrapper_' + lookupListId).toggle();
                $('#cancel_' + lookupListId).toggle();
                $('#edit_' + lookupListId).toggle();
            });
    });
}());
