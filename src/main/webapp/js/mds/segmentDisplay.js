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
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Derived from WEB-INF/jsp/oscarMDS/SegmentDisplay.jsp.
 */
(function () {
    'use strict';

    let commentPrompt = '';

    function popupStart(height, width, url, windowName) {
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        window.open(url, windowName, props);
    }

    carlosPage.start('mds.segmentDisplay', (root) => {
        commentPrompt = root.dataset.commentPrompt || '';
        const contextPath = root.dataset.contextPath || '';
        const segmentId = root.dataset.segmentId || '';
        if (typeof BroadcastChannel !== 'undefined' && segmentId) {
            try {
                const matchChannel = new BroadcastChannel('lab-patient-match-' + contextPath);
                matchChannel.onmessage = (event) => {
                    const match = event.data;
                    if (match && match.type === 'patient-matched' && match.labType === 'MDS'
                            && match.labNo === segmentId) {
                        matchChannel.close();
                        window.location.reload();
                    }
                };
            } catch (_ignored) {
                console.warn('Live lab refresh notifications are unavailable; reload the lab view after matching.');
            }
        }
    });

    carlosPage.on('click', {
        'mds.segmentDisplay.acknowledge': (button, event) => {
            const comment = window.prompt(commentPrompt, '');
            if (comment === null) {
                event.preventDefault();
                return;
            }
            const form = button.form || document.forms.acknowledgeForm;
            if (form && form.elements.comment) {
                form.elements.comment.value = comment;
            }
        },
        'mds.segmentDisplay.popup': (button) => {
            popupStart(
                Number(button.dataset.height) || 600,
                Number(button.dataset.width) || 800,
                button.dataset.url || '',
                button.dataset.window || 'helpwindow'
            );
        },
        'mds.segmentDisplay.popupUrl': (button) => {
            const height = Number(button.dataset.height) || 600;
            const width = Number(button.dataset.width) || 800;
            const url = button.dataset.url || '';
            const name = button.dataset.window || 'helpwindow';
            if (typeof window.popup === 'function') {
                window.popup(height, width, url, name);
            } else {
                popupStart(height, width, url, name);
            }
        }
    });
}());
