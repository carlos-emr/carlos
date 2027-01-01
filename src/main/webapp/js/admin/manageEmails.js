/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 *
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from manageEmails.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let manageEmailsNoData = '';
    let manageEmailsFetchFailed = '';
    let manageEmailsResolveConfirm = '';
    let manageEmailsResolved = '';
    let manageEmailsServerError = '';
    let resolveUrl = '';

    function resolve(emailLogId) {
        const answer = confirm(manageEmailsResolveConfirm);
        if (!answer) {
            return false;
        }

        ShowSpin(true);

        $.ajax({
            url: resolveUrl,
            method: 'POST',
            data: {logId: emailLogId},
            dataType: 'json',
            success: function (data) {
                if (!data || data.resolvedLogId !== String(emailLogId)) {
                    HideSpin();
                    alert(manageEmailsServerError);
                    return;
                }
                $('#emailStatus' + emailLogId).removeClass('status-tag-failed status-tag-unconfirmed').addClass('status-tag-resolved');
                $('#cardBody' + emailLogId).removeClass('vertical-status-divider-failed vertical-status-divider-unconfirmed').addClass('vertical-status-divider-resolved');
                $('#btnResolve' + emailLogId).remove();
                $('#deliveryNote' + emailLogId).remove();
                $('#emailStatus' + emailLogId).text(manageEmailsResolved);
                HideSpin();
            },
            error: function (xhr) {
                HideSpin();
                if (xhr.responseJSON) {
                    alert(xhr.responseJSON.errorMessage);
                } else {
                    alert(manageEmailsServerError);
                }
            }
        });
    }

    function resend(emailLogId) {
        const form = document.getElementById('resendEmailForm');
        form.elements.namedItem('logId').value = emailLogId;
        form.requestSubmit();
    }

    function resetForm() {
        // A form reset does not touch hidden fields, so the patient of the last search has to be cleared here.
        $('#demographic_no').val('');
        $('#emailSearchForm').trigger('reset');
        $('#results').empty();
        return false;
    }

    // Called by js/admin/emailStatusResults.js for delegated Resolve and Resend clicks.
    window.resolve = resolve;
    window.resend = resend;

    carlosPage.start('admin.manageEmails', function (root) {
        const searchDemoUrl = root.dataset.searchDemoUrl || '';
        resolveUrl = root.dataset.resolveUrl || '';
        manageEmailsNoData = root.dataset.noData || '';
        manageEmailsFetchFailed = root.dataset.fetchFailed || '';
        manageEmailsResolveConfirm = root.dataset.resolveConfirm || '';
        manageEmailsResolved = root.dataset.resolved || '';
        manageEmailsServerError = root.dataset.serverError || '';

        flatpickr('#dateBegin', {dateFormat: 'Y-m-d', allowInput: true});
        flatpickr('#dateEnd', {dateFormat: 'Y-m-d', allowInput: true});

        $('#autocompletedemo').autocomplete({
            source: function (req, res) {
                $.ajax({
                    url: searchDemoUrl,
                    type: 'POST',
                    data: {jqueryJSON: 'true', activeOnly: 'true', term: req.term},
                    success: function (data) { res(data); },
                    error: function () { res([]); }
                });
            },
            minLength: 2,
            change: function (event, ui) {
                if (!ui.item) {
                    $('#demographic_no').val('');
                }
            },
            focus: function (event, ui) {
                $('#autocompletedemo').val(ui.item.label);
                return false;
            },
            select: function (event, ui) {
                $('#autocompletedemo').val(ui.item.label);
                $('#demographic_no').val(ui.item.value);
                return false;
            }
        });
    });

    carlosPage.on('submit', {
        'admin.manageEmails.search': function (form, event) {
            event.preventDefault();
            ShowSpin(true);

            const $form = $(form);
            const post = $.post($form.attr('action'), $form.serialize());
            post.done(function (resultdata) {
                HideSpin();
                const resultsEl = document.getElementById('results');
                if (resultdata && resultdata.trim() !== '') {
                    carlosPage.insert(resultsEl, resultdata).then(function () {
                        document.querySelectorAll('#results [data-bs-toggle="popover"]').forEach(function (el) {
                            new bootstrap.Popover(el);
                        });
                    }).catch(function () {
                        alert(manageEmailsFetchFailed);
                    });
                } else {
                    $('#results').empty().append($('<p>').text(manageEmailsNoData));
                }
            });

            post.fail(function () {
                HideSpin();
                alert(manageEmailsFetchFailed);
            });
        }
    });

    carlosPage.on('click', {
        'admin.manageEmails.reset': function (button, event) {
            event.preventDefault();
            resetForm();
        }
    });
}());
