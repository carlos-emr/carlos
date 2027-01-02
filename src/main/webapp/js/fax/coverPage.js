/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 * CARLOS EMR Project - https://github.com/carlos-emr/carlos
 */
(function () {
    'use strict';

    const PREVIEW_INITIAL_PAGE_CAP = 25;
    let ctx = '';

    async function getPreviewPageCount(callback) {
        const faxFilePathInput = document.querySelector('input[name="faxFilePath"]');
        const faxFilePath = faxFilePathInput ? faxFilePathInput.value : '';
        if (!faxFilePath) {
            callback(0);
            return;
        }
        try {
            const url = ctx + '/fax/FaxPageCount?faxFilePath=' + encodeURIComponent(faxFilePath);
            const response = await carlosPage.get(url);
            const resultdata = await response.json();
            callback(resultdata.pageCount || 0);
        } catch (error) {
            const status = error && error.status ? error.status : 0;
            console.error('Fax preview page count request failed with HTTP status ' + status);
            callback(0, status);
        }
    }

    function appendPreviewImage(container, faxFilePath, pageNumber) {
        const wrapper = document.createElement('div');
        wrapper.className = 'mb-3';

        const caption = document.createElement('div');
        caption.className = 'small text-muted mb-1';
        caption.textContent = 'Page ' + pageNumber;

        const spinner = document.createElement('div');
        spinner.className = 'd-flex align-items-center gap-2 text-muted small py-2 preview-loading-indicator';
        const spinnerIcon = document.createElement('span');
        spinnerIcon.className = 'spinner-border spinner-border-sm';
        spinnerIcon.setAttribute('role', 'status');
        spinnerIcon.setAttribute('aria-hidden', 'true');
        const spinnerText = document.createElement('span');
        spinnerText.textContent = 'Loading page ' + pageNumber + '...';
        spinner.append(spinnerIcon, spinnerText);

        const image = document.createElement('img');
        image.src = ctx + '/fax/PreviewFaxPage?faxFilePath=' + encodeURIComponent(faxFilePath) + '&pageNumber=' + pageNumber;
        image.alt = 'Fax preview page ' + pageNumber;
        image.loading = 'lazy';
        image.className = 'img-fluid border rounded bg-white';
        image.addEventListener('load', () => {
            spinner.remove();
        });
        image.addEventListener('error', () => {
            spinner.remove();
            image.remove();
            const previewStatus = document.getElementById('previewStatus');
            if (previewStatus && previewStatus.dataset.degraded !== 'true') {
                previewStatus.dataset.degraded = 'true';
                previewStatus.textContent = 'Preview images are not available for your role or this document. Use Open PDF to review the generated fax document.';
            }
        });

        wrapper.append(caption, spinner, image);
        container.append(wrapper);
    }

    function renderPreviewImages(pageCount, failureStatus) {
        const faxFilePathInput = document.querySelector('input[name="faxFilePath"]');
        const faxFilePath = faxFilePathInput ? faxFilePathInput.value : '';
        const previewStatus = document.getElementById('previewStatus');
        const previewImages = document.getElementById('previewImages');
        if (!previewStatus || !previewImages) {
            return;
        }

        previewImages.replaceChildren();

        if (!faxFilePath || pageCount < 1) {
            if (failureStatus === 403) {
                previewStatus.textContent = 'Preview images are not available for your role. Use Open PDF to review the generated fax document.';
            } else {
                previewStatus.textContent = 'Preview unavailable. Use Open PDF to review the generated fax document.';
            }
            return;
        }

        const initialCount = Math.min(pageCount, PREVIEW_INITIAL_PAGE_CAP);
        if (pageCount > initialCount) {
            previewStatus.textContent = 'Showing first ' + initialCount + ' of ' + pageCount + ' pages.';
        } else {
            previewStatus.textContent = 'Showing ' + pageCount + ' page' + (pageCount === 1 ? '' : 's') + '.';
        }

        for (let i = 1; i <= initialCount; i++) {
            appendPreviewImage(previewImages, faxFilePath, i);
        }

        if (pageCount > initialCount) {
            const remaining = pageCount - initialCount;
            const showMore = document.createElement('button');
            showMore.type = 'button';
            showMore.className = 'btn btn-outline-secondary btn-sm mb-3';
            showMore.textContent = 'Show remaining ' + remaining + ' page' + (remaining === 1 ? '' : 's');
            showMore.addEventListener('click', () => {
                showMore.remove();
                for (let j = initialCount + 1; j <= pageCount; j++) {
                    appendPreviewImage(previewImages, faxFilePath, j);
                }
                previewStatus.textContent = 'Showing all ' + pageCount + ' page' + (pageCount === 1 ? '' : 's') + '.';
            });
            previewImages.append(showMore);
        }
    }

    function toggleComments() {
        const yes = document.getElementById('coverpageyes');
        const container = document.getElementById('comments_container');
        if (container) {
            container.classList.toggle('d-none', !(yes && yes.checked));
        }
    }

    carlosPage.on('click', {
        'cover-page.remove-recipient': (button) => {
            const row = button.closest('.row');
            if (row) {
                row.remove();
            }
        }
    });

    carlosPage.on('change', {
        'cover-page.toggle-cover': () => {
            toggleComments();
        }
    });

    carlosPage.start('fax.cover-page', (root) => {
        ctx = root.dataset.contextPath || '';
        const $ = window.jQuery;

        try {
            if (window.top) {
                window.top.resizeTo('1050', '850');
            }
        } catch {
            // Ignore resize restrictions across window contexts.
        }

        if (root.dataset.slideUp === 'true' && $) {
            $('#page-body').slideUp('slow');
        }

        toggleComments();

        if (document.getElementById('previewImages')) {
            getPreviewPageCount(renderPreviewImages);
        }

        if (typeof window.setupFaxRecipientAutocomplete === 'function') {
            window.setupFaxRecipientAutocomplete({
                contextPath: ctx,
                nameInputId: 'searchProfessionalSpecialist_name',
                faxInputId: 'searchProfessionalSpecialist_fax',
                dropdownId: 'faxRecipientDropdown'
            });
            window.setupFaxRecipientAutocomplete({
                contextPath: ctx,
                nameInputId: 'additionalRecipient_name',
                faxInputId: 'additionalRecipient_fax',
                dropdownId: 'faxCcDropdown'
            });
        }

        const addBtn = document.getElementById('additionalRecipient_fax_btn');
        if (addBtn) {
            addBtn.addEventListener('click', () => {
                const nameElement = document.getElementById('additionalRecipient_name');
                const faxElement = document.getElementById('additionalRecipient_fax');
                const name = nameElement.value;
                const phone = window.carlosPhoneInput;
                if (phone && !phone.check(faxElement)) {
                    return;
                }
                const answer = phone ? phone.read(faxElement.value, 'fax') : null;
                if (answer && answer.outcome === 'flagged') {
                    window.alert(phone.messageText(answer));
                    faxElement.focus();
                    return;
                }
                const fax = answer ? answer.shown : faxElement.value;
                if (!fax.trim()) {
                    faxElement.classList.add('invalid');
                    faxElement.focus();
                    return;
                }

                const inputValue = name + ' ' + fax;
                const submitValue = JSON.stringify({name, fax}).slice(1, -1);

                const row = document.createElement('div');
                row.className = 'row';
                const group = document.createElement('div');
                group.className = 'col-sm-12 input-group recipientGroup';
                const displayInput = document.createElement('input');
                displayInput.type = 'text';
                displayInput.className = 'form-control';
                displayInput.disabled = true;
                displayInput.value = inputValue;
                const removeBtn = document.createElement('button');
                removeBtn.className = 'btn btn-danger remove-additional-recipient-btn';
                removeBtn.type = 'button';
                removeBtn.setAttribute('data-on-click', 'cover-page.remove-recipient');
                const icon = document.createElement('span');
                icon.className = 'fa-solid fa-trash';
                removeBtn.append(icon);
                group.append(displayInput, removeBtn);

                const copyHidden = document.createElement('input');
                copyHidden.type = 'hidden';
                copyHidden.name = 'copyToRecipients';
                copyHidden.value = submitValue;
                const faxHidden = document.createElement('input');
                faxHidden.type = 'hidden';
                faxHidden.name = 'faxRecipients';
                faxHidden.value = submitValue;

                row.append(group, copyHidden, faxHidden);
                document.getElementById('fax-additional-recipients').append(row);

                if (phone) {
                    phone.setValue(faxElement, '');
                } else {
                    faxElement.value = '';
                }
                nameElement.value = '';
            });
        }

        if ($ && $.validator) {
            $.validator.addMethod('coverFaxAccepted', (value, element) => {
                return window.carlosPhoneInput?.tidy(element).outcome !== 'flagged';
            }, '');

            $('#coverPageForm').validate({
                onkeyup: function (element, event) {
                    if (window.carlosPhoneInput && element.matches('[data-carlos-phone="fax"]')) {
                        return;
                    }
                    $.validator.defaults.onkeyup.call(this, element, event);
                },
                rules: {
                    recipientFaxNumber: {
                        required: true,
                        coverFaxAccepted: true
                    },
                    recipient: {
                        required: true
                    },
                    additionalRecipient_fax: {
                        required: {
                            depends: () => $('#additionalRecipient_name').val().length > 0
                        },
                        coverFaxAccepted: true
                    }
                },
                messages: {
                    additionalRecipient_fax: {
                        required: 'Recipient fax number required'
                    },
                    recipientFaxNumber: {
                        required: 'Recipient fax number required'
                    },
                    recipient: 'Recipient name required'
                },
                errorClass: 'invalid',
                validClass: 'valid',
                submitHandler: (form, event) => {
                    return event.originalEvent?.submitter?.id === 'btnCancel'
                        || (typeof window.ShowSpin === 'function' ? window.ShowSpin(true) : true);
                }
            });
        }
    });
}());
