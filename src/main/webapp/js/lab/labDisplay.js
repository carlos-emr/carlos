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
 *
 * Derived from WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    /** Session key of the one-shot notice that a confirmed unlink archived readings (#6214). */
    const UNLINK_NOTICE_KEY = 'carlos.lab.unlinkArchivedNotice';
    const UNLINK_NOTICE_VISIBLE_MS = 10000;
    const UNLINK_NOTICE_MAX_AGE_MS = 120000;

    /** Comments the server refused, keyed by report ID, so retries preserve typed text. */
    const unsavedComments = new Map();
    /** In-flight unlink requests keyed by report ID. */
    const unlinkInFlight = new Set();
    /** Retained unlink reasons keyed by report ID. */
    const unlinkReasons = Object.create(null);

    const root = document.getElementById('lab-display-root');
    const settings = root && root.dataset.settings ? JSON.parse(root.dataset.settings) : null;

    if (settings) {
        // Shared legacy globals read by oscarMDSIndex.js (top-level listener and popup helpers).
        window.contextpath = settings.contextPath;
        window.ctx = settings.contextPath;
        window.carlosContextPath = settings.contextPath;
        window.providerNo = settings.providerNo;
        window._in_window = settings.inWindow;
        window.labNo = settings.labNo;
        window.demographicNo = settings.demographicNo;
    }

    function popupStart(height, width, url, windowName) {
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        window.open(url, windowName || 'helpwindow', props);
    }

    // Called by PatientSearch.jsp after linking a lab to a patient.
    window.updateLabDemoStatus = function (labno) {
        const table = document.getElementById('DemoTable' + labno);
        if (table) {
            table.style.backgroundColor = '#FFF';
        }
    };

    function confirmAck() {
        return settings.confirmAck ? window.confirm(settings.messages.confirmAck) : true;
    }

    function confirmAckUnmatched() {
        return window.confirm(settings.messages.confirmAckUnmatched);
    }

    function matchMe() {
        if (settings && settings.matchOnLoad && settings.patientSearchUrl) {
            popupStart(360, 680, settings.patientSearchUrl, 'searchPatientWindow');
        }
    }

    function getComment(action, segmentId) {
        let comment = '';
        const textEl = document.getElementById(settings.providerNo + '_' + segmentId + 'commentText');
        if (textEl !== null) {
            // Read textContent so repeated edits do not double-encode HTML entities.
            comment = textEl.textContent || '';
        }
        const unsaved = unsavedComments.get(String(segmentId));
        if (unsaved !== undefined) {
            comment = unsaved;
        }
        const entered = window.prompt(settings.messages.comment, comment);
        if (entered === null) {
            return false;
        }
        const ackForm = document.forms['acknowledgeForm_' + segmentId];
        if (ackForm && ackForm.comment) {
            ackForm.comment.value = entered.length > 0 ? entered : comment;
        }
        handleLab('acknowledgeForm_' + segmentId, segmentId, action);
        return false;
    }

    function addComment(formid, labid) {
        const labStatusEl = document.getElementById('labStatus_' + labid);
        if (labStatusEl && labStatusEl.value === '') {
            labStatusEl.value = 'N';
        }
        const formEl = document.getElementById(formid);
        if (!formEl) {
            console.error('Form not found: ' + formid);
            return;
        }
        carlosPage.send(settings.addCommentUrl, new FormData(formEl))
            .then(() => {
                unsavedComments.delete(String(labid));
                window.location.reload();
            })
            .catch((error) => {
                console.error('Failed to add comment:', error);
                if (formEl.comment) {
                    unsavedComments.set(String(labid), formEl.comment.value);
                }
                window.alert('The comment was not saved. Your text is retained on this page: choose Comment to try again. Refreshing will clear it.');
            });
    }

    function printPDF(labid) {
        const form = document.forms['acknowledgeForm_' + labid];
        if (form) {
            form.action = settings.printPdfUrl;
            form.submit();
        }
    }

    function linkreq(rptId, reqId) {
        let link = settings.linkReqUrl + '?table=hl7TextMessage&rptid=' + encodeURIComponent(rptId)
            + '&reqid=' + encodeURIComponent(reqId);
        if (settings.demographicNo) {
            link += '&demographicNo=' + encodeURIComponent(settings.demographicNo);
        }
        window.open(link, 'linkwin', 'width=500, height=200');
    }

    function openPopup(url, height, width, name) {
        if (typeof window.popup === 'function') {
            window.popup(height, width, url, name);
        } else {
            popupStart(height, width, url, name);
        }
    }

    function handleLab(formid, labid, action, beforeAcknowledge) {
        return carlosPage.send(settings.labPatientCheckUrl, {labid: String(labid)})
            .then((response) => response.json())
            .then((json) => {
                if (json == null) {
                    return undefined;
                }
                if (json.isLinkedToDemographic) {
                    const demoid = json.demoId;
                    if (action === 'ackLab') {
                        if (confirmAck()) {
                            return Promise.resolve(beforeAcknowledge ? beforeAcknowledge() : undefined).then(() => {
                                const statusEl = document.getElementById('labStatus_' + labid);
                                if (statusEl) {
                                    statusEl.value = 'A';
                                }
                                return window.updateStatus(formid, Boolean(beforeAcknowledge));
                            });
                        }
                    } else if (action === 'msgLab') {
                        if (demoid != null && demoid.length > 0) {
                            openPopup(settings.sendDemoMessageUrl + '?demographic_no=' + encodeURIComponent(demoid),
                                700, 960, 'msg');
                        }
                    } else if (action === 'msgLabRecall') {
                        if (demoid != null && demoid.length > 0) {
                            openPopup(settings.sendDemoMessageUrl + '?demographic_no=' + encodeURIComponent(demoid) + '&recall',
                                700, 980, 'msgRecall');
                            const taskTo = settings.recallTaskTo
                                ? '&taskTo=' + encodeURIComponent(settings.recallTaskTo) : '';
                            openPopup(settings.forwardTicklerUrl + '?docType=HL7&docId=' + encodeURIComponent(labid)
                                + '&demographic_no=' + encodeURIComponent(demoid) + taskTo
                                + '&priority=' + encodeURIComponent(settings.recallTicklerPriority) + '&recall',
                            450, 600, 'ticklerRecall');
                        }
                    } else if (action === 'ticklerLab') {
                        if (demoid != null && demoid.length > 0) {
                            openPopup(settings.forwardTicklerUrl + '?docType=HL7&docId=' + encodeURIComponent(labid)
                                + '&demographic_no=' + encodeURIComponent(demoid), 450, 600, 'tickler');
                        }
                    } else if (action === 'addComment') {
                        addComment(formid, labid);
                    }
                } else if (action === 'ackLab') {
                    if (confirmAckUnmatched()) {
                        return Promise.resolve(beforeAcknowledge ? beforeAcknowledge() : undefined).then(() => {
                            const statusEl = document.getElementById('labStatus_' + labid);
                            if (statusEl) {
                                statusEl.value = 'A';
                            }
                            return window.updateStatus(formid, Boolean(beforeAcknowledge));
                        });
                    }
                    matchMe();
                } else {
                    window.alert('Please relate lab to a patient');
                    matchMe();
                }
                return undefined;
            })
            .catch((error) => {
                if (beforeAcknowledge) {
                    throw error;
                }
                console.error('Failed to process lab action:', error);
                window.alert('An error occurred while processing this lab. Please refresh the page and try again.');
            });
    }

    // Called by share/javascript/labFiling.js when submitting the combined file-and-acknowledge dialog.
    window.handleLab = handleLab;

    function rememberUnlinkNotice(labNo, archived) {
        if (!Number.isInteger(archived) || archived < 1) {
            return;
        }
        try {
            window.sessionStorage.setItem(UNLINK_NOTICE_KEY,
                JSON.stringify({labNo: String(labNo), archived, at: Date.now()}));
        } catch {
            // Unavailable or full storage loses only the notice, never the confirmed unlink.
        }
    }

    function showUnlinkNotice() {
        let notice;
        try {
            const kept = window.sessionStorage.getItem(UNLINK_NOTICE_KEY);
            window.sessionStorage.removeItem(UNLINK_NOTICE_KEY);
            notice = kept ? JSON.parse(kept) : null;
        } catch {
            return;
        }
        const age = notice ? Date.now() - notice.at : NaN;
        if (!notice || typeof notice.labNo !== 'string' || !/^[1-9]\d*$/.test(notice.labNo)
            || !Number.isInteger(notice.archived) || notice.archived < 1
            || !(age >= 0 && age <= UNLINK_NOTICE_MAX_AGE_MS)) {
            return;
        }
        const report = document.getElementById('lab_' + notice.labNo);
        if (!report) {
            return;
        }

        const box = document.createElement('div');
        box.className = 'alert alert-info alert-dismissible fade show shadow position-fixed top-0 start-50 translate-middle-x mt-2 DoNotPrint lab-unlink-notice';
        box.setAttribute('role', 'status');
        box.setAttribute('aria-live', 'polite');
        box.setAttribute('data-carlos-lab-unlink-notice', String(notice.archived));

        const text = document.createElement('span');
        text.textContent = settings.messages.unlinkArchived.replace('{0}', String(notice.archived));
        box.appendChild(text);

        const close = document.createElement('button');
        close.type = 'button';
        close.className = 'btn-close';
        close.setAttribute('aria-label', settings.messages.unlinkNoticeClose);
        box.appendChild(close);

        let timer = null;
        let closed = false;

        function disarm() {
            window.clearTimeout(timer);
            timer = null;
        }

        function dismiss() {
            if (closed) {
                return;
            }
            closed = true;
            disarm();
            window.removeEventListener('focus', arm);
            window.removeEventListener('blur', disarm);
            if (window.bootstrap && window.bootstrap.Alert) {
                window.bootstrap.Alert.getOrCreateInstance(box).close();
            } else {
                box.remove();
            }
        }

        function arm() {
            window.clearTimeout(timer);
            timer = window.setTimeout(dismiss, UNLINK_NOTICE_VISIBLE_MS);
        }

        close.addEventListener('click', dismiss);
        window.addEventListener('focus', arm);
        window.addEventListener('blur', disarm);
        report.insertBefore(box, report.firstChild);
        box.scrollIntoView({block: 'nearest'});
        if (document.hasFocus()) {
            arm();
        }
    }

    function unlinkDemographic(labNo, assignmentRevision) {
        const key = String(labNo);
        if (unlinkInFlight.has(key)) {
            return;
        }
        const initialReason = unlinkReasons[key] || 'Incorrect demographic';
        const reason = window.prompt(settings.messages.unlink, initialReason);
        if (reason === null || reason.length === 0) {
            return;
        }
        unlinkReasons[key] = reason;
        unlinkInFlight.add(key);

        carlosPage.send(settings.unlinkUrl, {reason, labNo: key, assignmentRevision})
            .then((response) => response.json().then((data) => {
                if (!data || data.success !== true) {
                    throw new Error('The lab could not be unlinked.');
                }
                return data;
            }))
            .then((data) => {
                delete unlinkReasons[key];
                rememberUnlinkNotice(key, data.archivedMeasurementCount);
                let refreshFailed = false;
                try {
                    const opener = carlosPage.opener();
                    if (opener && opener.location) {
                        opener.location.reload();
                    }
                } catch (refreshError) {
                    refreshFailed = true;
                    console.error('Lab unlinked; inbox refresh failed:', refreshError);
                }
                try {
                    window.location.reload();
                } catch (refreshError) {
                    refreshFailed = true;
                    console.error('Lab unlinked; report refresh failed:', refreshError);
                }
                if (refreshFailed) {
                    window.alert('The lab was unlinked. Refresh the report and inbox manually to update their displayed status.');
                }
            })
            .catch((error) => {
                console.error('Failed to unlink demographic:', error);
                if (error && error.status === 409) {
                    window.alert(settings.messages.assignmentConflict);
                    return;
                }
                window.alert('The unlink could not be confirmed. Your reason is retained on this page for retry. Refreshing will clear the reason.');
            })
            .finally(() => {
                unlinkInFlight.delete(key);
            });
    }

    function submitLabel(segmentId) {
        const ackForm = document.forms['acknowledgeForm_' + segmentId];
        const labForm = document.forms['labLabelForm_' + segmentId];
        if (ackForm && ackForm.label && labForm && labForm.label) {
            labForm.label.value = ackForm.label.value;
        }
    }

    function changeLabel(segmentId, address, label) {
        const labNoEl = document.getElementById('labNum_' + segmentId);
        const removeBtn = document.getElementById('removeLabel_' + segmentId);
        const payload = {label};
        if (labNoEl) {
            payload.lab_no = labNoEl.value;
        }
        carlosPage.send(address, payload)
            .then(() => {
                const spanI = document.querySelector('#labelspan_' + segmentId + ' i');
                if (spanI) {
                    spanI.textContent = label || '(not set)';
                }
                if (removeBtn) {
                    removeBtn.hidden = !label;
                }
                const ackForm = document.forms['acknowledgeForm_' + segmentId];
                if (ackForm && ackForm.label) {
                    ackForm.label.value = '';
                }
            })
            .catch((error) => {
                console.error('Error saving lab label:', error);
                window.alert(error && error.status === 400
                    ? settings.messages.labelRequired : settings.messages.labelNotSaved);
            });
    }

    function dropFromInboxhubDirectly(segmentId, labType, clearedCount, chain) {
        if (!segmentId || segmentId.length === 0) {
            return false;
        }
        try {
            const target = carlosPage.opener();
            if (!target) {
                return false;
            }
            if (typeof target.dropAcknowledgedInboxhubItem === 'function') {
                const handled = target.dropAcknowledgedInboxhubItem(
                    segmentId, labType, clearedCount, chain ? [] : undefined, chain ? chain.affectedVersionIds : undefined) === true;
                if (!handled && typeof target.fetchInboxhubData === 'function') {
                    target.fetchInboxhubData();
                }
                return true;
            }
            if (typeof target.removeReport === 'function') {
                target.removeReport(segmentId, labType);
                if (typeof target.fetchInboxhubData === 'function') {
                    target.fetchInboxhubData();
                }
                return true;
            }
            return false;
        } catch {
            return false;
        }
    }

    function notifyInboxhubAfterMacro(formid, clearedCount, chain) {
        let segmentId = '';
        let labType = 'HL7';
        const formEl = formid ? document.getElementById(formid) : null;
        if (formEl && formEl.elements) {
            if (formEl.elements.segmentID) {
                segmentId = formEl.elements.segmentID.value;
            }
            if (formEl.elements.labType) {
                labType = formEl.elements.labType.value;
            }
        }
        try {
            const bc = new BroadcastChannel('inboxhub-refresh');
            bc.postMessage({
                action: 'refresh',
                segmentID: segmentId,
                labType,
                clearedCount,
                retainedVersionIds: chain ? [] : undefined,
                affectedVersionIds: chain ? chain.affectedVersionIds : undefined
            });
            bc.close();
            return true;
        } catch {
            return dropFromInboxhubDirectly(segmentId, labType, clearedCount, chain);
        }
    }

    function closeLabAfterMacro(formid, acknowledged) {
        const formEl = formid ? document.getElementById(formid) : null;
        const elements = formEl && formEl.elements ? formEl.elements : null;
        const segmentId = elements && elements.segmentID ? elements.segmentID.value : '';
        const labType = elements && elements.labType ? elements.labType.value : 'HL7';

        if (window.frameElement) {
            if (acknowledged) {
                const card = window.frameElement.closest('.document-card.card');
                if (card) {
                    card.style.display = 'none';
                }
            }
            return;
        }

        if (settings.inWindow) {
            const opener = carlosPage.opener();
            if (acknowledged && opener && segmentId.length > 0) {
                if (typeof opener.removeInboxhubRow === 'function') {
                    opener.removeInboxhubRow(segmentId, labType);
                } else if (typeof opener.removeReport === 'function') {
                    opener.removeReport(segmentId, labType);
                }
            }
            window.close();
            return;
        }

        if (acknowledged && segmentId.length > 0) {
            const inlineCard = document.getElementById('labdoc_' + segmentId);
            if (inlineCard) {
                inlineCard.style.display = 'none';
            }
        }
    }

    function runMacroInternal(name, formid, closeOnSuccess, demographicNo) {
        let url = settings.runMacroUrl + '?name=' + encodeURIComponent(name);
        if (demographicNo && demographicNo.length > 0) {
            url += '&demographicNo=' + encodeURIComponent(demographicNo);
        }
        const formEl = document.getElementById(formid);
        if (!formEl) {
            return;
        }
        carlosPage.send(url, new FormData(formEl))
            .then((response) => response.json())
            .then((json) => {
                if (json && json.success) {
                    if (json.acknowledged) {
                        notifyInboxhubAfterMacro(formid, json.clearedCount, json);
                    }
                    if (closeOnSuccess) {
                        closeLabAfterMacro(formid, json.acknowledged);
                    }
                } else {
                    window.alert(json && json.error ? json.error : 'Macro execution failed. Please try again.');
                }
            })
            .catch((error) => {
                console.error('Failed to run macro:', error);
                window.alert('An error occurred while running the macro. Please refresh and try again.');
            });
    }

    function runMacro(name, formid, segmentId, closeOnSuccess) {
        carlosPage.send(settings.labPatientCheckUrl, {labid: String(segmentId)})
            .then((response) => response.json())
            .then((json) => {
                if (json != null) {
                    const demoId = json.isLinkedToDemographic ? String(json.demoId || '') : '';
                    runMacroInternal(name, formid, closeOnSuccess, demoId);
                }
            })
            .catch((error) => {
                console.error('Failed to run macro:', error);
                window.alert('An error occurred while running the macro. Please refresh and try again.');
            });
    }

    function findAbnormalLabs(labConfigs) {
        const abnormalLabs = [];
        const rows = document.querySelectorAll('tr.NormalRes, tr.AbnormalRes, tr.HiLoRes');
        rows.forEach((row) => {
            const cells = row.querySelectorAll('td');
            cells.forEach((cell, i) => {
                cell.querySelectorAll('a').forEach((anchor) => {
                    const testName = anchor.textContent.trim();
                    const lab = labConfigs.find((entry) => testName === entry.testName);
                    if (lab && i + 1 < cells.length) {
                        const resultText = cells[i + 1].textContent.trim().replace(/^[<>]=?\s*/, '');
                        const value = Number.parseFloat(resultText);
                        if (!Number.isNaN(value) && (value < lab.normalRange.min || value > lab.normalRange.max)
                            && !abnormalLabs.includes(lab)) {
                            abnormalLabs.push(lab);
                        }
                    }
                });
            });
        });
        return abnormalLabs;
    }

    async function fetchLabValues(lab) {
        const url = settings.labValuesUrl
            + '?testName=' + encodeURIComponent(lab.testName)
            + '&demo=' + encodeURIComponent(settings.demographicNo)
            + '&labType=HL7&identifier=' + encodeURIComponent(lab.LOINC);
        try {
            const response = await carlosPage.get(url);
            const doc = new DOMParser().parseFromString(await response.text(), 'text/html');
            const rows = doc.querySelectorAll('tr.NormalRes, tr.AbnormalRes, tr.LoRes, tr.HiLoRes');
            rows.forEach((row) => {
                const cells = row.querySelectorAll('td');
                if (cells.length < 6) {
                    return;
                }
                const value = cells[1].textContent.trim();
                const dateMatch = cells[5].textContent.trim().match(/^(\d{4}-\d{2}-\d{2})/);
                if (dateMatch && lab.values.length < 10) {
                    lab.values.push(value);
                    lab.dates.push(dateMatch[1]);
                }
            });
        } catch (error) {
            console.error('Error fetching lab history:', error);
        }
    }

    function insertLabValues(lab) {
        document.querySelectorAll('tr.NormalRes, tr.AbnormalRes, tr.HiLoRes').forEach((row) => {
            const cells = row.querySelectorAll('td');
            cells.forEach((cell, cellIndex) => {
                cell.querySelectorAll('a').forEach((anchor) => {
                    const anchorText = anchor.textContent.replace(/\s+/g, ' ').trim();
                    if (anchorText !== lab.testName || cellIndex + 1 >= cells.length) {
                        return;
                    }
                    const resultCell = cells[cellIndex + 1];
                    const recentResult = Number.parseFloat(resultCell.textContent.trim().replace(/^[<>]=?\s*/, ''));
                    if (Number.isNaN(recentResult)
                        || (recentResult >= lab.normalRange.min && recentResult <= lab.normalRange.max)) {
                        return;
                    }
                    const span = document.createElement('span');
                    span.className = 'lab-hx-inline';
                    span.textContent = ' (' + lab.values.slice(1, 3).join(' / ') + ')';

                    const tooltip = document.createElement('div');
                    tooltip.className = 'custom-tooltip lab-hx-tooltip';
                    lab.values.forEach((val, idx) => {
                        const rowEl = document.createElement('div');
                        const valueEl = document.createElement('strong');
                        valueEl.textContent = val;
                        const dateEl = document.createElement('strong');
                        dateEl.className = 'lab-hx-date';
                        dateEl.textContent = lab.dates[idx];
                        rowEl.append(valueEl, document.createTextNode(' '), dateEl);
                        tooltip.appendChild(rowEl);
                    });
                    document.body.appendChild(tooltip);

                    span.addEventListener('mouseover', (event) => {
                        tooltip.style.left = (event.pageX + 10) + 'px';
                        tooltip.style.top = (event.pageY + 10) + 'px';
                        tooltip.style.display = 'block';
                    });
                    span.addEventListener('mousemove', (event) => {
                        tooltip.style.left = (event.pageX + 10) + 'px';
                        tooltip.style.top = (event.pageY + 10) + 'px';
                    });
                    span.addEventListener('mouseout', () => {
                        tooltip.style.display = 'none';
                    });

                    resultCell.appendChild(span);
                });
            });
        });
    }

    async function loadHL7hx() {
        const labConfigs = (settings.labConfigs || []).map((entry) => ({
            ...entry,
            values: [],
            dates: []
        }));
        const abnormalLabs = findAbnormalLabs(labConfigs);
        for (const lab of abnormalLabs) {
            await fetchLabValues(lab);
            insertLabValues(lab);
        }
    }

    carlosPage.start('lab.display', () => {
        if (!settings) {
            return;
        }
        if (typeof window.fetchCsrfToken === 'function') {
            window.fetchCsrfToken(settings.contextPath).catch(() => {
                // carlosPage.send and carlosCsrfForm fetch tokens on demand if bootstrap failed.
            });
        }
        matchMe();
        loadHL7hx();
        showUnlinkNotice();
    });

    carlosPage.on('submit', {
        'lab.prevent-submit': (_form, event) => {
            event.preventDefault();
        }
    });

    carlosPage.on('click', {
        'lab.run-macro': (control, event) => {
            event.preventDefault();
            runMacro(
                control.dataset.macroName,
                control.dataset.formId,
                control.dataset.segmentId,
                control.dataset.closeOnSuccess === 'true');
        },
        'lab.acknowledge': (control) => {
            const segmentId = control.dataset.segmentId;
            const mode = control.dataset.ackMode;
            if (mode === 'filing') {
                window.openLabFilingDialog(segmentId, true);
            } else if (mode === 'direct') {
                handleLab('acknowledgeForm_' + segmentId, segmentId, 'ackLab');
            } else {
                getComment('ackLab', segmentId);
            }
        },
        'lab.file-for-others': (control) => {
            window.openLabFilingDialog(control.dataset.segmentId, false);
        },
        'lab.comment': (control) => {
            getComment('addComment', control.dataset.segmentId);
        },
        'lab.forward': (control) => {
            window.ForwardSelectedRows(control.dataset.segmentId + ':HL7', '', '');
        },
        'lab.print-pdf': (control) => {
            printPDF(control.dataset.segmentId);
        },
        'lab.action': (control) => {
            handleLab('', control.dataset.segmentId, control.dataset.labAction);
        },
        'lab.unlink': (control) => {
            unlinkDemographic(control.dataset.labNo, control.dataset.assignmentRevision);
        },
        'lab.link-req': (control) => {
            linkreq(control.dataset.segmentId, control.dataset.reqId);
        },
        'lab.open-popup': (control, event) => {
            if (control.tagName === 'A') {
                if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                    return;
                }
                event.preventDefault();
                popupStart(
                    Number(control.dataset.popupHeight || 660),
                    Number(control.dataset.popupWidth || 900),
                    control.href,
                    control.dataset.popupName || 'helpwindow');
            } else if (control.dataset.popupUrl) {
                popupStart(
                    Number(control.dataset.popupHeight || 360),
                    Number(control.dataset.popupWidth || 680),
                    control.dataset.popupUrl,
                    control.dataset.popupName || 'helpwindow');
            }
        },
        'lab.create-label': (control) => {
            const segmentId = control.dataset.segmentId;
            submitLabel(segmentId);
            const labelInput = document.getElementById('label_' + segmentId);
            changeLabel(segmentId, settings.createLabelUrl, labelInput ? labelInput.value : '');
        },
        'lab.remove-label': (control) => {
            const segmentId = control.dataset.segmentId;
            if (window.confirm(settings.messages.confirmRemoveLabel)) {
                changeLabel(segmentId, settings.removeLabelUrl, '');
            }
        },
        'lab.toggle-section': (control, event) => {
            event.preventDefault();
            const target = document.getElementById(control.dataset.targetId);
            if (!target) {
                return;
            }
            const hidden = target.style.display === 'none' || window.getComputedStyle(target).display === 'none';
            target.style.display = hidden ? 'block' : 'none';
        }
    });
}());
