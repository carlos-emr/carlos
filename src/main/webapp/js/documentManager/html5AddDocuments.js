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
 * Modifications by CARLOS Contributors, 2026: externalized from html5AddDocuments.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let wrap = null;

    function refreshUploadUrl(root) {
        if (!wrap || !root) {
            return;
        }
        const queueSelect = root.querySelector('#queueDrop');
        const providerSelect = root.querySelector('#providerDrop');
        const queue = queueSelect ? queueSelect.value : '';
        const provider = providerSelect ? providerSelect.value : '';
        wrap.url = root.dataset.uploadUrl
            + '?providers=' + encodeURIComponent(provider)
            + '&queue=' + encodeURIComponent(queue);
    }

    function uploadWarning(file, message) {
        const name = (file && (file.fileName || file.name)) || 'file';
        return 'WARNING: Unable to upload ' + name + (message ? '(' + message + ')' : '');
    }

    function setButtonsDisabled(submit, input, disabled) {
        if (submit) {
            submit.disabled = disabled;
        }
        if (input) {
            input.disabled = disabled;
        }
    }

    function initUploader(root) {
        if (typeof window.noswfupload === 'undefined') {
            return;
        }
        const submit = root.querySelector('#noswfuploadSubmit');
        const form = root.querySelector('#noswfupload_form');
        const input = form ? form.querySelector('input[type="file"]') : null;
        if (!submit || !form || !input) {
            return;
        }
        const parent = form.parentNode;
        const queueSelect = root.querySelector('#queueDrop');
        const providerSelect = root.querySelector('#providerDrop');
        const initialQueue = queueSelect ? queueSelect.value : root.dataset.queueId || '1';
        const initialProvider = providerSelect ? providerSelect.value : root.dataset.providerNo || '0';
        const url = root.dataset.uploadUrl
            + '?providers=' + encodeURIComponent(initialProvider)
            + '&queue=' + encodeURIComponent(initialQueue);

        const queueInput = document.createElement('input');
        queueInput.type = 'hidden';
        queueInput.name = 'queue';
        queueInput.value = initialQueue;
        form.appendChild(queueInput);

        const providerInput = document.createElement('input');
        providerInput.type = 'hidden';
        providerInput.name = 'providers';
        providerInput.value = initialProvider;
        form.appendChild(providerInput);

        parent.appendChild(input);
        parent.appendChild(submit);

        wrap = window.noswfupload.wrap(input, 50 * 1024 * 1024);
        wrap.url = url;
        wrap.fileType = 'PDF (*.pdf, *.PDF)';
        root.dataset.uploadReady = 'true';

        window.noswfupload.event.add(submit, 'click', function (e) {
            setButtonsDisabled(submit, input, true);
            if (!wrap.url) {
                refreshUploadUrl(root);
            }
            if (wrap.files.length) {
                wrap.upload(wrap.files);
            } else {
                window.noswfupload.text(wrap.dom.info, 'No files selected');
                setButtonsDisabled(submit, input, false);
            }
            return window.noswfupload.event.stop(e);
        });

        wrap.onloadstart = function () {
            this.show(0);
            window.noswfupload.text(this.dom.info, 'Preparing for upload ... ');
        };

        wrap.onprogress = function (rpe) {
            this.show((this.sent + rpe.loaded) * 100 / this.total, rpe.loaded * 100 / rpe.total);
            window.noswfupload.text(this.dom.info, 'Uploading: ' + this.file.fileName);
            if (this.file.fileSize !== -1) {
                if (rpe.simulation) {
                    window.noswfupload.text(this.dom.info,
                        'Uploading: ' + this.file.fileName,
                        'Total Sent: ' + window.noswfupload.size(this.sent + rpe.loaded)
                            + ' of ' + window.noswfupload.size(this.total));
                } else {
                    window.noswfupload.text(this.dom.info,
                        'Uploading: ' + this.file.fileName,
                        'Sent: ' + window.noswfupload.size(rpe.loaded)
                            + ' of ' + window.noswfupload.size(rpe.total),
                        'Total Sent: ' + window.noswfupload.size(this.sent + rpe.loaded)
                            + ' of ' + window.noswfupload.size(this.total));
                }
            } else {
                window.noswfupload.text(this.dom.info,
                    'Uploading: ' + this.file.fileName,
                    'Sent: ' + (this.sent / 100) + ' out of ' + (this.total / 100));
            }
        };

        wrap.onerror = function (msg) {
            // Inform the user while the remaining files in the batch continue uploading.
            window.noswfupload.text(this.dom.info, uploadWarning(this.file, msg));
        };

        wrap.onload = function () {
            const self = this;
            const failed = this.failed || [];
            const failedFiles = failed.map(function (failure) {
                return failure.file;
            });
            const warnings = failed.map(function (failure) {
                return uploadWarning(failure.file, failure.message);
            });
            if (!warnings.length) {
                window.noswfupload.text(this.dom.info, 'Upload complete');
            }
            setTimeout(function () {
                self.files.filter(function (file) {
                    return failedFiles.indexOf(file) === -1;
                }).forEach(function (file) {
                    file.remove();
                });
                self.hide();
                window.noswfupload.text.apply(null, [self.dom.info].concat(warnings.length ? warnings : ''));
                submit.removeAttribute('disabled');
                if (input) {
                    input.disabled = false;
                }
            }, 1000);
        };
    }

    function updateHiddenField(select, targetId) {
        const root = select.closest('[data-start="documentManager.html5AddDocuments"]');
        const target = document.getElementById(targetId);
        if (target) {
            target.value = select.value;
        }
        const form = document.getElementById('noswfupload_form');
        if (form) {
            const hidden = form.querySelector('input[name="' + (targetId === 'queue' ? 'queue' : 'providers') + '"]');
            if (hidden) {
                hidden.value = select.value;
            }
        }
        refreshUploadUrl(root);
    }

    window.carlosPage.start('documentManager.html5AddDocuments', initUploader);
    window.carlosPage.on('change', {
        'documentManager.html5AddDocuments.queue': (select) => updateHiddenField(select, 'queue'),
        'documentManager.html5AddDocuments.provider': (select) => updateHiddenField(select, 'provider')
    });
}());
