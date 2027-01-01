/*
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/mailbox/index.jsp,
 * upload.jsp, sent.jsp, and download.jsp.
 */
(function () {
    'use strict';

    function showSpin(locked) {
        document.dispatchEvent(new CustomEvent('mcedt:show-spin', {detail: {locked}}));
    }

    function hideSpin() {
        document.dispatchEvent(new CustomEvent('mcedt:hide-spin'));
    }

    function rootOf(control) {
        return control?.closest('[data-start="mcedt.mailbox"]') ?? document.querySelector('[data-start="mcedt.mailbox"]');
    }

    function post(control, addressKey, fields) {
        const root = rootOf(control);
        if (!root) {
            return;
        }
        // carlosPostForm attaches the CSRF token, which CSRFGuard cannot inject into a runtime-built
        // form in time. Without it the POST would only be refused (403), so say so (#4130).
        if (typeof window.carlosPostForm !== 'function') {
            window.alert(root.dataset.loadErrorMessage);
            return;
        }
        showSpin(true);
        window.carlosPostForm(root.dataset[addressKey], fields).catch(hideSpin);
    }

    // The Ministry takes at most five files at a time.
    function applyLimit() {
        const boxes = document.querySelectorAll('input[type="checkbox"]');
        let picked = 0;
        boxes.forEach((box) => {
            if (box.checked) {
                picked += 1;
            }
        });
        boxes.forEach((box) => {
            if (!box.checked) {
                box.disabled = picked >= 5;
            }
        });
        document.querySelectorAll('button.needsFile').forEach((button) => {
            button.disabled = picked === 0;
        });
    }

    carlosPage.start('mcedt.mailbox', () => {
        applyLimit();
    });

    carlosPage.on('click', {
        'mcedt.mailbox.spin': () => {
            showSpin(true);
        },
        'mcedt.mailbox.openSent': (link, event) => {
            event.preventDefault();
            const root = rootOf(link);
            post(link, 'sentListAddress', {
                serviceId: root ? root.dataset.defaultServiceId : '',
                status: 'UPLOADED'
            });
        },
        'mcedt.mailbox.openDownload': (link, event) => {
            event.preventDefault();
            const root = rootOf(link);
            post(link, 'downloadListAddress', {
                serviceId: root ? root.dataset.defaultServiceId : ''
            });
        },
        'mcedt.mailbox.downloadAll': (button) => {
            post(button, 'autoDownloadAddress', {});
        },
        'mcedt.mailbox.uploadAll': (button) => {
            post(button, 'autoUploadAddress', {});
        },
        'mcedt.mailbox.navigate': (button) => {
            window.location.href = button.dataset.href;
        },
        'mcedt.mailbox.applyLimit': () => {
            applyLimit();
        },
        'mcedt.mailbox.unselectAll': () => {
            document.querySelectorAll('input[type="checkbox"]').forEach((box) => {
                box.checked = false;
            });
            applyLimit();
        },
        'mcedt.mailbox.confirmDelete': (button, event) => {
            if (!window.confirm(button.dataset.confirm)) {
                event.preventDefault();
            }
        },
        'mcedt.mailbox.closeInfo': (_control, event) => {
            if (event) {
                event.preventDefault();
            }
            const overlay = document.getElementById('overlay');
            const dialog = document.getElementById('dialog');
            if (overlay) {
                overlay.hidden = true;
            }
            if (dialog) {
                dialog.hidden = true;
            }
        }
    });

    carlosPage.on('keydown', {
        'mcedt.mailbox.blockEnter': (_control, event) => {
            if (event.key === 'Enter'
                    && event.target.tagName === 'INPUT'
                    && !['submit', 'button', 'image', 'reset', 'file'].includes(event.target.type)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('submit', {
        'mcedt.mailbox.spin': () => {
            showSpin(true);
        },
        'mcedt.mailbox.prepareUpload': () => {
            const names = [];
            const types = [];
            document.querySelectorAll('input.fileNames:checked').forEach((box) => {
                names.push(box.value);
                const select = box.closest('tr')?.querySelector('select.fileTypes');
                types.push(select ? select.value : '');
            });
            const fileNameInput = document.getElementById('fileName');
            const resourceTypeInput = document.getElementById('resourceType');
            if (fileNameInput) {
                fileNameInput.value = names.join(',');
            }
            if (resourceTypeInput) {
                resourceTypeInput.value = types.join(',');
            }
            showSpin(true);
        }
    });
}());
