/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: extracted from WEB-INF/jsp/administration/index.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Standalone fragments such as eForm Management load their own jQuery.
    // Keep the shell instance with its validation/DataTables plugins, and restore
    // it before opening the next fragment so navigation order cannot disable them.
    const carlosAdminJQuery = window.jQuery;
    window.carlosAdminJQuery = carlosAdminJQuery;

    let carlosAdminRequestFailedMessage = '';
    let popupWindowName = 'apptProvider';
    const FRAME_HEIGHT_MARGIN = 75;

    function initSettings() {
        const root = document.querySelector('[data-start="administration.shell"]');
        if (!root || !root.dataset.settings) {
            return;
        }
        try {
            const parsed = JSON.parse(root.dataset.settings);
            if (parsed.panelRequestFailed) {
                carlosAdminRequestFailedMessage = parsed.panelRequestFailed;
            }
            if (parsed.popupWindowName) {
                popupWindowName = parsed.popupWindowName;
            }
        } catch (err) {
            console.error('Unable to parse administration shell settings', err);
        }
        window.carlosAdminRequestFailedMessage = carlosAdminRequestFailedMessage;
    }

    function showAdminRequestFailure(form, xhr, usableWhenSent) {
        const $ = window.jQuery;
        form.prevAll('.carlos-admin-request-failed').remove();
        const status = xhr && xhr.status ? 'HTTP ' + xhr.status + ': ' : '';
        const notice = $('<div class="alert alert-danger carlos-admin-request-failed" role="alert"></div>');
        notice.text(status + carlosAdminRequestFailedMessage);
        form.before(notice);
        $(usableWhenSent || []).prop('disabled', false);
        form.trigger('carlos:admin-request-failed');
        if (notice[0] && notice[0].scrollIntoView) {
            notice[0].scrollIntoView({block: 'nearest'});
        }
    }

    function registerFormSubmit(formId, divId) {
        const $ = window.jQuery;
        const thisForm = $('#' + formId);
        thisForm.submit(function () {
            if (thisForm.valid != null && !thisForm.valid()) {
                return false;
            }
            const isMultipart = (thisForm.attr('enctype') || '').toLowerCase() === 'multipart/form-data';
            const usableWhenSent = thisForm.find(':submit').filter(function () {
                return !this.disabled;
            }).get();
            const ajaxOptions = {
                url: thisForm.attr('action'),
                type: thisForm.attr('method'),
                success: function (returnData) {
                    $('#' + divId).html(returnData);
                },
                error: function (xhr) {
                    showAdminRequestFailure(thisForm, xhr, usableWhenSent);
                }
            };
            if (isMultipart) {
                ajaxOptions.data = new FormData(this);
                ajaxOptions.processData = false;
                ajaxOptions.contentType = false;
            } else {
                ajaxOptions.data = $(this).serialize();
            }
            thisForm.prevAll('.carlos-admin-request-failed').remove();
            $.ajax(ajaxOptions);
            return false;
        });
    }

    function submitForm(formId, divId) {
        const $ = window.jQuery;
        const data = $(this).serialize();
        $.post($('#' + formId).attr('action'), data, function (returnData) {
            $('#' + divId).html(returnData);
        });
    }

    function parseDate(date, format, separator) {
        if (!date) {
            date = '';
        }
        const parts = date.split(separator);
        const formatParts = format.split(separator);
        const date1 = new Date();
        date1.setHours(0);
        date1.setMinutes(0);
        date1.setSeconds(0);
        date1.setMilliseconds(0);
        if (parts.length === formatParts.length) {
            let year = date1.getFullYear();
            let day = date1.getDate();
            let month = date1.getMonth();
            for (let i = 0, cnt = formatParts.length; i < cnt; i++) {
                const val = parseInt(parts[i], 10) || 1;
                switch (formatParts[i]) {
                    case 'dd':
                    case 'd':
                        day = val;
                        date1.setDate(val);
                        break;
                    case 'mm':
                    case 'm':
                        month = val - 1;
                        date1.setMonth(val - 1);
                        break;
                    case 'yy':
                        year = 2000 + val;
                        date1.setFullYear(2000 + val);
                        break;
                    case 'yyyy':
                        year = val;
                        date1.setFullYear(val);
                        break;
                    default:
                        if (!val) {
                            return null;
                        }
                }
            }
            return new Date(year, month, day, 0, 0, 0);
        }
        return null;
    }

    function validDate(value, format, separator) {
        try {
            return parseDate(value, format, separator) != null;
        } catch (e) {
            return false;
        }
    }

    function growFrameTo(contentHeight) {
        const frame = document.getElementById('myFrame');
        const container = document.getElementById('dynamic-content');
        if (!frame || !isFinite(contentHeight) || contentHeight <= 0) {
            return;
        }
        if (contentHeight <= frame.getBoundingClientRect().height) {
            return;
        }
        const height = contentHeight + FRAME_HEIGHT_MARGIN;
        if (container) {
            container.style.paddingTop = '0';
            container.style.height = height + 'px';
        }
        frame.style.height = height + 'px';
    }

    function resetFrameSizing() {
        const container = document.getElementById('dynamic-content');
        if (container) {
            container.style.paddingTop = '';
            container.style.height = '';
        }
    }

    function scrollShellToTop() {
        if (window.jQuery) {
            window.jQuery('html, body').stop(true).animate({scrollTop: 0}, 'slow');
        }
    }

    function observeFramedContentHeight(frame, doc) {
        if (typeof ResizeObserver === 'undefined') {
            return;
        }
        if (frame.carlosContentObserver) {
            frame.carlosContentObserver.disconnect();
        }
        const observer = new ResizeObserver(function () {
            try {
                const current = frame.contentDocument;
                if (current && current.documentElement) {
                    growFrameTo(current.documentElement.scrollHeight);
                }
            } catch (e) {
                // Document went away or turned cross-origin mid-observation.
            }
        });
        observer.observe(doc.documentElement);
        if (doc.body) {
            observer.observe(doc.body);
        }
        frame.carlosContentObserver = observer;
    }

    function scrollFramedContentIntoView(frame) {
        try {
            const doc = frame && frame.contentDocument;
            if (doc && doc.documentElement) {
                growFrameTo(doc.documentElement.scrollHeight);
                observeFramedContentHeight(frame, doc);
            }
        } catch (e) {
            // A cross-origin document cannot be measured; the CSS box still applies.
        }
        scrollShellToTop();
    }

    function resizeIframe(newHgt) {
        const frame = document.getElementById('myFrame');
        if (!frame) {
            scrollShellToTop();
            return;
        }
        growFrameTo(parseInt(newHgt, 10));
        scrollShellToTop();
    }

    function popupPage(vheight, vwidth, varpage) {
        const page = '' + varpage;
        const windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
        const popup = window.open(page, popupWindowName, windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    window.showAdminRequestFailure = showAdminRequestFailure;
    window.registerFormSubmit = registerFormSubmit;
    window.submitForm = submitForm;
    window.parseDate = parseDate;
    window.validDate = validDate;
    window.resizeIframe = resizeIframe;
    window.growFrameTo = growFrameTo;
    window.resetFrameSizing = resetFrameSizing;
    window.scrollShellToTop = scrollShellToTop;
    window.scrollFramedContentIntoView = scrollFramedContentIntoView;
    window.observeFramedContentHeight = observeFramedContentHeight;
    window.popupPage = popupPage;
    window.carlosAdminRequestFailedMessage = carlosAdminRequestFailedMessage;

    function wireShell() {
        initSettings();
        const $ = window.jQuery;
        if (!$) {
            return;
        }

        $('a.contentLink').on('click', function (e) {
            window.jQuery = window.$ = carlosAdminJQuery;
            const href = $(this).attr('href');
            e.preventDefault();
            if (!href || href === '#' || /^\s*javascript:/i.test(href)) {
                return;
            }
            resetFrameSizing();
            $('#dynamic-content').removeClass('dynamic-iframe-content');
            $('#dynamic-content').load(href, function (response, status, xhr) {
                if (status === 'error') {
                    $('#dynamic-content').text('Sorry but there was an error: ' + xhr.status + ' ' + xhr.statusText);
                }
                document.querySelectorAll('#dynamic-content .dropdown-toggle').forEach(function (el) {
                    new bootstrap.Dropdown(el);
                });
                if ($('#dynamic-content .css-tooltip').length > 0) {
                    $('#dynamic-content').addClass('has-tooltip');
                } else {
                    $('#dynamic-content').removeClass('has-tooltip');
                }
                $('html, body').animate({scrollTop: 0}, 'slow');
            });
        });

        if ($.validator) {
            $.validator.setDefaults({
                debug: true,
                highlight: function (element) {
                    $(element).closest('.mb-3').removeClass('success').addClass('error');
                },
                success: function (element) {
                    element.closest('.mb-3').removeClass('error').addClass('success');
                }
            });
            $.validator.addMethod('carlosDate', function (value) {
                return validDate(value, 'yyyy-mm-dd', '-');
            }, 'Date format should be yyyy-mm-dd.');
            $.validator.addMethod('oscarDate', function (value) {
                return validDate(value, 'yyyy-mm-dd', '-');
            }, 'Date format should be yyyy-mm-dd.');
            $.validator.addMethod('carlosMonth', function (value) {
                return validDate(value, 'mm/yyyy', '/');
            }, 'Date format should be mm/yyyy.');
            $.validator.addMethod('oscarMonth', function (value) {
                return validDate(value, 'mm/yyyy', '/');
            }, 'Date format should be mm/yyyy.');
        }

        document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
            new bootstrap.Tooltip(el);
        });
    }

    if (window.carlosPage) {
        window.carlosPage.start('administration.shell', wireShell);
    } else if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', wireShell);
    } else {
        wireShell();
    }
}());
