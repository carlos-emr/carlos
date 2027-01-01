/*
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
 * Derived from WEB-INF/jsp/oscarMDS/Index.jsp.
 */
(function () {
    'use strict';

    const CATEGORY_TO_KIND = {
        1: 'all',
        2: 'documents',
        3: 'labs',
        4: 'normal',
        5: 'abnormal'
    };
    const CATEGORY_TO_BOLD_ID = {
        1: 'carlos-cat-all',
        2: 'carlos-cat-docs',
        3: 'carlos-cat-hl7',
        4: 'carlos-cat-normal',
        5: 'carlos-cat-abnormal'
    };

    let state = null;
    let contextPath = '';

    function syncViewToggleControls() {
        const listBtn = document.getElementById('carlos-inbox-list-toggle');
        const readerBtn = document.getElementById('carlos-inbox-reader-toggle');
        const isListInput = document.querySelector('#lab_form input[name="isListView"]');
        const isList = state.viewMode === 'list';
        if (listBtn) {
            listBtn.hidden = isList;
        }
        if (readerBtn) {
            readerBtn.hidden = !isList;
        }
        if (isListInput) {
            isListInput.value = isList ? 'true' : 'false';
        }
    }

    function buildContentQuery(pageOneBased) {
        const params = new URLSearchParams();
        params.set('searchProviderNo', state.searchProviderNo);
        params.set('providerNo', state.providerNo);
        params.set('status', state.status);
        params.set('page', String(pageOneBased));
        params.set('pageSize', String(state.pageSize));
        params.set('isListView', state.viewMode === 'list' ? 'true' : 'false');
        params.set('startDate', state.startDate);
        params.set('endDate', state.endDate);
        params.set('view', state.categoryKind || 'all');
        if (state.patientId !== '') {
            params.set('demographicNo', state.patientId);
        } else {
            params.set('fname', state.fname);
            params.set('lname', state.lname);
            params.set('hnum', state.hnum);
        }
        return params;
    }

    function buildIndexQuery() {
        const params = new URLSearchParams();
        params.set('searchProviderNo', state.searchProviderNo);
        params.set('providerNo', state.providerNo);
        params.set('status', state.status);
        params.set('abnormalStatus', state.abnormalStatus);
        params.set('startDate', state.startDate);
        params.set('endDate', state.endDate);
        params.set('fname', state.fname);
        params.set('lname', state.lname);
        params.set('hnum', state.hnum);
        params.set('selectedCategory', String(state.category));
        return params;
    }

    function loadExternalScripts(scripts) {
        return scripts.reduce((chain, originalScript) => chain.then(() => {
            const srcAttr = originalScript.getAttribute('src');
            if (!srcAttr) {
                return undefined;
            }
            let resolved;
            try {
                resolved = new URL(srcAttr, window.location.origin);
            } catch (_ignored) {
                return undefined;
            }
            if (resolved.origin !== window.location.origin) {
                return undefined;
            }
            if (state.loadedScripts.has(resolved.href)) {
                return undefined;
            }
            state.loadedScripts.add(resolved.href);
            return new Promise((resolve) => {
                const el = document.createElement('script');
                for (const {name, value} of originalScript.attributes) {
                    if (name !== 'src') {
                        el.setAttribute(name, value);
                    }
                }
                el.src = resolved.href;
                el.async = false;
                el.onload = () => resolve();
                el.onerror = () => resolve();
                document.head.appendChild(el);
            });
        }), Promise.resolve());
    }

    function moveChildren(source, target) {
        while (source.firstChild) {
            target.appendChild(document.importNode(source.firstChild, true));
            source.removeChild(source.firstChild);
        }
    }

    function dropWhatIsShown(parsed, docViews) {
        const items = '[data-lab-type][data-segment-id]';
        const keyOf = (item) => item.getAttribute('data-lab-type') + ':' + item.getAttribute('data-segment-id');
        const shown = new Set(Array.prototype.map.call(docViews.querySelectorAll(items), keyOf));
        Array.prototype.forEach.call(parsed.querySelectorAll(items), (item) => {
            if (shown.has(keyOf(item))) {
                item.parentNode.removeChild(item);
            }
        });
        if (docViews.querySelector('[data-inbox-incomplete="true"]')) {
            Array.prototype.forEach.call(parsed.querySelectorAll('[data-inbox-incomplete="true"]'), (notice) => {
                notice.parentNode.removeChild(notice);
            });
        }
    }

    function setLoaderVisible(visible) {
        const loadAll = document.getElementById('carlos-inbox-load-all');
        if (loadAll) {
            loadAll.disabled = state.loadAll || state.endReached || state.failed;
        }
        const loader = document.getElementById('loader');
        if (loader) {
            loader.hidden = !visible;
        }
    }

    function setLoadFailed(failed) {
        state.failed = failed;
        const banner = document.getElementById('carlos-inbox-load-error');
        if (banner) {
            banner.hidden = !failed;
        }
    }

    function fetchPage(reset) {
        if (reset) {
            if (state.activeAbortController) {
                state.activeAbortController.abort();
            }
            state.page = 0;
            state.endReached = false;
            state.listLoaded = false;
            state.loadAll = false;
            document.getElementById('docViews').textContent = '';
        } else if (state.loading || state.endReached || state.failed) {
            return Promise.resolve();
        }

        setLoadFailed(false);
        state.loading = true;
        setLoaderVisible(true);
        const controller = typeof AbortController === 'function' ? new AbortController() : null;
        state.activeAbortController = controller;
        const requestToken = ++state.activeRequestToken;
        const targetPage = state.page + 1;
        const url = contextPath + '/documentManager/InboxManageContent?' + buildContentQuery(targetPage).toString();

        return fetch(url, {
            credentials: 'same-origin',
            cache: 'no-store',
            signal: controller ? controller.signal : undefined
        }).then((resp) => {
            if (!resp.ok) {
                throw new Error('Inbox page request failed with status ' + resp.status);
            }
            return resp.text();
        }).then((html) => {
            if (requestToken !== state.activeRequestToken) {
                return undefined;
            }
            const parser = new DOMParser();
            const parsed = parser.parseFromString(html, 'text/html');
            if (!parsed.querySelector('[data-carlos-inbox-page]')) {
                throw new Error('The answer is not an inbox page');
            }
            const docViews = document.getElementById('docViews');
            dropWhatIsShown(parsed, docViews);
            const extractedScripts = Array.prototype.slice.call(parsed.querySelectorAll('script'));
            extractedScripts.forEach((s) => {
                if (s.parentNode) {
                    s.parentNode.removeChild(s);
                }
            });

            const hasEndMarker = parsed.querySelector('[data-carlos-inbox-end="true"]') !== null;

            return loadExternalScripts(extractedScripts).then(() => {
                if (requestToken !== state.activeRequestToken) {
                    return;
                }
                if (docViews) {
                    if (state.viewMode === 'list') {
                        if (reset) {
                            moveChildren(parsed.body, docViews);
                            if (typeof window.jQuery === 'function' && typeof window.jQuery.fn.tablesorter === 'function') {
                                const $table = window.jQuery('#summaryView');
                                if ($table.length) {
                                    $table.tablesorter({
                                        widgets: ['zebra'],
                                        headers: {0: {sorter: false}}
                                    });
                                }
                            }
                        } else {
                            const targetBody = document.getElementById('carlos-inbox-summary-body');
                            const incomingRows = parsed.querySelectorAll('#carlos-inbox-summary-body tr, tbody tr');
                            if (targetBody) {
                                Array.prototype.forEach.call(incomingRows, (tr) => {
                                    targetBody.appendChild(document.importNode(tr, true));
                                });
                                if (typeof window.jQuery === 'function') {
                                    window.jQuery('#summaryView').trigger('update');
                                }
                            }
                            const incomingIncomplete = parsed.querySelector('[data-inbox-incomplete="true"]');
                            if (incomingIncomplete) {
                                docViews.insertBefore(document.importNode(incomingIncomplete, true), docViews.firstChild);
                            }
                            if (hasEndMarker) {
                                const endNode = parsed.querySelector('[data-carlos-inbox-end="true"]');
                                if (endNode) {
                                    docViews.appendChild(document.importNode(endNode, true));
                                }
                            }
                        }
                    } else {
                        moveChildren(parsed.body, docViews);
                    }
                    carlosPage.begin(docViews);
                }

                state.page = targetPage;
                state.listLoaded = true;
                if (hasEndMarker) {
                    state.endReached = true;
                }
            });
        }).catch((err) => {
            if (requestToken !== state.activeRequestToken || (err && err.name === 'AbortError')) {
                return;
            }
            console.error('Unable to load inbox page:', err);
            setLoadFailed(true);
        }).finally(() => {
            if (requestToken === state.activeRequestToken) {
                state.loading = false;
                setLoaderVisible(false);
                loadNextPageNearEnd();
            }
        });
    }

    function loadNextPageNearEnd() {
        const docViews = document.getElementById('docViews');
        if (state.loadAll || (docViews && docViews.scrollTop + docViews.clientHeight >= docViews.scrollHeight - 120)) {
            fetchPage(false);
        }
    }

    function startPagesAgain() {
        if (!state.listLoaded) {
            if (state.loading) {
                fetchPage(true);
            }
            return;
        }
        if (state.activeAbortController) {
            state.activeAbortController.abort();
        }
        state.activeRequestToken++;
        state.loading = false;
        state.page = 0;
        state.endReached = false;
        state.loadAll = false;
        setLoaderVisible(false);
        const endText = document.querySelector('#docViews [data-carlos-inbox-end="true"]');
        if (endText) {
            endText.parentNode.removeChild(endText);
        }
        loadNextPageNearEnd();
    }

    function clearPreviousBold() {
        if (state.activeBoldId) {
            const prev = document.getElementById(state.activeBoldId);
            if (prev) {
                prev.style.fontWeight = '';
            }
        }
    }

    function selectCategoryControl(control, event) {
        if (event) {
            event.preventDefault();
        }
        clearPreviousBold();
        state.activeBoldId = control.id || '';
        if (typeof window.re_bold === 'function' && state.activeBoldId) {
            window.re_bold(state.activeBoldId);
        }
        const filterKind = control.getAttribute('data-inbox-filter') || 'all';
        const categoryNum = parseInt(control.getAttribute('data-inbox-category') || '1', 10);
        state.categoryKind = filterKind;
        state.category = Number.isNaN(categoryNum) ? 1 : categoryNum;
        if (control.hasAttribute('data-inbox-patient')) {
            state.patientId = control.getAttribute('data-inbox-patient') || '';
        } else {
            state.patientId = '';
        }
        fetchPage(true);
    }

    window.updateCategoryList = function (force) {
        const requestToken = ++state.activeCategoryRequestToken;
        startPagesAgain();
        const url = contextPath + '/documentManager/InboxManageIndex?' + buildIndexQuery().toString();
        return carlosPage.get(url)
            .then((resp) => resp.text())
            .then((html) => {
                if (requestToken !== state.activeCategoryRequestToken) {
                    return false;
                }
                const parsed = new DOMParser().parseFromString(html, 'text/html');
                const newDigestEl = parsed.getElementById('carlos-inbox-category-digest');
                const currentDigestEl = document.getElementById('carlos-inbox-category-digest');
                const newDigest = newDigestEl ? newDigestEl.value : '';
                const currentDigest = currentDigestEl ? currentDigestEl.value : '';
                if (!force && newDigest === currentDigest) {
                    return false;
                }
                const newList = parsed.getElementById('categoryList');
                const currentList = document.getElementById('categoryList');
                if (newList && currentList) {
                    currentList.textContent = '';
                    moveChildren(newList, currentList);
                    carlosPage.begin(currentList);
                }
                if (currentDigestEl && newDigestEl) {
                    currentDigestEl.value = newDigest;
                }
                if (typeof window.re_bold === 'function' && state.activeBoldId) {
                    window.re_bold(state.activeBoldId);
                }
                return true;
            })
            .catch((err) => {
                console.error('Failed to refresh inbox category sidebar:', err);
                return false;
            });
    };

    window.refreshCategoryList = function () {
        return window.updateCategoryList(true);
    };

    window.removeReport = function (id, labType) {
        const safeId = String(id == null ? '' : id).trim();
        if (!/^[A-Za-z0-9_-]+$/.test(safeId)) {
            return;
        }
        const candidates = document.querySelectorAll('#docViews [data-lab-type][data-segment-id="' + safeId + '"]');
        const safeType = labType == null ? null : String(labType).trim();
        Array.prototype.forEach.call(candidates, (el) => {
            const rowType = el.getAttribute('data-lab-type');
            if (safeType && rowType && rowType !== safeType) {
                return;
            }
            if (el.parentNode) {
                el.parentNode.removeChild(el);
            }
        });
        window.refreshCategoryList();
    };

    carlosPage.on('click', {
        'mds.index.popup': (button) => {
            if (typeof window.popupStart === 'function') {
                window.popupStart(
                    Number(button.dataset.height) || 800,
                    Number(button.dataset.width) || 1000,
                    button.dataset.url || '',
                    button.dataset.window || 'helpwindow'
                );
            } else {
                window.open(button.dataset.url || '', button.dataset.window || '_blank',
                    'height=' + (Number(button.dataset.height) || 800) + ',width=' + (Number(button.dataset.width) || 1000)
                    + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes');
            }
        },
        'mds.index.category': selectCategoryControl
    });

    carlosPage.start('mds.index', (shell) => {
        const initial = {
            selectedCategory: shell.dataset.selectedCategory,
            initialListView: shell.dataset.initialListView === 'true',
            activePatientId: shell.dataset.activePatientId || '',
            activeCategoryKind: shell.dataset.activeCategoryKind || 'all',
            providerNo: shell.dataset.providerNo || '',
            searchProviderNo: shell.dataset.searchProviderNo || '',
            status: shell.dataset.status || '',
            abnormalStatus: shell.dataset.abnormalStatus || 'all',
            startDate: shell.dataset.startDate || '',
            endDate: shell.dataset.endDate || '',
            fname: shell.dataset.fname || '',
            lname: shell.dataset.lname || '',
            hnum: shell.dataset.hnum || ''
        };
        contextPath = shell.dataset.carlosContextPath || '';
        window.ctx = contextPath;
        window.contextpath = contextPath;

        const urlParams = new URLSearchParams(window.location.search);
        const urlSelectedCategory = parseInt(urlParams.get('selectedCategory') || '', 10);
        const initialCategory = !Number.isNaN(urlSelectedCategory)
            ? urlSelectedCategory
            : (Number(initial.selectedCategory) || 1);
        const initialInPreview = urlParams.get('inPreview') === '1';
        const initialViewMode = initialInPreview
            ? 'reader'
            : (initial.initialListView ? 'list' : 'reader');

        state = {
            category: initialCategory,
            patientId: initial.activePatientId || '',
            categoryKind: CATEGORY_TO_KIND[initialCategory] || initial.activeCategoryKind || 'all',
            viewMode: initialViewMode,
            page: 0,
            pageSize: 20,
            providerNo: initial.providerNo || '',
            searchProviderNo: initial.searchProviderNo || '',
            status: initial.status || '',
            abnormalStatus: initial.abnormalStatus || 'all',
            startDate: initial.startDate || '',
            endDate: initial.endDate || '',
            fname: initial.fname || '',
            lname: initial.lname || '',
            hnum: initial.hnum || '',
            activeBoldId: CATEGORY_TO_BOLD_ID[initialCategory] || 'carlos-cat-all',
            loading: false,
            loadAll: false,
            endReached: false,
            failed: false,
            listLoaded: false,
            activeAbortController: null,
            activeRequestToken: 0,
            activeCategoryRequestToken: 0,
            loadedScripts: new Set()
        };
        window.carlosInboxState = state;

        Array.prototype.forEach.call(document.querySelectorAll('script[src]'), (scriptEl) => {
            try {
                state.loadedScripts.add(new URL(scriptEl.getAttribute('src'), window.location.origin).href);
            } catch (_ignored) {
                // Ignore malformed pre-existing script URLs.
            }
        });

        if (typeof window.fetchCsrfToken === 'function') {
            window.fetchCsrfToken(contextPath).catch(() => {
                // Logged inside csrfTokenFetch.js when page is not unloading.
            });
        }
        syncViewToggleControls();

        const listBtn = document.getElementById('carlos-inbox-list-toggle');
        if (listBtn) {
            listBtn.addEventListener('click', () => {
                state.viewMode = 'list';
                syncViewToggleControls();
                fetchPage(true);
            });
        }
        const readerBtn = document.getElementById('carlos-inbox-reader-toggle');
        if (readerBtn) {
            readerBtn.addEventListener('click', () => {
                state.viewMode = 'reader';
                syncViewToggleControls();
                fetchPage(true);
            });
        }
        const loadAllBtn = document.getElementById('carlos-inbox-load-all');
        if (loadAllBtn) {
            loadAllBtn.addEventListener('click', () => {
                state.loadAll = true;
                loadAllBtn.disabled = true;
                fetchPage(false);
            });
        }
        const retryBtn = document.getElementById('carlos-inbox-retry');
        if (retryBtn) {
            retryBtn.addEventListener('click', () => {
                setLoadFailed(false);
                fetchPage(!state.listLoaded);
            });
        }
        const docViews = document.getElementById('docViews');
        if (docViews) {
            docViews.addEventListener('scroll', loadNextPageNearEnd);
            if (typeof ResizeObserver === 'function') {
                new ResizeObserver(loadNextPageNearEnd).observe(docViews);
            }
        }
        if (typeof window.re_bold === 'function' && state.activeBoldId) {
            window.re_bold(state.activeBoldId);
        }
        fetchPage(true);
    });
}());
