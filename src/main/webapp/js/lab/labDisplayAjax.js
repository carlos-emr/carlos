/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side actions for lab/CA/ALL/labDisplayAjax.jsp (classic inbox HL7 preview).
 */
(function () {
    'use strict';

    function settingsOf(element) {
        const root = element.closest('[data-lab-ajax-settings]');
        return root ? JSON.parse(root.dataset.labAjaxSettings || '{}') : {};
    }

    function openPopup(url, windowName, width, height) {
        if (!url) return;
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        const popup = window.open(url, windowName || 'popup', props);
        if (popup) popup.focus();
    }

    async function handleLab(settings, formId, labId, action, version) {
        const contextPath = settings.contextPath || '';
        let json;
        try {
            const response = await carlosPage.send(contextPath + '/documentManager/InboxManageLabPatient', {
                labid: labId
            });
            json = await response.json();
        } catch {
            return;
        }
        if (!json) return;

        if (json.isLinkedToDemographic) {
            const demoId = json.demoId || '';
            if (action === 'ackLab') {
                if (!settings.confirmAckEnabled || window.confirm(settings.msgConfirmAck || 'Click OK to acknowledge')) {
                    const statusEl = document.getElementById('status_' + labId);
                    if (statusEl) statusEl.value = 'A';
                    await updateStatus(settings, formId);
                }
            } else if (action === 'msgLab') {
                if (demoId.length > 0) {
                    openPopup(contextPath + '/messenger/SendDemoMessage?demographic_no=' + encodeURIComponent(demoId), 'msg', 960, 700);
                }
            } else if (action === 'msgLabRecall') {
                if (demoId.length > 0) {
                    openPopup(contextPath + '/messenger/SendDemoMessage?demographic_no=' + encodeURIComponent(demoId) + '&recall', 'msgRecall', 980, 700);
                }
                openPopup(contextPath + '/tickler/ForwardDemographicTickler?docType=HL7&docId=' + encodeURIComponent(labId)
                    + '&demographic_no=' + encodeURIComponent(demoId) + (settings.recallTicklerQuery || ''), 'ticklerRecall', 600, 450);
            } else if (action === 'ticklerLab') {
                if (demoId.length > 0) {
                    openPopup(contextPath + '/tickler/ForwardDemographicTickler?docType=HL7&docId=' + encodeURIComponent(labId)
                        + '&demographic_no=' + encodeURIComponent(demoId), 'tickler', 600, 450);
                }
            } else if (action === 'addComment') {
                await addComment(settings, formId, labId, version);
            }
        } else {
            const nameEl = document.getElementById('demoName' + labId);
            const patientName = nameEl ? nameEl.value : '';
            if (action === 'ackLab') {
                if (window.confirm(settings.msgConfirmAckUnmatched || '')) {
                    const statusEl = document.getElementById('status_' + labId);
                    if (statusEl) statusEl.value = 'A';
                    await updateStatus(settings, formId);
                } else if (patientName) {
                    openPopup(contextPath + '/oscarMDS/SearchPatient?labType=HL7&segmentID='
                        + encodeURIComponent(labId) + '&name=' + patientName, 'searchPatientWindow', 680, 360);
                }
            } else {
                window.alert('Please relate lab to a demographic.');
                if (patientName) {
                    openPopup(contextPath + '/oscarMDS/SearchPatient?labType=HL7&segmentID='
                        + encodeURIComponent(labId) + '&name=' + patientName, 'searchPatientWindow', 680, 360);
                }
            }
        }
    }

    async function promptForComment(settings, action) {
        const labId = settings.segmentId;
        const ver = settings.displayLabVersion;
        const providerNo = settings.labCommentProviderNo || '';
        const textEl = document.getElementById('V' + ver + 'commentText' + labId + providerNo);
        const currentComment = textEl ? textEl.textContent.trim() : '';
        const entered = window.prompt(settings.msgComment || 'Please enter a comment', currentComment);
        if (entered === null) return;
        const commentEl = document.getElementById('comment_' + labId);
        if (commentEl) {
            commentEl.value = entered.length > 0 ? entered : currentComment;
        }
        await handleLab(settings, 'acknowledgeForm_' + labId, labId, action, ver);
    }

    async function addComment(settings, formId, labId, version) {
        const statusEl = document.getElementById('status_' + labId);
        if (statusEl && statusEl.value === '') {
            statusEl.value = 'N';
        }
        const form = document.getElementById(formId);
        if (!form) return;
        try {
            await carlosPage.send((settings.contextPath || '') + '/oscarMDS/AddReportComment', new FormData(form));
            const providerNo = settings.labCommentProviderNo || '';
            const labelEl = document.getElementById('V' + version + 'commentLabel' + labId + providerNo);
            const textEl = document.getElementById('V' + version + 'commentText' + labId + providerNo);
            const commentEl = document.getElementById('comment_' + labId);
            const newComment = commentEl ? commentEl.value : '';
            if (labelEl && textEl) {
                labelEl.textContent = 'comment: ';
                textEl.textContent = newComment;
            } else {
                window.alert("Comment '" + newComment + "' added!\nThis lab has been forwarded to you.");
            }
        } catch {
            window.alert(settings.msgCommentNotSaved || 'The comment was not saved. Please try again.');
        }
    }

    async function updateStatus(settings, formId) {
        const form = document.getElementById(formId);
        if (!form) return;
        try {
            await carlosPage.send((settings.contextPath || '') + '/oscarMDS/UpdateStatus', new FormData(form));
            const parts = formId.split('_');
            if (parts[1]) {
                const labEl = document.getElementById('labdoc_' + parts[1]);
                if (labEl) labEl.classList.add('carlos-collapsed');
                if (typeof window.refreshCategoryList === 'function') {
                    window.refreshCategoryList();
                }
            }
        } catch {
            window.alert(settings.msgReviewNotSaved || 'Your review was not saved and the report stays in the inbox.');
        }
    }

    async function changeLabLabel(settings, address, data, segmentId) {
        const stored = data.get('label');
        try {
            await carlosPage.send(address, data);
            const labelSpanEl = document.getElementById('labelspan_' + segmentId);
            if (labelSpanEl) {
                labelSpanEl.replaceChildren();
                const italicEl = document.createElement('i');
                italicEl.textContent = ' Label: ' + (stored || '(not set)');
                labelSpanEl.appendChild(italicEl);
            }
            const labelEl = document.getElementById('label_' + segmentId);
            if (labelEl) labelEl.value = '';
            const removeEl = document.getElementById('removeLabel_' + segmentId);
            if (removeEl) removeEl.hidden = !stored;
        } catch (error) {
            window.alert(error && error.status === 400
                ? (settings.msgLabelRequired || 'Type a label first.')
                : (settings.msgLabelNotSaved || 'The label was not changed.'));
        }
    }

    carlosPage.on('click', {
        'labAjax.ack': (button) => {
            const settings = settingsOf(button);
            if (settings.skipComment) {
                handleLab(settings, 'acknowledgeForm_' + settings.segmentId, settings.segmentId, 'ackLab', settings.displayLabVersion);
            } else {
                promptForComment(settings, 'ackLab');
            }
        },
        'labAjax.comment': (button) => {
            promptForComment(settingsOf(button), 'addComment');
        },
        'labAjax.forward': (button) => {
            openPopup(button.dataset.url, 'providerselect', 400, 300);
        },
        'labAjax.print': (button) => {
            const settings = settingsOf(button);
            const form = document.getElementById('acknowledgeForm_' + settings.segmentId);
            if (!form) return;
            form.action = (settings.contextPath || '') + '/lab/CA/ALL/PrintPDF';
            form.submit();
        },
        'labAjax.action': (button) => {
            const settings = settingsOf(button);
            handleLab(settings, '', settings.segmentId, button.dataset.action, settings.displayLabVersion);
        },
        'labAjax.linkReq': (button) => {
            if (button.dataset.url) {
                window.open(button.dataset.url, 'linkwin', 'width=500, height=200');
            }
        },
        'labAjax.createLabel': (button) => {
            const settings = settingsOf(button);
            const labForm = document.getElementById('labLabelForm' + settings.segmentId);
            const ackForm = document.getElementById('acknowledgeForm_' + settings.segmentId);
            if (!labForm) return;
            if (ackForm && labForm.elements.label && ackForm.elements.label) {
                labForm.elements.label.value = ackForm.elements.label.value;
            }
            const data = new URLSearchParams(new FormData(labForm));
            changeLabLabel(settings, (settings.contextPath || '') + '/lab/CA/ALL/createLabLabel', data, settings.segmentId);
        },
        'labAjax.removeLabel': (button) => {
            const settings = settingsOf(button);
            if (!window.confirm(settings.msgConfirmRemoveLabel || 'Remove the label from this lab report?')) return;
            const labForm = document.getElementById('labLabelForm' + settings.segmentId);
            if (!labForm) return;
            const data = new URLSearchParams(new FormData(labForm));
            data.delete('label');
            changeLabLabel(settings, (settings.contextPath || '') + '/lab/CA/ALL/RemoveLabLabel', data, settings.segmentId);
        },
        'labAjax.popup': (control, event) => {
            if (control.tagName === 'A') event.preventDefault();
            openPopup(control.dataset.url || control.getAttribute('href'),
                control.dataset.window || 'labPopup',
                control.dataset.width || '900',
                control.dataset.height || '660');
        },
        'labAjax.toggleSection': (link, event) => {
            event.preventDefault();
            const target = document.getElementById(link.dataset.target);
            if (!target) return;
            target.hidden = !target.hidden;
        }
    });

    carlosPage.on('submit', {
        'labAjax.labelForm': (form, event) => {
            event.preventDefault();
            const settings = settingsOf(form);
            const data = new URLSearchParams(new FormData(form));
            changeLabLabel(settings, (settings.contextPath || '') + '/lab/CA/ALL/createLabLabel', data, settings.segmentId);
        },
        'labAjax.noSubmit': (form, event) => {
            event.preventDefault();
        }
    });
}());
