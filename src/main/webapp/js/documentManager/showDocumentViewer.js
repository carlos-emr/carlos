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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026: externalized from showDocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function setupProviderAutoCompletion(docId, contextPath) {
        const inputEl = document.getElementById('autocompleteprov' + docId);
        const dropdownEl = document.getElementById('autocomplete_choicesprov' + docId);
        if (!inputEl || !dropdownEl) {
            return;
        }
        inputEl.setAttribute('autocomplete', 'off');
        const baseUrl = contextPath + '/provider/SearchProviderForLab';
        let abortCtrl = null;

        inputEl.addEventListener('input', function () {
            const term = inputEl.value.trim();
            if (term.length < 2) {
                dropdownEl.replaceChildren();
                dropdownEl.style.display = 'none';
                return;
            }
            if (abortCtrl) {
                abortCtrl.abort();
            }
            abortCtrl = new AbortController();
            fetch(baseUrl + '?term=' + encodeURIComponent(term), { signal: abortCtrl.signal })
                .then(function (r) { return r.json(); })
                .then(function (items) {
                    dropdownEl.replaceChildren();
                    if (!items || items.length === 0) {
                        dropdownEl.style.display = 'none';
                        return;
                    }
                    items.forEach(function (item) {
                        const div = document.createElement('div');
                        div.className = 'ac-item';
                        div.textContent = item.label;
                        div.addEventListener('mousedown', function (e) {
                            e.preventDefault();
                            inputEl.value = '';
                            document.getElementById('provfind' + docId).value = item.value;
                            if (typeof window.addDocToList === 'function') {
                                window.addDocToList(item.value, item.label, docId);
                            }
                            dropdownEl.replaceChildren();
                            dropdownEl.style.display = 'none';
                        });
                        dropdownEl.appendChild(div);
                    });
                    dropdownEl.style.display = 'block';
                })
                .catch(function () {});
        });

        inputEl.addEventListener('blur', function () {
            setTimeout(function () {
                dropdownEl.replaceChildren();
                dropdownEl.style.display = 'none';
            }, 200);
        });
    }

    function notifyInboxhubAfterDocMacro(formEl, clearedCount) {
        const elements = (formEl && formEl.elements) ? formEl.elements : null;
        const segmentId = (elements && elements.segmentID) ? elements.segmentID.value : '';
        const labType = (elements && elements.labType) ? elements.labType.value : 'DOC';
        try {
            const bc = new BroadcastChannel('inboxhub-refresh');
            bc.postMessage({
                action: 'refresh',
                segmentID: segmentId,
                labType: labType,
                clearedCount: clearedCount
            });
            bc.close();
        } catch {
            // BroadcastChannel unsupported; clinician refreshes manually.
        }
    }

    function runDocMacroInternal(contextPath, name, formid, closeOnSuccess, demographicNo) {
        const url = contextPath + '/oscarMDS/RunMacro?name=' + encodeURIComponent(name)
            + (demographicNo.length > 0 ? '&demographicNo=' + encodeURIComponent(demographicNo) : '');
        const formEl = document.getElementById(formid);
        const params = new URLSearchParams(new FormData(formEl));
        window.carlosEnsureCsrfParam(params, contextPath).then(function () {
            return fetch(url, {
                method: 'POST',
                headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                body: params.toString()
            });
        })
            .then(function (response) {
                if (!response.ok) {
                    console.error('Macro execution failed: ' + response.status + ' ' + response.statusText);
                    window.alert('Macro execution failed. Please try again.');
                    return null;
                }
                return response.json();
            })
            .then(function (json) {
                if (!json) {
                    return;
                }
                if (!json.success) {
                    window.alert(json.error ? json.error : 'Macro execution failed. Please try again.');
                    return;
                }
                if (json.acknowledged) {
                    notifyInboxhubAfterDocMacro(formEl, json.clearedCount);
                }
                if (closeOnSuccess) {
                    window.close();
                }
            })
            .catch(function (err) {
                console.error('Error executing macro:', err);
                window.alert('Macro execution failed. Please try again.');
            });
    }

    function runDocMacro(contextPath, name, formid, closeOnSuccess) {
        const url = contextPath + '/documentManager/InboxManageDocumentPatient';
        const macroDocId = String(formid).replace(/^acknowledgeForm_/, '');
        const params = new URLSearchParams({ docId: macroDocId });
        window.carlosEnsureCsrfParam(params, contextPath).then(function () {
            return fetch(url, {
                method: 'POST',
                headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                body: params.toString()
            });
        })
            .then(function (response) { return response.json(); })
            .then(function (json) {
                if (json !== null) {
                    const demoid = json.isLinkedToDemographic ? json.demoId : '';
                    runDocMacroInternal(contextPath, name, formid, closeOnSuccess, demoid);
                }
            })
            .catch(function (error) {
                console.error('Failed to run macro:', error);
                window.alert('An error occurred while running the macro. Please refresh and try again.');
            });
    }

    function openSplit(contextPath, docId, inQueue, demoName) {
        const loc = contextPath + '/oscarMDS/ViewSplit?document=' + encodeURIComponent(docId)
            + '&queueID=' + encodeURIComponent(inQueue || '')
            + '&demoName=' + encodeURIComponent(demoName || '');
        if (typeof window.popupStart === 'function') {
            window.popupStart(1400, 1400, loc, 'Splitter');
        }
    }

    function rootSettings(element) {
        const root = element.closest('[data-start="documentManager.showDocument"]');
        return root ? JSON.parse(root.dataset.settings || '{}') : {};
    }

    window.carlosPage.start('documentManager.showDocument', function (root) {
        const settings = JSON.parse(root.dataset.settings || '{}');
        const contextPath = settings.contextPath || '';
        const docId = settings.docId || '';
        window._in_window = Boolean(settings.inWindow);
        window.contextpath = contextPath;
        window.ctx = contextPath;

        if (settings.inWindow) {
            window.removeLink = function (docTypeStr, id, providerNo, e) {
                return window.CarlosDocumentMetadata.unlink(docTypeStr, id, providerNo, e);
            };
        }

        const displayDocAsEl = document.getElementById('displayDocumentAs_' + docId);
        if (displayDocAsEl && displayDocAsEl.value === 'PDF' && typeof window.showPDF === 'function') {
            window.showPDF(docId, contextPath);
        }
        if (typeof window.setupDemoAutoCompletion === 'function') {
            window.setupDemoAutoCompletion(docId, contextPath);
        }
        setupProviderAutoCompletion(docId, contextPath);
        if (typeof window.setupDocDescriptionTypeahead === 'function') {
            window.setupDocDescriptionTypeahead(docId);
        }
        if (typeof window.fetchCsrfToken === 'function') {
            window.fetchCsrfToken(contextPath);
        }
    });

    window.carlosPage.on('submit', {
        'documentManager.showDocument.acknowledge': (form, event) => {
            event.preventDefault();
            const settings = rootSettings(form);
            if (settings.skipComment) {
                if (typeof window.updateStatus === 'function') {
                    window.updateStatus(form.id, Boolean(settings.inQueueFlag));
                }
            } else if (typeof window.getDocComment === 'function') {
                window.getDocComment(settings.docId, settings.providerNo, Boolean(settings.inQueueFlag));
            }
        },
        'documentManager.showDocument.save': (form, event) => {
            event.preventDefault();
            if (typeof window.updateDocument === 'function') {
                window.updateDocument(form.id);
            }
        }
    });

    window.carlosPage.on('click', {
        'documentManager.showDocument.macro': (button) => {
            const settings = rootSettings(button);
            runDocMacro(
                settings.contextPath || '',
                button.dataset.macroName || '',
                'acknowledgeForm_' + (button.dataset.docId || ''),
                button.dataset.closeOnSuccess === 'true');
        },
        'documentManager.showDocument.comment': (button) => {
            if (typeof window.addDocComment === 'function') {
                window.addDocComment(button.dataset.docId, button.dataset.providerNo);
            }
        },
        'documentManager.showDocument.forward': (button) => {
            if (typeof window.ForwardSelectedRows === 'function') {
                window.ForwardSelectedRows(button.dataset.docId + ':DOC', null, null);
            }
        },
        'documentManager.showDocument.file': (button) => {
            if (typeof window.fileDoc === 'function') {
                window.fileDoc(button.dataset.docId);
            }
        },
        'documentManager.showDocument.popup': (button) => {
            if (typeof window.popup === 'function') {
                window.popup(
                    Number(button.dataset.height || 700),
                    Number(button.dataset.width || 960),
                    button.dataset.url || '',
                    button.dataset.windowName || 'document_popup');
            }
        },
        'documentManager.showDocument.popupPatient': (button) => {
            if (typeof window.popupPatient === 'function') {
                window.popupPatient(
                    Number(button.dataset.height || 710),
                    Number(button.dataset.width || 1024),
                    button.dataset.url || '',
                    button.dataset.windowName || 'patient_popup',
                    button.dataset.docId || '');
            }
        },
        'documentManager.showDocument.popupPatientTickler': (button) => {
            if (typeof window.popupPatientTickler === 'function') {
                window.popupPatientTickler(
                    Number(button.dataset.height || 710),
                    Number(button.dataset.width || 1024),
                    button.dataset.url || '',
                    button.dataset.windowName || 'Tickler',
                    button.dataset.docId || '');
            }
        },
        'documentManager.showDocument.refile': (button) => {
            if (typeof window.refileDoc === 'function') {
                window.refileDoc(button.dataset.docId);
            }
        },
        'documentManager.showDocument.firstPage': (button) => {
            if (typeof window.firstPage === 'function') {
                window.firstPage(button.dataset.docId, rootSettings(button).contextPath || '');
            }
        },
        'documentManager.showDocument.prevPage': (button) => {
            if (typeof window.prevPage === 'function') {
                window.prevPage(button.dataset.docId, rootSettings(button).contextPath || '');
            }
        },
        'documentManager.showDocument.nextPage': (button) => {
            if (typeof window.nextPage === 'function') {
                window.nextPage(button.dataset.docId, rootSettings(button).contextPath || '');
            }
        },
        'documentManager.showDocument.lastPage': (button) => {
            if (typeof window.lastPage === 'function') {
                window.lastPage(button.dataset.docId, rootSettings(button).contextPath || '');
            }
        },
        'documentManager.showDocument.split': (button) => {
            const settings = rootSettings(button);
            openSplit(settings.contextPath || '', button.dataset.docId || '', settings.inQueue || '', button.dataset.demoName || '');
        },
        'documentManager.showDocument.rotate180': (button) => {
            if (typeof window.rotate180 === 'function') {
                window.rotate180(button.dataset.docId);
            }
        },
        'documentManager.showDocument.rotate90': (button) => {
            if (typeof window.rotate90 === 'function') {
                window.rotate90(button.dataset.docId);
            }
        },
        'documentManager.showDocument.removeFirstPage': (button) => {
            if (typeof window.removeFirstPage === 'function') {
                window.removeFirstPage(button.dataset.docId);
            }
        },
        'documentManager.showDocument.sendMrp': (checkbox) => {
            if (typeof window.sendMRP === 'function') {
                window.sendMRP(checkbox);
            }
        },
        'documentManager.showDocument.saveNext': (button) => {
            if (typeof window.saveNext === 'function') {
                window.saveNext(button.dataset.docId);
            }
        },
        'documentManager.showDocument.removeLink': (button, event) => {
            event.preventDefault();
            if (typeof window.removeLink === 'function') {
                window.removeLink('DOC', button.dataset.docId || '', button.dataset.providerNo || '', button);
            }
        }
    });

    window.carlosPage.on('change', {
        'documentManager.showDocument.queueList': (select) => {
            if (typeof window.handleQueueListChange === 'function') {
                window.handleQueueListChange(select, document.getElementById('refileDoc_' + select.dataset.docId));
            }
        }
    });

    window.carlosPage.on('focus', {
        'documentManager.showDocument.rememberDesc': (input) => {
            input.select();
            input.setAttribute('data-original-value', input.value);
        }
    });

    window.carlosPage.on('blur', {
        'documentManager.showDocument.restoreDesc': (input) => {
            if (input.value.trim() === '') {
                input.value = input.getAttribute('data-original-value') || '';
            }
        }
    });

    window.carlosPage.on('mouseover', {
        'documentManager.showDocument.renderCalendar': (el) => {
            if (typeof window.Calendar !== 'undefined') {
                window.Calendar.setup({
                    inputField: el.dataset.inputId,
                    ifFormat: '%Y-%m-%d',
                    showsTime: false,
                    button: el.id
                });
            }
        }
    });
}());
