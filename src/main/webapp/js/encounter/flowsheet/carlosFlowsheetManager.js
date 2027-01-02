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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: extracted from FlowsheetManager.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function createRemoveIcon() {
        const ns = 'http://www.w3.org/2000/svg';
        const svg = document.createElementNS(ns, 'svg');
        svg.setAttribute('width', '14');
        svg.setAttribute('height', '14');
        svg.setAttribute('viewBox', '0 0 16 16');
        svg.setAttribute('fill', 'currentColor');
        svg.setAttribute('aria-hidden', 'true');
        svg.style.color = '#dc3545';
        svg.style.verticalAlign = 'middle';
        const path = document.createElementNS(ns, 'path');
        path.setAttribute('d', 'M4.646 4.646a.5.5 0 0 1 .708 0L8 7.293l2.646-2.647a.5.5 0 0 1 .708.708L8.707 8l2.647 2.646a.5.5 0 0 1-.708.708L8 8.707l-2.646 2.647a.5.5 0 0 1-.708-.708L7.293 8 4.646 5.354a.5.5 0 0 1 0-.708z');
        svg.appendChild(path);
        return svg;
    }

    function triggerCell(labels) {
        const cell = jQuery('<td>');
        for (const [index, label] of (labels || []).entries()) {
            if (index > 0) cell.append(document.createElement('br'));
            cell.append(document.createTextNode(label));
        }
        return cell;
    }

    function listSystemFlowsheets() {
        jQuery.getJSON(settings.listSystemUrl, {},
            function (xml) {
                var tbody = jQuery('#systemFsTable tbody');
                tbody.empty();
                var arr = [];
                if (Array.isArray(xml && xml.results)) {
                    arr = xml.results;
                } else if (xml && xml.results) {
                    arr = [xml.results];
                }

                for (var i = 0; i < arr.length; i++) {
                    var fs = arr[i];
                    if (!fs) {
                        continue;
                    }
                    var $tr = jQuery('<tr>');
                    $tr.append(jQuery('<td>'));
                    $tr.append(jQuery('<td>').text(fs.displayName != null ? fs.displayName : ''));
                    $tr.append(jQuery('<td>').text(fs.name != null ? fs.name : ''));
                    $tr.append(triggerCell(fs.triggers));
                    tbody.append($tr);
                }
            });
    }

    function listFlowsheets1() {
        listFlowsheets('clinic');
        listFlowsheets('provider');
        listFlowsheets('patient');
    }

    function listFlowsheets(scope) {
        jQuery.getJSON(settings.listUrl + '?scope=' + encodeURIComponent(scope), {},
            function (xml) {
                var tbody = jQuery('#' + scope + 'Table tbody');
                tbody.empty();
                var arr = [];
                if (Array.isArray(xml && xml.results)) {
                    arr = xml.results;
                } else if (xml && xml.results) {
                    arr = [xml.results];
                }

                for (var i = 0; i < arr.length; i++) {
                    var fs = arr[i];
                    if (!fs) {
                        continue;
                    }
                    var $tr = jQuery('<tr>');
                    var $deleteLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            title: 'Remove',
                            'aria-label': 'Remove',
                            'data-on-click': 'encounter.flowsheetManager.remove',
                            'data-flowsheet-id': fs.id != null ? String(fs.id) : ''
                        })
                        .append(createRemoveIcon());
                    $tr.append(jQuery('<td>').append($deleteLink));

                    var $editLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            'data-on-click': 'encounter.flowsheetManager.edit',
                            'data-flowsheet-id': fs.id != null ? String(fs.id) : ''
                        })
                        .text(fs.displayName != null ? fs.displayName : '');
                    $tr.append(jQuery('<td>').append(jQuery('<u>').append($editLink)));
                    $tr.append(jQuery('<td>').text(fs.template != null ? fs.template : ''));
                    $tr.append(triggerCell(fs.triggers));
                    $tr.append(jQuery('<td>').text(fs.dateCreated != null ? fs.dateCreated : ''));
                    $tr.append(jQuery('<td>').text(fs.createdBy != null ? fs.createdBy : ''));
                    $tr.append(jQuery('<td>').text(fs.details != null ? fs.details : ''));
                    tbody.append($tr);
                }
            });
    }

    function addNewFlowsheet(scope) {
        location.href = settings.addUrl + '?scope=' + encodeURIComponent(scope);
    }

    function editFlowsheet(id) {
        location.href = settings.editorUrl + '?id=' + encodeURIComponent(id);
    }

    function deleteFlowsheet(id) {
        if (confirm('Are you sure you would like to delete this flowhseet?')) {
            carlosPage.send(settings.deleteUrl, {id: id})
                .then(function (response) {
                    return response.json();
                })
                .then(function (xml) {
                    document.getElementById('refresh-pending').hidden = !xml.refreshPending;
                    listSystemFlowsheets();
                    listFlowsheets1();
                })
                .catch(function (err) {
                    console.error('Failed to delete flowsheet', err);
                });
        }
    }

    carlosPage.start('encounter.flowsheetManager', function (root) {
        settings = JSON.parse(root.dataset.settings);
        const pending = new URLSearchParams(location.search).get('refreshPending') === '1';
        document.getElementById('refresh-pending').hidden = !pending;
        listSystemFlowsheets();
        listFlowsheets1();
    });

    carlosPage.on('click', {
        'encounter.flowsheetManager.add': function (control) {
            addNewFlowsheet(control.dataset.scope || '');
        },
        'encounter.flowsheetManager.edit': function (control, event) {
            event.preventDefault();
            editFlowsheet(control.dataset.flowsheetId || '');
        },
        'encounter.flowsheetManager.remove': function (control, event) {
            event.preventDefault();
            deleteFlowsheet(control.dataset.flowsheetId || '');
        }
    });
}());
