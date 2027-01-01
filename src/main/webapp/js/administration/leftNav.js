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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/administration/leftNav.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Opens an administration section inside the panel's #myFrame. The .xlink entries below use it,
    // and so do section pages that host a full-page tool the shell cannot inject as an AJAX fragment
    // (the eForm Library's Visual eForm Editor links, #3166).
    function carlosOpenInAdminFrame(source, iframeTitle, submitForm) {
        const $ = window.jQuery;
        iframeTitle = iframeTitle || 'Administration page';
        if (typeof window.resetFrameSizing === 'function') {
            window.resetFrameSizing();
        }
        $('#dynamic-content').addClass('dynamic-iframe-content');
        $('#dynamic-content').empty().append($('<iframe>', {
            id: 'myFrame',
            name: 'myFrame',
            title: iframeTitle,
            loading: 'lazy',
            role: 'region',
            'aria-live': 'polite'
        }).css('border', '0'));
        $('#myFrame').on('load', function () {
            if (typeof window.scrollFramedContentIntoView === 'function') {
                window.scrollFramedContentIntoView(this);
            }
        });
        if (submitForm) {
            const form = document.getElementById(submitForm);
            if (form) {
                form.submit();
            }
        } else {
            $('#myFrame').attr('src', source);
        }
        if (typeof window.scrollShellToTop === 'function') {
            window.scrollShellToTop();
        } else {
            $('html, body').stop(true).animate({scrollTop: 0}, 'slow');
        }
    }

    function getUrlVars() {
        const vars = [];
        const queryStart = window.location.href.indexOf('?');
        if (queryStart < 0) {
            return vars;
        }
        const hashes = window.location.href.slice(queryStart + 1).split('&');
        for (let i = 0; i < hashes.length; i++) {
            const hash = hashes[i].split('=');
            vars.push(hash[0]);
            vars[hash[0]] = hash[1];
        }
        return vars;
    }

    window.carlosOpenInAdminFrame = carlosOpenInAdminFrame;
    window.getUrlVars = getUrlVars;

    function wireLeftNav() {
        const $ = window.jQuery;
        if (!$) {
            return;
        }
        $('.accordion-header').on('click', function () {
            if ($(this).hasClass('selected-heading')) {
                $('.accordion-header').removeClass('selected-heading');
            } else {
                $('.accordion-header').not(this).removeClass('selected-heading');
                $(this).addClass('selected-heading');
            }
        });

        $('.xlink').on('click', function (e) {
            e.preventDefault();
            const iframeTitle = $(this).data('frame-title') || $.trim($(this).text()) || 'Administration page';
            carlosOpenInAdminFrame($(this).attr('rel'), iframeTitle, $(this).data('submit-form'));
        });

        try {
            const show = getUrlVars()['show'];
            if (show != null) {
                const load = getUrlVars()['load'];
                const $target = (load != null) ? $('.default' + show + load) : $('.default' + show);
                let pageToLoad = $target.attr('href');

                const panel = $target.closest('.accordion-collapse').get(0)
                    || document.getElementById('collapse' + show);
                if (panel) {
                    bootstrap.Collapse.getOrCreateInstance(panel).show();
                }

                let groupView = getUrlVars()['group_view'];
                if (pageToLoad && show === 'FormsGroups' && groupView) {
                    try {
                        groupView = decodeURIComponent(groupView.replace(/\+/g, ' '));
                    } catch (e) {
                        groupView = null;
                    }
                    if (groupView) {
                        pageToLoad += (pageToLoad.indexOf('?') >= 0 ? '&' : '?')
                            + 'group_view=' + encodeURIComponent(groupView);
                    }
                }

                if (pageToLoad) {
                    $('#dynamic-content').load(pageToLoad, function (response, status, xhr) {
                        if (status === 'error') {
                            $('#dynamic-content').text('Sorry but there was an error: ' + xhr.status + ' ' + xhr.statusText);
                        }
                    });
                }
            }
        } catch (err) {
            // Preserve silent ignore for malformed deep-link URL parameters.
        }
    }

    if (window.carlosPage) {
        window.carlosPage.start('administration.leftNav', wireLeftNav);
    } else if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', wireLeftNav);
    } else {
        wireLeftNav();
    }
}());
