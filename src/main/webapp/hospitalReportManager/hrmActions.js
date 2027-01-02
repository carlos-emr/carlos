/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function (global) {
    'use strict';

    var state = global.__carlosHrmState;
    if (!state) {
        state = {
            descriptionAttempts: Object.create(null)
        };
        global.__carlosHrmState = state;
    }

    var PATIENT_ACTION_BUTTON_PREFIXES = [
        'msgBtn_',
        'mainTickler_',
        'mainEchart_',
        'mainMaster_',
        'mainApptHistory_'
    ];

    function getContextPath() {
        if (typeof global.contextpath === 'string') {
            return global.contextpath;
        }
        if (typeof global.ctx === 'string') {
            return global.ctx;
        }
        if (typeof state.contextPath === 'string') {
            return state.contextPath;
        }
        return '';
    }

    function setStatusText(elementId, message) {
        var el = document.getElementById(elementId);
        if (el) {
            el.textContent = message == null ? '' : String(message);
        }
    }

    function setPatientActionButtonsEnabled(reportId, enabled) {
        var idStr = String(reportId);
        for (var i = 0; i < PATIENT_ACTION_BUTTON_PREFIXES.length; i++) {
            var btn = document.getElementById(PATIENT_ACTION_BUTTON_PREFIXES[i] + idStr);
            if (btn) {
                btn.disabled = !enabled;
            }
        }
    }

    function extractAjaxErrorMessage(xhr, textStatus) {
        if (textStatus === 'parsererror' && xhr && xhr.status >= 200 && xhr.status < 300) {
            return 'The server returned an unexpected response; please reload the page to verify whether your change was saved.';
        }
        if (xhr && xhr.responseJSON && typeof xhr.responseJSON.message === 'string' && xhr.responseJSON.message) {
            return xhr.responseJSON.message;
        }
        if (xhr && typeof xhr.responseText === 'string' && xhr.responseText.trim()) {
            try {
                var parsed = JSON.parse(xhr.responseText);
                if (parsed && typeof parsed.message === 'string' && parsed.message) {
                    return parsed.message;
                }
            } catch (ignored) {
                // Non-JSON error body; fall through to generic message.
            }
        }
        return 'Unable to complete the request. Please try again.';
    }

    /** Sends one change of a report to the address of that change. */
    function postModify(address, payload, handlers) {
        return global.jQuery.ajax({
            type: 'POST',
            url: getContextPath() + address,
            data: payload,
            dataType: 'json',
            success: function (result) {
                if (handlers && typeof handlers.onSuccess === 'function') {
                    handlers.onSuccess(result);
                }
            },
            error: function (xhr, textStatus) {
                if (handlers && typeof handlers.onError === 'function') {
                    handlers.onError(extractAjaxErrorMessage(xhr, textStatus), xhr, textStatus);
                }
            }
        });
    }

    function isSafeToken(value) {
        return /^[A-Za-z0-9_-]+$/.test(String(value == null ? '' : value));
    }

    function isInboxhubTarget(target) {
        if (!target) {
            return false;
        }
        try {
            if (typeof target.refreshInboxhubAfterHrmRevoke === 'function'
                || typeof target.dropAcknowledgedInboxhubItem === 'function'
                || typeof target.fetchInboxhubData === 'function') {
                return true;
            }
            if (target.document && typeof target.document.getElementById === 'function'
                && target.document.getElementById('inboxSearchForm')) {
                return true;
            }
        } catch (ignored) {
            return false;
        }
        return false;
    }

    function notifyInboxAfterSignOff(reportId, isSign, clearedCount) {
        var idStr = String(reportId);
        var broadcastSent = false;

        if (typeof global.BroadcastChannel === 'function') {
            try {
                var bc = new global.BroadcastChannel('inboxhub-refresh');
                var message;
                if (isSign) {
                    message = {
                        action: 'refresh',
                        segmentID: idStr,
                        labType: 'HRM'
                    };
                    if (clearedCount !== undefined && clearedCount !== null) {
                        message.clearedCount = clearedCount;
                    }
                } else {
                    message = {
                        action: 'hrm-revoked',
                        segmentID: idStr,
                        labType: 'HRM'
                    };
                }
                bc.postMessage(message);
                if (typeof bc.close === 'function') {
                    bc.close();
                }
                broadcastSent = true;
            } catch (ignored) {
                broadcastSent = false;
            }
        }

        var candidates = [];
        try {
            if (global.self && global.self.opener) {
                candidates.push(global.self.opener);
            }
        } catch (ignored) {
            // Cross-origin opener unavailable.
        }
        try {
            if (global.parent && global.parent !== global) {
                candidates.push(global.parent);
            }
        } catch (ignored) {
            // Cross-origin parent unavailable.
        }
        candidates.push(global);

        var visited = [];
        for (var i = 0; i < candidates.length; i++) {
            var target = candidates[i];
            if (!target || visited.indexOf(target) !== -1) {
                continue;
            }
            visited.push(target);

            try {
                var inboxhub = isInboxhubTarget(target);
                if (inboxhub) {
                    if (isSign) {
                        if (!broadcastSent) {
                            var dropped = (typeof target.dropAcknowledgedInboxhubItem === 'function')
                                && target.dropAcknowledgedInboxhubItem(idStr, 'HRM', clearedCount) === true;
                            if (!dropped && typeof target.fetchInboxhubData === 'function') {
                                target.fetchInboxhubData();
                            }
                        }
                    } else {
                        if (typeof target.refreshInboxhubAfterHrmRevoke === 'function') {
                            if (!broadcastSent) {
                                target.refreshInboxhubAfterHrmRevoke();
                            }
                        } else if (target.location && typeof target.location.reload === 'function') {
                            target.location.reload();
                        }
                    }
                    break;
                } else if (typeof target.refreshCategoryList === 'function') {
                    target.refreshCategoryList();
                    break;
                }
            } catch (ignored) {
                // Ignore cross-origin window access errors.
            }
        }

        if (!isSign) {
            return;
        }

        var rootEl = document.getElementById('hrmdoc_' + idStr);
        if (global.frameElement) {
            if (typeof global.jQuery === 'function') {
                var $card = global.jQuery(global.frameElement).closest('.document-card.card');
                if ($card && typeof $card.slideUp === 'function' && $card.length) {
                    $card.slideUp();
                    return;
                }
            }
            if (global.frameElement.closest) {
                var card = global.frameElement.closest('.document-card.card');
                if (card && card.style) {
                    card.style.display = 'none';
                    return;
                }
            }
            return;
        }

        if (rootEl && rootEl.getAttribute && rootEl.getAttribute('data-inbox-window') === 'true') {
            if (typeof global.close === 'function') {
                global.close();
            }
            return;
        }

        if (rootEl && rootEl.getAttribute && rootEl.getAttribute('data-inbox-inline') === 'true') {
            if (rootEl.style) {
                rootEl.style.display = 'none';
            }
        }
    }

    function ensureDemoStatusSpan(container) {
        var span = container.querySelector ? container.querySelector('.hrm-demo-status') : null;
        if (!span) {
            span = document.createElement('span');
            span.className = 'hrm-demo-status';
            if (container.firstChild) {
                container.insertBefore(document.createTextNode(' '), container.firstChild);
                container.insertBefore(span, container.firstChild);
            } else {
                container.appendChild(span);
            }
        }
        return span;
    }

    function clearChildren(el) {
        while (el && el.firstChild) {
            el.removeChild(el.firstChild);
        }
    }

    function updateHrmProviderAssignments(reportId, providers) {
        var idStr = String(reportId);
        var container = document.getElementById('assignedProviders' + idStr);
        if (!container) {
            return;
        }
        clearChildren(container);

        if (!Array.isArray(providers) || providers.length === 0) {
            container.appendChild(document.createTextNode('No providers currently assigned'));
            return;
        }

        for (var i = 0; i < providers.length; i++) {
            var provider = providers[i];
            if (!provider) {
                continue;
            }
            var row = document.createElement('div');
            row.appendChild(document.createTextNode(String(provider.name == null ? '' : provider.name)));

            if (provider.signedOff) {
                var ts = String(provider.signedOffTimestamp == null ? '' : provider.signedOffTimestamp);
                row.appendChild(document.createTextNode(' '));
                var abbr = document.createElement('abbr');
                abbr.setAttribute('title', ts ? ('Signed off at ' + ts) : 'Signed off');
                abbr.textContent = ts ? ('(Signed-Off ' + ts + ')') : '(Signed-Off)';
                row.appendChild(abbr);
            }

            row.appendChild(document.createTextNode(' '));
            var removeAnchor = document.createElement('a');
            removeAnchor.href = '#';
            (function (mappingId) {
                removeAnchor.onclick = function (event) {
                    if (event && typeof event.preventDefault === 'function') {
                        event.preventDefault();
                    }
                    global.removeProvFromHrm(mappingId, reportId);
                    return false;
                };
            })(provider.id);
            removeAnchor.appendChild(document.createTextNode('(remove)'));
            row.appendChild(removeAnchor);

            container.appendChild(row);
        }
    }

    function doSignOff(reportId, isSign) {
        var idStr = String(reportId);

        return postModify('/hospitalReportManager/ModifySignOff', {
            signedOff: isSign ? '1' : '0',
            reportId: idStr
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('signoffstatus' + idStr, (result && result.message) || 'Sign-off failed.');
                    return;
                }
                setStatusText('signoffstatus' + idStr, '');
                var btn = document.getElementById('signoff' + idStr);
                if (btn) {
                    btn.value = isSign ? 'Revoke Sign-Off' : 'Sign-Off';
                    if (typeof btn.hasAttribute === 'function' && btn.hasAttribute('data-on-click')) {
                        btn.setAttribute('data-sign', isSign ? 'false' : 'true');
                    } else {
                        btn.onclick = function () {
                            doSignOff(reportId, !isSign);
                            return false;
                        };
                    }
                }
                if (Array.isArray(result.providers)) {
                    updateHrmProviderAssignments(reportId, result.providers);
                }
                notifyInboxAfterSignOff(reportId, Boolean(isSign), result.clearedCount);
            },
            onError: function (message) {
                setStatusText('signoffstatus' + idStr, message);
            }
        });
    }

    /** Shows on the open page that the report is in this patient's chart now. */
    function showLinkedPatient(reportId, patientDisplayName, result) {
        var idStr = String(reportId);
        var statusContainer = document.getElementById('demostatus' + idStr);
        if (statusContainer) {
            clearChildren(statusContainer);
            var msgSpan = document.createElement('span');
            msgSpan.className = 'hrm-demo-status';
            msgSpan.textContent = result.message || 'Linked';
            statusContainer.appendChild(msgSpan);
            statusContainer.appendChild(document.createTextNode(' '));
            if (patientDisplayName) {
                statusContainer.appendChild(document.createTextNode(patientDisplayName + ' '));
            }
            var unlinkAnchor = document.createElement('a');
            unlinkAnchor.href = '#';
            unlinkAnchor.onclick = function (event) {
                if (event && typeof event.preventDefault === 'function') {
                    event.preventDefault();
                }
                carlosHrmUnlinkPatient(reportId);
                return false;
            };
            unlinkAnchor.appendChild(document.createTextNode('(remove)'));
            statusContainer.appendChild(unlinkAnchor);
        }
        var demoInputEl = document.getElementById('autocompletedemo' + idStr + 'hrm');
        if (demoInputEl && demoInputEl.style) {
            demoInputEl.style.display = 'none';
        }
        // The notice compared this report's former chart with that of another version.
        var correction = document.getElementById('carlos-hrm-chart-correction' + idStr);
        if (correction) {
            correction.hidden = true;
        }
        setPatientActionButtonsEnabled(reportId, true);

        if (Array.isArray(result.providers)) {
            updateHrmProviderAssignments(reportId, result.providers);
        } else if (result.mrpRouted === true) {
            var rootEl = document.getElementById('hrmdoc_' + idStr);
            var isInline = rootEl && rootEl.getAttribute && rootEl.getAttribute('data-inbox-inline') === 'true';
            if (!isInline && global.location && typeof global.location.reload === 'function') {
                global.location.reload();
            } else {
                var provStatusEl = document.getElementById('provstatus' + idStr);
                if (provStatusEl) {
                    provStatusEl.appendChild(document.createTextNode(
                        (provStatusEl.textContent ? ' ' : '') + 'Routed to patient MRP.'
                    ));
                }
            }
        }
    }

    function carlosHrmLinkPatient(reportId) {
        var idStr = String(reportId);
        var demoFindEl = document.getElementById('demofind' + idStr + 'hrm');
        var demoInputEl = document.getElementById('autocompletedemo' + idStr + 'hrm');
        var demographicNo = demoFindEl ? String(demoFindEl.value || '').trim() : '';
        var rawLabel = demoInputEl ? String(demoInputEl.value || '') : '';
        var parenIdx = rawLabel.indexOf('(');
        var patientDisplayName = (parenIdx >= 0 ? rawLabel.slice(0, parenIdx) : rawLabel).trim();

        return postModify('/hospitalReportManager/ModifyAssignDemographic', {
            reportId: idStr,
            demographicNo: demographicNo
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    var statusContainer = document.getElementById('demostatus' + idStr);
                    if (statusContainer) {
                        ensureDemoStatusSpan(statusContainer).textContent =
                            (result && result.message) || 'Unable to link patient.';
                    }
                    return;
                }
                showLinkedPatient(reportId, patientDisplayName, result);
            },
            onError: function (message) {
                var statusContainer = document.getElementById('demostatus' + idStr);
                if (statusContainer) {
                    ensureDemoStatusSpan(statusContainer).textContent = message;
                }
            }
        });
    }

    /** Files the open version in the chart that staff moved another version to; the button names that patient. */
    function carlosHrmFileWithOtherVersion(reportId, button) {
        var idStr = String(reportId);
        var demographicNo = button.getAttribute('data-demographic-no');
        return postModify('/hospitalReportManager/ModifyAssignDemographic', {
            reportId: idStr,
            demographicNo: demographicNo
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('chartcorrectionstatus' + idStr,
                        (result && result.message) || 'Unable to link patient.');
                    return;
                }
                var demoFindEl = document.getElementById('demofind' + idStr + 'hrm');
                if (demoFindEl) {
                    demoFindEl.value = demographicNo;
                }
                showLinkedPatient(reportId, button.getAttribute('data-demographic-name'), result);
            },
            onError: function (message) {
                setStatusText('chartcorrectionstatus' + idStr, message);
            }
        });
    }

    function carlosHrmUnlinkPatient(reportId) {
        var idStr = String(reportId);
        return postModify('/hospitalReportManager/ModifyRemoveDemographic', {
            reportId: idStr
        }, {
            onSuccess: function (result) {
                var statusContainer = document.getElementById('demostatus' + idStr);
                if (!result || result.success !== true) {
                    if (statusContainer) {
                        ensureDemoStatusSpan(statusContainer).textContent =
                            (result && result.message) || 'Unable to unlink patient.';
                    }
                    return;
                }
                if (statusContainer) {
                    clearChildren(statusContainer);
                    var msgSpan = document.createElement('span');
                    msgSpan.className = 'hrm-demo-status';
                    msgSpan.textContent = result.message || 'Unlinked';
                    statusContainer.appendChild(msgSpan);
                    statusContainer.appendChild(document.createTextNode(' Not currently linked'));
                }
                var demoInputEl = document.getElementById('autocompletedemo' + idStr + 'hrm');
                if (demoInputEl) {
                    demoInputEl.value = '';
                    if (demoInputEl.style) {
                        demoInputEl.style.display = '';
                    }
                }
                var demoFindEl = document.getElementById('demofind' + idStr + 'hrm');
                if (demoFindEl) {
                    demoFindEl.value = '';
                }
                setPatientActionButtonsEnabled(reportId, false);
                if (Array.isArray(result.providers)) {
                    updateHrmProviderAssignments(reportId, result.providers);
                }
            },
            onError: function (message) {
                var statusContainer = document.getElementById('demostatus' + idStr);
                if (statusContainer) {
                    ensureDemoStatusSpan(statusContainer).textContent = message;
                }
            }
        });
    }

    function carlosHrmAssignProvider(reportId, providerNo) {
        var idStr = String(reportId);
        return postModify('/hospitalReportManager/ModifyAssignProvider', {
            reportId: idStr,
            providerNo: String(providerNo == null ? '' : providerNo)
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('provstatus' + idStr, (result && result.message) || 'Unable to assign provider.');
                    return;
                }
                setStatusText('provstatus' + idStr, result.message || 'Provider assigned.');
                var provInput = document.getElementById('autocompleteprov' + idStr + 'hrm');
                if (provInput) {
                    provInput.value = '';
                }
                if (Array.isArray(result.providers)) {
                    updateHrmProviderAssignments(reportId, result.providers);
                }
                updateUnknownRecipientNotice(reportId, result);
            },
            onError: function (message) {
                setStatusText('provstatus' + idStr, message);
            }
        });
    }

    function removeProvFromHrm(mappingId, reportId) {
        var idStr = String(reportId);
        return postModify('/hospitalReportManager/ModifyRemoveProvider', {
            providerMappingId: String(mappingId)
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('provstatus' + idStr, (result && result.message) || 'Unable to remove provider.');
                    return;
                }
                setStatusText('provstatus' + idStr, result.message || 'Provider removed.');
                if (Array.isArray(result.providers)) {
                    updateHrmProviderAssignments(reportId, result.providers);
                }
                updateUnknownRecipientNotice(reportId, result);
            },
            onError: function (message) {
                setStatusText('provstatus' + idStr, message);
            }
        });
    }

    /** The notice about a recipient CARLOS does not know goes when the server says that nobody is left to find. */
    function updateUnknownRecipientNotice(reportId, result) {
        var notice = document.getElementById('carlos-hrm-unknown-recipient' + String(reportId));
        if (!notice) {
            return;
        }
        notice.hidden = result.unknownRecipients === false;
        // The report must stay in one inbox: without a provider the server refuses to take it off the list.
        notice.querySelector('button').hidden = !Array.isArray(result.providers) || result.providers.length === 0;
    }

    function carlosHrmDismissUnknownRecipient(reportId) {
        var statusId = 'unknownrecipientstatus' + String(reportId);
        return postModify('/hospitalReportManager/ModifyDismissUnknownRecipients', {
            reportId: String(reportId)
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText(statusId, (result && result.message) || 'Unable to update report.');
                    return;
                }
                updateUnknownRecipientNotice(reportId, result);
            },
            onError: function (message) {
                setStatusText(statusId, message);
            }
        });
    }

    function carlosHrmActivateSubClass(reportId, subClassId) {
        var idStr = String(reportId);
        return postModify('/hospitalReportManager/ModifyMakeActiveSubClass', {
            reportId: idStr,
            subClassId: String(subClassId)
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('carlos-hrm-subclass-status' + idStr,
                        (result && result.message) || 'Unable to activate subclass.');
                    return;
                }
                setStatusText('carlos-hrm-subclass-status' + idStr, result.message || 'Subclass updated.');
                if (global.location && typeof global.location.reload === 'function') {
                    global.location.reload();
                }
            },
            onError: function (message) {
                setStatusText('carlos-hrm-subclass-status' + idStr, message);
            }
        });
    }

    function carlosHrmDetachReport(reportId) {
        var idStr = String(reportId);
        return postModify('/hospitalReportManager/ModifyMakeIndependent', {
            reportId: idStr
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('similarstatus' + idStr,
                        (result && result.message) || 'Unable to detach report.');
                    return;
                }
                setStatusText('similarstatus' + idStr, '');
                var notice = document.getElementById('carlos-hrm-similar-notice' + idStr);
                if (notice) {
                    clearChildren(notice);
                    if (notice.style) {
                        notice.style.display = 'none';
                    }
                }
            },
            onError: function (message) {
                setStatusText('similarstatus' + idStr, message);
            }
        });
    }

    function addComment(reportId) {
        var idStr = String(reportId);
        var field = document.getElementById('commentField_' + idStr + '_hrm');
        var commentText = field ? String(field.value || '') : '';

        return postModify('/hospitalReportManager/ModifyAddComment', {
            reportId: idStr,
            comment: commentText
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('commentstatus' + idStr,
                        (result && result.message) || 'Unable to add comment.');
                    return;
                }
                setStatusText('commentstatus' + idStr, result.message || 'Comment added.');
                if (field) {
                    field.value = '';
                }
            },
            onError: function (message) {
                setStatusText('commentstatus' + idStr, message);
            }
        });
    }

    function deleteComment(commentId, reportId) {
        var idStr = String(reportId);
        return postModify('/hospitalReportManager/ModifyDeleteComment', {
            commentId: String(commentId)
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('commentstatus' + idStr,
                        (result && result.message) || 'Unable to delete comment.');
                    return;
                }
                setStatusText('commentstatus' + idStr, result.message || 'Comment deleted.');
                var commentRow = document.getElementById('comment_' + String(commentId));
                if (commentRow && commentRow.parentNode) {
                    commentRow.parentNode.removeChild(commentRow);
                }
            },
            onError: function (message) {
                setStatusText('commentstatus' + idStr, message);
            }
        });
    }

    function setDescription(reportId) {
        var idStr = String(reportId);
        var field = document.getElementById('descriptionField_' + idStr + '_hrm');
        var description = field ? String(field.value || '') : '';
        var rawMax = field && field.getAttribute ? Number(field.getAttribute('data-max-code-points')) : NaN;
        var maxCodePoints = (!isNaN(rawMax) && rawMax > 0) ? rawMax : 255;

        var attempt = (state.descriptionAttempts[idStr] || 0) + 1;
        state.descriptionAttempts[idStr] = attempt;

        if (Array.from(description).length > maxCodePoints) {
            var tooLongMsg = (field && field.getAttribute && field.getAttribute('data-too-long-message'))
                || 'The description is too long.';
            setStatusText('descriptionstatus' + idStr, tooLongMsg);
            return false;
        }

        return postModify('/hospitalReportManager/ModifySetDescription', {
            reportId: idStr,
            description: description
        }, {
            onSuccess: function (result) {
                if (state.descriptionAttempts[idStr] !== attempt) {
                    return;
                }
                setStatusText(
                    'descriptionstatus' + idStr,
                    (result && result.message) || (result && result.success ? 'Description updated.' : 'Unable to update description.')
                );
            },
            onError: function (message) {
                if (state.descriptionAttempts[idStr] !== attempt) {
                    return;
                }
                setStatusText('descriptionstatus' + idStr, message);
            }
        });
    }

    function carlosHrmOpenCategoryPicker(reportId) {
        var idStr = String(reportId);
        var picker = document.getElementById('carlos-hrm-category-picker_' + idStr);
        var display = document.getElementById('showCategory_' + idStr);
        if (picker && picker.style) {
            picker.style.display = '';
        }
        if (display && display.style) {
            display.style.display = 'none';
        }
    }

    function updateCategory(reportId) {
        var idStr = String(reportId);
        var selectEl = document.getElementById('selectedCategory_' + idStr);
        var categoryId = selectEl ? String(selectEl.value || '') : '';
        var selectedText = '';
        if (selectEl && selectEl.options && selectEl.selectedIndex >= 0 && selectEl.options[selectEl.selectedIndex]) {
            selectedText = String(selectEl.options[selectEl.selectedIndex].text || '');
        }

        return postModify('/hospitalReportManager/ModifyUpdateCategory', {
            reportId: idStr,
            categoryId: categoryId
        }, {
            onSuccess: function (result) {
                if (!result || result.success !== true) {
                    setStatusText('categorystatus' + idStr,
                        (result && result.message) || 'Unable to update category.');
                    return;
                }
                setStatusText('categorystatus' + idStr, result.message || 'Category updated.');
                var labelEl = document.getElementById('hrmCategory_' + idStr);
                if (labelEl) {
                    labelEl.textContent = selectedText || 'Uncategorized';
                }
                var picker = document.getElementById('carlos-hrm-category-picker_' + idStr);
                var display = document.getElementById('showCategory_' + idStr);
                if (picker && picker.style) {
                    picker.style.display = 'none';
                }
                if (display && display.style) {
                    display.style.display = '';
                }
            },
            onError: function (message) {
                setStatusText('categorystatus' + idStr, message);
            }
        });
    }

    function carlosHrmPrintReport(hrmReportId) {
        var encoded = encodeURIComponent(String(hrmReportId == null ? '' : hrmReportId));
        var url = getContextPath() + '/hospitalReportManager/PrintHRMReport?segmentId='
            + encoded + '&hrmReportId=' + encoded;
        if (global.location) {
            global.location.href = url;
        }
        return url;
    }

    function carlosHrmInitPatientSearch(docId) {
        var idStr = String(docId);
        if (typeof global.jQuery !== 'function') {
            return;
        }
        var $input = global.jQuery('#autocompletedemo' + idStr + 'hrm');
        if (!$input || !$input.length || typeof $input.autocomplete !== 'function') {
            return;
        }
        var activeOnlyEl = document.getElementById('activeOnly' + idStr + 'hrm');
        var activeOnly = !activeOnlyEl || Boolean(activeOnlyEl.checked);
        var url = getContextPath() + '/demographic/SearchDemographic';

        $input.autocomplete({
            minLength: 2,
            source: function (request, response) {
                global.jQuery.ajax({
                    url: url,
                    type: 'POST',
                    data: {
                        query: request.term,
                        activeOnly: String(activeOnly)
                    },
                    dataType: 'json',
                    success: function (data) {
                        var results = (data && data.results) || [];
                        response(results.map(function (item) {
                            var name = item.formattedName || '';
                            var dob = item.fomattedDob || item.formattedDob || '';
                            var demoNo = item.demographicNo || '';
                            var label = dob ? (name + ' (' + dob + ')') : name;
                            return {
                                label: label,
                                value: label,
                                demographicNo: String(demoNo)
                            };
                        }));
                    },
                    error: function () {
                        response([]);
                    }
                });
            },
            select: function (event, ui) {
                if (event && typeof event.preventDefault === 'function') {
                    event.preventDefault();
                }
                if (!ui || !ui.item) {
                    return false;
                }
                var demoFindEl = document.getElementById('demofind' + idStr + 'hrm');
                if (demoFindEl) {
                    demoFindEl.value = ui.item.demographicNo || '';
                }
                $input.val(ui.item.label || '');
                carlosHrmLinkPatient(docId);
                return false;
            }
        });
    }

    function carlosHrmOpenPatientPopup(reportId, fallbackDemoNo, urlPrefix, windowName, height, width) {
        var idStr = String(reportId);
        var demoFindEl = document.getElementById('demofind' + idStr + 'hrm');
        var demoNo = '';
        if (demoFindEl) {
            demoNo = String(demoFindEl.value == null ? '' : demoFindEl.value).trim();
            if (!demoNo || demoNo === '-1' || demoNo === 'null') {
                return false;
            }
        } else {
            demoNo = String(fallbackDemoNo == null ? '' : fallbackDemoNo).trim();
            if (!demoNo || demoNo === '-1' || demoNo === 'null') {
                return false;
            }
        }
        var targetUrl = String(urlPrefix || '') + encodeURIComponent(demoNo);
        if (typeof global.popup2 === 'function') {
            global.popup2(height || 700, width || 1000, 0, 0, targetUrl, windowName || 'hrmPatientAction');
        } else if (typeof global.open === 'function') {
            global.open(targetUrl, windowName || 'hrmPatientAction',
                'height=' + (height || 700) + ',width=' + (width || 1000) + ',scrollbars=yes,resizable=yes');
        }
        return false;
    }

    function carlosHrmOpenVersionPopup(url) {
        var popup = typeof global.open === 'function'
            ? global.open(String(url || ''), 'hrmVersionWindow',
                'height=750,width=1050,scrollbars=yes,resizable=yes')
            : null;
        if (popup) {
            try {
                if (popup.opener == null) {
                    popup.opener = global;
                }
                if (typeof popup.focus === 'function') {
                    popup.focus();
                }
            } catch (ignored) {
                // Ignore popup focus restrictions.
            }
        }
        return false;
    }

    function initHrmReportCard(root) {
        if (!root || typeof root.getAttribute !== 'function') {
            return;
        }
        var reportId = root.getAttribute('data-report-id') || '';
        if (!reportId) {
            return;
        }
        var ctxAttr = root.getAttribute('data-context-path');
        if (ctxAttr !== null && ctxAttr !== ''
            && typeof global.contextpath !== 'string' && typeof global.ctx !== 'string') {
            state.contextPath = ctxAttr;
        }
        var resolvedCtx = getContextPath();
        var isInline = root.getAttribute('data-inbox-inline') === 'true';
        if (typeof global.fetchCsrfToken === 'function' && !isInline) {
            global.fetchCsrfToken(resolvedCtx).catch(function () {
                // Handled inside csrfTokenFetch.js.
            });
        }
        carlosHrmInitPatientSearch(reportId);
        if (typeof global.initProviderAutocomplete === 'function') {
            global.initProviderAutocomplete(
                '#autocompleteprov' + reportId + 'hrm',
                resolvedCtx,
                function (providerNo) {
                    carlosHrmAssignProvider(reportId, providerNo);
                }
            );
        }
    }

    function registerWithCarlosPage() {
        if (state.carlosPageRegistered) {
            return;
        }
        if (!global.carlosPage || typeof global.carlosPage.start !== 'function'
            || typeof global.carlosPage.on !== 'function') {
            return;
        }
        state.carlosPageRegistered = true;
        global.carlosPage.start('hrm.report', initHrmReportCard);
        global.carlosPage.on('click', {
            'hrm.print': function (control, event) {
                event.preventDefault();
                carlosHrmPrintReport(control.getAttribute('data-report-id') || '');
            },
            'hrm.openPatientPopup': function (control, event) {
                event.preventDefault();
                carlosHrmOpenPatientPopup(
                    control.getAttribute('data-report-id') || '',
                    control.getAttribute('data-demographic-no') || '',
                    control.getAttribute('data-url-prefix') || '',
                    control.getAttribute('data-window-name') || '',
                    Number(control.getAttribute('data-window-height')) || 700,
                    Number(control.getAttribute('data-window-width')) || 1000
                );
            },
            'hrm.dismissUnknownRecipient': function (control, event) {
                event.preventDefault();
                carlosHrmDismissUnknownRecipient(control.getAttribute('data-report-id') || '');
            },
            'hrm.fileWithOtherVersion': function (control, event) {
                event.preventDefault();
                carlosHrmFileWithOtherVersion(control.getAttribute('data-report-id') || '', control);
            },
            'hrm.detachReport': function (control, event) {
                event.preventDefault();
                carlosHrmDetachReport(control.getAttribute('data-report-id') || '');
            },
            'hrm.openVersionPopup': function (control, event) {
                if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                    return;
                }
                event.preventDefault();
                carlosHrmOpenVersionPopup(control.href || '');
            },
            'hrm.setDescription': function (control, event) {
                event.preventDefault();
                setDescription(control.getAttribute('data-report-id') || '');
            },
            'hrm.deleteComment': function (control, event) {
                event.preventDefault();
                deleteComment(control.getAttribute('data-comment-id') || '', control.getAttribute('data-report-id') || '');
            },
            'hrm.addComment': function (control, event) {
                event.preventDefault();
                addComment(control.getAttribute('data-report-id') || '');
            },
            'hrm.activateSubClass': function (control, event) {
                event.preventDefault();
                carlosHrmActivateSubClass(control.getAttribute('data-report-id') || '', control.getAttribute('data-subclass-id') || '');
            },
            'hrm.unlinkPatient': function (control, event) {
                event.preventDefault();
                carlosHrmUnlinkPatient(control.getAttribute('data-report-id') || '');
            },
            'hrm.initPatientSearch': function (control) {
                carlosHrmInitPatientSearch(control.getAttribute('data-report-id') || '');
            },
            'hrm.removeProvider': function (control, event) {
                event.preventDefault();
                removeProvFromHrm(control.getAttribute('data-mapping-id') || '', control.getAttribute('data-report-id') || '');
            },
            'hrm.openCategoryPicker': function (control, event) {
                event.preventDefault();
                carlosHrmOpenCategoryPicker(control.getAttribute('data-report-id') || '');
            },
            'hrm.signOff': function (control, event) {
                event.preventDefault();
                doSignOff(control.getAttribute('data-report-id') || '', control.getAttribute('data-sign') === 'true');
            }
        });
        global.carlosPage.on('change', {
            'hrm.updateCategory': function (control) {
                updateCategory(control.getAttribute('data-report-id') || '');
            }
        });
    }

    registerWithCarlosPage();
    if (!state.carlosPageRegistered && typeof document !== 'undefined'
        && typeof document.addEventListener === 'function') {
        document.addEventListener('DOMContentLoaded', registerWithCarlosPage);
    }

    global.doSignOff = doSignOff;
    global.removeProvFromHrm = removeProvFromHrm;
    global.addComment = addComment;
    global.deleteComment = deleteComment;
    global.setDescription = setDescription;
    global.updateCategory = updateCategory;
    global.updateHrmProviderAssignments = updateHrmProviderAssignments;

    global.carlosHrmLinkPatient = carlosHrmLinkPatient;
    global.carlosHrmFileWithOtherVersion = carlosHrmFileWithOtherVersion;
    global.carlosHrmUnlinkPatient = carlosHrmUnlinkPatient;
    global.carlosHrmAssignProvider = carlosHrmAssignProvider;
    global.carlosHrmDismissUnknownRecipient = carlosHrmDismissUnknownRecipient;
    global.carlosHrmActivateSubClass = carlosHrmActivateSubClass;
    global.carlosHrmDetachReport = carlosHrmDetachReport;
    global.carlosHrmPrintReport = carlosHrmPrintReport;
    global.carlosHrmOpenCategoryPicker = carlosHrmOpenCategoryPicker;
    global.carlosHrmInitPatientSearch = carlosHrmInitPatientSearch;
    global.carlosHrmOpenPatientPopup = carlosHrmOpenPatientPopup;
    global.carlosHrmOpenVersionPopup = carlosHrmOpenVersionPopup;
})(typeof window !== 'undefined' ? window : globalThis);
