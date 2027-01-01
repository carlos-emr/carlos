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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings;
    let editor;

    function showAlert(message, type) {
        const container = document.getElementById('msg-alert-container');
        if (!container) {
            return;
        }
        const alertDiv = document.createElement('div');
        alertDiv.className = 'alert alert-' + (type || 'warning') + ' alert-dismissible fade show';
        alertDiv.role = 'alert';
        const closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'btn-close';
        closeBtn.setAttribute('data-bs-dismiss', 'alert');
        closeBtn.setAttribute('aria-label', 'Close');
        const msgSpan = document.createElement('span');
        msgSpan.textContent = message;
        alertDiv.appendChild(msgSpan);
        alertDiv.appendChild(closeBtn);
        container.replaceChildren(alertDiv);
        container.scrollIntoView({behavior: 'smooth', block: 'nearest'});
    }

    function editorMarkdown() {
        const markdown = editor.getMarkdown();
        return editor.isWysiwygMode() && window.carlosMessengerMarkdown
            ? window.carlosMessengerMarkdown.literalEntities(markdown)
            : markdown;
    }

    function writeToMessage() {
        const field = document.getElementsByName('message')[0];
        if (editor && field) {
            field.value = editorMarkdown();
        }
    }

    function validateCheckBoxes(form) {
        const boxes = form.provider;
        if (!boxes) {
            return false;
        }
        if (typeof boxes.length === 'undefined') {
            return Boolean(boxes.checked);
        }
        for (let i = 0; i < boxes.length; i += 1) {
            if (boxes[i].checked) {
                return true;
            }
        }
        return false;
    }

    function validateFields(form) {
        writeToMessage();
        const messageField = form.message;
        if (!messageField || messageField.value.length === 0) {
            showAlert(settings.msgEmptyMessage, 'warning');
            return false;
        }
        if (!validateCheckBoxes(form)) {
            showAlert(settings.msgNoProvider, 'warning');
            return false;
        }
        const subjectBox = document.getElementById('subject');
        if (subjectBox && Array.from(subjectBox.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length > settings.subjectMaxLength) {
            showAlert(settings.msgSubjectTooLong, 'warning');
            subjectBox.focus();
            return false;
        }
        return true;
    }

    function initEditor() {
        const container = document.getElementById('messagediv');
        const messageField = document.getElementsByName('message')[0];
        if (!container || !messageField) {
            return;
        }
        try {
            const Editor = window.toastui.Editor;
            editor = new Editor({
                el: container,
                initialEditType: 'wysiwyg',
                usageStatistics: false,
                height: '500px',
                language: settings.editorLanguage,
                customHTMLSanitizer: (html) => carlosPage.clean(html)
            });
            messageField.classList.add('msg-compose-textarea-hidden');
            editor.setMarkdown((settings.submissionError ? '' : '<br>') + messageField.value);
            editor.moveCursorToStart();
        } catch (error) {
            console.error('Toast UI Editor failed to initialize:', error);
            messageField.classList.remove('msg-compose-textarea-hidden');
            const warning = document.createElement('div');
            warning.className = 'alert alert-warning mt-2';
            warning.textContent = settings.editorLoadWarning;
            container.parentNode.insertBefore(warning, container);
        }
    }

    function updateHistoryUrl() {
        const composeUrl = new URL(window.location.href);
        composeUrl.searchParams.set('attachmentKey', settings.attachmentKey);
        if (settings.answeredMessageId > 0) {
            composeUrl.searchParams.set('messageNo', String(settings.answeredMessageId));
            if (settings.chartPatientNo) {
                composeUrl.searchParams.set('chartPatientNo', settings.chartPatientNo);
            }
        }
        window.history.replaceState(window.history.state, '', composeUrl);
    }

    // Called by selfCloseAndRefreshOpener.jsp when PDF attachment staging finishes.
    window.onAttachmentAdded = () => {
        const indicator = document.getElementById('pdf-attachment-indicator');
        if (indicator) {
            indicator.classList.remove('msg-compose-indicator-hidden');
        }
    };

    carlosPage.start('messenger.createMessage', (root) => {
        settings = JSON.parse(root.dataset.settings);
        updateHistoryUrl();
        if (settings.submissionError) {
            showAlert(settings.submissionError, 'danger');
        }
        initEditor();
        const form = document.forms[0];
        if (form && form.keyword && form.demographic_no && form.selectedDemo && window.carlosMessenger) {
            window.carlosMessenger.initDemographicAutocomplete(
                settings.searchAutocompleteUrl,
                form.keyword,
                form.demographic_no,
                form.selectedDemo
            );
        }
    });

    carlosPage.on('click', {
        'messenger.checkGroup': (groupCheckbox) => {
            if (!groupCheckbox.id) {
                return;
            }
            document.querySelectorAll('input.' + CSS.escape(groupCheckbox.id)).forEach((input) => {
                input.checked = groupCheckbox.checked;
            });
        },
        'messenger.prepareSend': (button) => {
            writeToMessage();
            const form = button.form || document.forms[0];
            if (form && form.archiveAfterSend) {
                form.archiveAfterSend.value = '';
            }
        },
        'messenger.sendAndArchive': (button) => {
            const form = button.form || document.forms[0];
            if (!form || !validateFields(form)) {
                return;
            }
            const messageNo = button.dataset.messageId || '';
            form.archiveAfterSend.value = /^[1-9]\d*$/.test(messageNo) ? '1' : '';
            form.submit();
        },
        'messenger.searchDemo': () => {
            const form = document.forms[0];
            if (form && window.carlosMessenger) {
                window.carlosMessenger.popupSearchDemo(settings.searchDemoUrl, form.keyword ? form.keyword.value : '');
            }
        },
        'messenger.attachDemo': () => {
            const form = document.forms[0];
            const demographic = form && form.demographic_no ? form.demographic_no.value : '';
            if (!demographic || demographic === 'null') {
                showAlert(settings.msgSelectDemographic, 'warning');
                return;
            }
            const url = settings.attachmentFramesetUrl
                + '?demographic_no=' + encodeURIComponent(demographic)
                + '&attachmentKey=' + encodeURIComponent(settings.attachmentKey);
            const windowProps = 'height=700,width=900,location=0,scrollbars=1,menubar=0,toolbar=1,resizable=1,screenX=0,screenY=0,top=0,left=0';
            const popUp = window.open(url, 'msgAttachDemo_' + settings.attachmentKey, windowProps);
            if (popUp) {
                if (!popUp.opener) {
                    popUp.opener = window;
                }
                popUp.focus();
            }
        },
        'messenger.clearDemographic': () => {
            const form = document.forms[0];
            if (form) {
                if (form.demographic_no) {
                    form.demographic_no.value = '';
                }
                if (form.selectedDemo) {
                    form.selectedDemo.value = 'none';
                }
            }
        }
    });

    carlosPage.on('submit', {
        'messenger.validateSend': (form, event) => {
            if (!validateFields(form)) {
                event.preventDefault();
            }
        }
    });
}());
