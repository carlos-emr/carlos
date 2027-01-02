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
 * Modifications by CARLOS Contributors, 2026: extracted from ViewConsultationRequests.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const MIN_CHARS = 2;
    const DEBOUNCE_MS = 300;
    const POPUP_FEATURES =
        'height=700,width=960,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';

    let consultPopupName = '';
    let configPopupName = '';

    function openNamedPopup(targetUrl, windowName) {
        const popup = window.open(targetUrl, windowName, POPUP_FEATURES);
        if (popup !== null && popup.opener === null) {
            popup.opener = window;
        }
    }

    // The filter form by id: with scheduleNav the main menu is included first, so
    // document.forms[0] is not guaranteed to be this form.
    function consultFilterForm() {
        return document.getElementById('consultationFilterForm');
    }

    // Every submit path (filter button, sort headers, paging) calls this first. Text typed
    // in the Consultant box that was never picked from the suggestions has no id, so it is
    // cleared here and can never be submitted as a filter.
    function sanitizeConsultationFilters() {
        const search = document.getElementById('consultantSearch');
        const id = document.getElementById('consultantId');
        if (search && id && id.value === '') {
            search.value = '';
        }
    }

    function setOrder(val) {
        const frm = consultFilterForm();
        if (!frm || !val) {
            return;
        }
        if (frm.orderby.value === val) {
            frm.desc.value = frm.desc.value === '1' ? '0' : '1';
        } else {
            frm.orderby.value = val;
            frm.desc.value = '0';
        }
        sanitizeConsultationFilters();
        frm.submit();
    }

    function gotoPage(limitVal, offsetVal) {
        const frm = consultFilterForm();
        if (!frm) {
            return;
        }
        frm.limit.value = limitVal;
        frm.offset.value = offsetVal;
        sanitizeConsultationFilters();
        frm.submit();
    }

    function initConsultantTypeAhead() {
        const search = document.getElementById('consultantSearch');
        const hiddenId = document.getElementById('consultantId');
        const list = document.getElementById('consultantSuggestions');
        const clearBtn = document.getElementById('consultantClear');
        if (!search || !hiddenId || !list) {
            return;
        }
        const endpoint = search.getAttribute('data-search-url') || '';
        const noMatchText = search.getAttribute('data-no-matches') || '';
        let timer = null;
        let requestSeq = 0;
        let activeIndex = -1;

        function options() {
            return list.querySelectorAll('li[role="option"]');
        }

        function closeList() {
            list.hidden = true;
            list.textContent = '';
            activeIndex = -1;
            search.setAttribute('aria-expanded', 'false');
            search.removeAttribute('aria-activedescendant');
        }

        function setActive(index) {
            const opts = options();
            if (opts.length === 0) {
                return;
            }
            let nextIndex = index;
            if (nextIndex < 0) {
                nextIndex = opts.length - 1;
            }
            if (nextIndex >= opts.length) {
                nextIndex = 0;
            }
            for (let i = 0; i < opts.length; i++) {
                opts[i].setAttribute('aria-selected', i === nextIndex ? 'true' : 'false');
            }
            activeIndex = nextIndex;
            search.setAttribute('aria-activedescendant', opts[nextIndex].id);
            opts[nextIndex].scrollIntoView({block: 'nearest'});
        }

        function choose(li) {
            hiddenId.value = li.getAttribute('data-value') || '';
            search.value = li.textContent || '';
            closeList();
        }

        function render(items) {
            list.textContent = '';
            activeIndex = -1;
            if (!Array.isArray(items) || items.length === 0) {
                const none = document.createElement('li');
                none.className = 'consultant-no-match';
                none.textContent = noMatchText;
                list.appendChild(none);
            } else {
                items.forEach(function (item, i) {
                    const li = document.createElement('li');
                    li.id = 'consultantOption' + i;
                    li.setAttribute('role', 'option');
                    li.setAttribute('aria-selected', 'false');
                    li.setAttribute('data-value', String(item.value));
                    li.textContent = item.label;
                    li.addEventListener('mousedown', function (event) {
                        // mousedown, not click: fires before the input's blur closes the list.
                        event.preventDefault();
                        choose(li);
                    });
                    list.appendChild(li);
                });
            }
            list.hidden = false;
            search.setAttribute('aria-expanded', 'true');
        }

        function lookup(term) {
            const seq = ++requestSeq;
            fetch(endpoint + '?keyword=' + encodeURIComponent(term), {
                credentials: 'same-origin',
                headers: {'Accept': 'application/json'}
            }).then(function (response) {
                if (!response.ok) {
                    throw new Error('HTTP ' + response.status);
                }
                return response.json();
            }).then(function (items) {
                if (seq === requestSeq && document.activeElement === search) {
                    render(items);
                }
            }).catch(function () {
                if (seq === requestSeq) {
                    closeList();
                }
            });
        }

        search.addEventListener('input', function () {
            hiddenId.value = '';
            window.clearTimeout(timer);
            requestSeq++;
            closeList();
            const term = search.value.trim();
            if (term.length < MIN_CHARS) {
                return;
            }
            timer = window.setTimeout(function () {
                lookup(term);
            }, DEBOUNCE_MS);
        });

        search.addEventListener('keydown', function (event) {
            const open = !list.hidden && options().length > 0;
            if (event.key === 'ArrowDown' && open) {
                event.preventDefault();
                setActive(activeIndex + 1);
            } else if (event.key === 'ArrowUp' && open) {
                event.preventDefault();
                setActive(activeIndex - 1);
            } else if (event.key === 'Enter' && open && activeIndex >= 0) {
                event.preventDefault();
                choose(options()[activeIndex]);
            } else if (event.key === 'Escape' && !list.hidden) {
                event.preventDefault();
                closeList();
            }
        });

        search.addEventListener('blur', function () {
            closeList();
        });

        if (clearBtn) {
            clearBtn.addEventListener('click', function () {
                hiddenId.value = '';
                search.value = '';
                closeList();
                search.focus();
            });
        }
    }

    carlosPage.on('click', {
        'encounter.consultationList.openConfig': function (link, event) {
            event.preventDefault();
            openNamedPopup(link.href, configPopupName);
        },
        'encounter.consultationList.sort': function (link, event) {
            event.preventDefault();
            setOrder(link.dataset.order);
        },
        'encounter.consultationList.openRow': function (row) {
            if (row.dataset.viewUrl) {
                openNamedPopup(row.dataset.viewUrl, consultPopupName);
            }
        },
        'encounter.consultationList.page': function (button) {
            gotoPage(button.dataset.limit, button.dataset.offset);
        },
        'encounter.consultationList.confirmTickler': function (link, event) {
            if (!window.confirm(link.dataset.confirmMessage || '')) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('keydown', {
        'encounter.consultationList.rowKey': function (row, event) {
            if (event.key === 'Enter' && row.dataset.viewUrl) {
                event.preventDefault();
                openNamedPopup(row.dataset.viewUrl, consultPopupName);
            }
        }
    });

    carlosPage.on('submit', {
        'encounter.consultationList.submitFilters': function (form) {
            sanitizeConsultationFilters();
            if (form.offset) {
                form.offset.value = '0';
            }
        }
    });

    carlosPage.start('encounter.consultationList', function (root) {
        consultPopupName = root.dataset.consultPopupName || '';
        configPopupName = root.dataset.configPopupName || '';
        initConsultantTypeAhead();
    });
}());
