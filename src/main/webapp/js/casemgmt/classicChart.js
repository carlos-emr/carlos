/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    if (window.carlosClassicChartLoaded) return;
    window.carlosClassicChartLoaded = true;

    let chartContext = '';
    let contextPath = '';
    let demographicNo = '';
    let providerNo = '';
    let detailedView = false;

    function trimAll(value) {
        return String(value || '').trim();
    }

    function filterTable(term, tableId, cellNr) {
        const table = document.getElementById(tableId);
        if (!table) return;
        if (detailedView) {
            table.style.display = '';
            return;
        }
        const needle = trimAll(term).toLowerCase();
        if (needle === 'all') {
            for (let r = 1; r < table.rows.length; r++) {
                table.rows[r].style.display = '';
            }
            return;
        }
        for (let r = 1; r < table.rows.length; r++) {
            const text = table.rows[r].cells[cellNr].textContent || '';
            table.rows[r].style.display = text.toLowerCase().indexOf(needle) >= 0 ? '' : 'none';
        }
    }

    function chartPopupUrl(url) {
        if (!chartContext) return url;
        const target = new URL(url, document.baseURI);
        if (target.origin !== window.location.origin) return url;
        target.searchParams.set('chartContext', chartContext);
        return target.href;
    }

    function openNoteWindow(page) {
        const windowprops = 'height=800,width=800,location=no,'
            + 'scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
        const popup = window.open(page, 'editNote', windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = window.self;
            }
            popup.focus();
        }
        return popup;
    }

    function popupNotePage(url) {
        openNoteWindow(chartPopupUrl('' + url));
    }

    function popupNewNote() {
        const fields = {
            note_edit: 'new',
            resumeDraft: 'true',
            from: 'casemgmt',
            demographicNo: demographicNo,
            providerNo: providerNo
        };
        const token = new URL(chartPopupUrl(contextPath + '/CaseManagementEntry'), document.baseURI)
            .searchParams.get('chartContext');
        if (token) fields.chartContext = token;
        carlosPostForm(contextPath + '/CaseManagementEntry', fields, {
            target: 'editNote',
            popup: openNoteWindow('')
        });
    }

    function popupHistoryPage(url) {
        const windowprops = 'location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0';
        window.open(chartPopupUrl('' + url), '', windowprops);
    }

    function popupNavPage(url) {
        const windowprops = 'height=600,width=700,location=no,'
            + 'scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0';
        window.open('' + url, '', windowprops);
    }

    function popupSearchPage(vheight, vwidth, url) {
        const windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
        window.open('' + url, '', windowprops);
    }

    function runNavSearch() {
        const form = document.forms.ksearch;
        if (!form) return;
        const base = form.channel.options[form.channel.selectedIndex].value;
        popupSearchPage(600, 800, base + encodeURIComponent(form.keyword.value));
    }

    carlosPage.start('casemgmt.classicChart', (root) => {
        chartContext = root.dataset.chartContext || '';
        contextPath = root.dataset.contextPath || '';
        demographicNo = root.dataset.demographicNo || '';
        providerNo = root.dataset.providerNo || '';
        detailedView = root.dataset.noteView === 'detailed';

        if (root.dataset.filterProvider) {
            const selects = document.getElementsByName('filter_provider');
            if (selects.length > 0) {
                const el = selects[0];
                filterTable(el.options[el.selectedIndex].text, 'test', 2);
            }
        }
    });

    carlosPage.on('click', {
        'casemgmt.chart.tab': (control, event) => {
            event.preventDefault();
            document.caseManagementViewForm.tab.value = control.dataset.tab || '';
            document.caseManagementViewForm.submit();
        },
        'casemgmt.chart.uploadPhoto': (control, event) => {
            event.preventDefault();
            if (typeof window.popupUploadPage === 'function') {
                window.popupUploadPage(control.dataset.url || '', control.dataset.patient || '');
            }
        },
        'casemgmt.chart.noteView': (control) => {
            document.caseManagementViewForm.note_view.value = control.dataset.noteView || 'summary';
            document.caseManagementViewForm.submit();
        },
        'casemgmt.chart.newNote': () => {
            popupNewNote();
        },
        'casemgmt.chart.print': () => {
            window.print();
        },
        'casemgmt.chart.popupNote': (control) => {
            popupNotePage(control.dataset.url || '');
        },
        'casemgmt.chart.popupHistory': (control) => {
            popupHistoryPage(control.dataset.url || '');
        },
        'casemgmt.chart.addDx': (control) => {
            const form = document.caseManagementViewForm;
            form.hideActiveIssue.value = 'false';
            form.action = control.dataset.action || '';
            form.issue_code.value = control.dataset.issueCode || '';
            form.submit();
        },
        'casemgmt.chart.toggleResolved': (control) => {
            document.caseManagementViewForm.hideActiveIssue.value = control.dataset.hide || 'true';
            document.caseManagementViewForm.submit();
        },
        'casemgmt.chart.rxView': (control) => {
            document.caseManagementViewForm.prescipt_view.value = control.dataset.view || 'current';
            document.caseManagementViewForm.submit();
        },
        'casemgmt.search.noteView': (control) => {
            const form = document.caseManagementViewForm;
            form.note_view.value = control.dataset.noteView || 'summary';
            form.action = control.dataset.action || '';
            form.submit();
        },
        'casemgmt.search.popupNote': (control) => {
            const url = control.dataset.url || '';
            window.open(url, '', 'height=800,width=800,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0');
        },
        'casemgmt.search.popupHistory': (control) => {
            const url = control.dataset.url || '';
            window.open(url, '', 'location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0');
        },
        'casemgmt.nav.popup': (control, event) => {
            event.preventDefault();
            popupNavPage(control.dataset.url || '');
        },
        'casemgmt.nav.unbill': (control, event) => {
            event.preventDefault();
            if (window.confirm('You are about to delete the previous billing, are you sure?')) {
                const parts = String(control.dataset.url || '').split('?');
                const fields = {};
                new URLSearchParams(parts[1] || '').forEach((value, key) => {
                    fields[key] = value;
                });
                const popup = window.open('', 'unbilled', 'height=600,width=700,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0');
                carlosPostForm(parts[0], fields, { target: 'unbilled', popup: popup });
            }
        },
        'casemgmt.nav.searchGo': (control, event) => {
            event.preventDefault();
            runNavSearch();
        }
    });

    carlosPage.on('change', {
        'casemgmt.chart.filterProvider': (select) => {
            filterTable(select.options[select.selectedIndex].text, 'test', 2);
        },
        'casemgmt.chart.sortNotes': (select) => {
            document.caseManagementViewForm.note_view.value = select.dataset.noteView || '';
            document.caseManagementViewForm.submit();
        },
        'casemgmt.chart.submitForm': () => {
            document.caseManagementViewForm.submit();
        },
        'casemgmt.search.sortNotes': (select) => {
            const form = document.caseManagementViewForm;
            form.action = select.dataset.action || '';
            form.note_view.value = select.dataset.noteView || '';
            form.submit();
        },
        'casemgmt.nav.selectBox': (select) => {
            const to = select.options[select.selectedIndex].value;
            select.selectedIndex = 0;
            if (to !== 'null') {
                popupNavPage(to);
            }
        },
        'casemgmt.nav.message': (select) => {
            const msgPosition = select.options[select.selectedIndex].value;
            const page = (select.dataset.baseUrl || '')
                + '/messenger/ViewMessageByPosition?from=encounter&orderBy=!date&demographic_no='
                + encodeURIComponent(select.dataset.patient || '')
                + '&messagePosition=' + encodeURIComponent(msgPosition);
            const popup = window.open(page, '', 'height=600,width=900,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0');
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = window.self;
                }
                popup.focus();
            }
        },
        'casemgmt.nav.measurement': (select) => {
            const group = select.options[select.selectedIndex].value;
            if (group !== 'null') {
                select.options[0].selected = true;
                const page = (select.dataset.baseUrl || '')
                    + '/encounter/oscarMeasurements/SetupMeasurements?groupName=' + encodeURIComponent(group)
                    + '&demographicNo=' + encodeURIComponent(select.dataset.patient || '');
                const popup = window.open(page, '', 'height=500,width=1000,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=600,screenY=200,top=0,left=0');
                if (popup != null && popup.opener == null) {
                    popup.opener = window.self;
                }
            }
        }
    });

    carlosPage.on('error', {
        'casemgmt.chart.imageFallback': (img) => {
            if (img.dataset.fallback && img.src !== img.dataset.fallback) {
                img.src = img.dataset.fallback;
            }
        }
    });

    carlosPage.on('keypress', {
        'casemgmt.nav.searchEnter': (input, event) => {
            if (event.key === 'Enter' || event.which === 13 || event.keyCode === 13) {
                event.preventDefault();
                runNavSearch();
            }
        }
    });
}());
