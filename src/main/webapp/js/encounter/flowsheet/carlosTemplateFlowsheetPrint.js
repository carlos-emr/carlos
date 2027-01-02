/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openMeasurementPopup(height, width, url, windowName) {
        var measurementPopup = popup(height, width, url, windowName);
        if (measurementPopup != null && window.opener != null && !window.opener.closed
                && typeof window.opener.registerNestedMeasurementWindow === 'function') {
            window.opener.registerNestedMeasurementWindow(window, measurementPopup);
        }
        return measurementPopup;
    }

    function openRowPopup(control, isMeasurement) {
        var height = Number(control.dataset.height);
        var width = Number(control.dataset.width);
        var url = control.dataset.url || '';
        if (!url) {
            return;
        }
        var windowName = control.dataset.window || '';
        if (isMeasurement) {
            openMeasurementPopup(height, width, url, windowName);
        } else {
            popup(height, width, url, windowName);
        }
    }

    function setRefineVisible(measure, visible) {
        var container = document.getElementById('refine-results-' + measure);
        if (container) {
            container.style.display = visible ? '' : 'none';
        }
    }

    function toggleByClass(className, show) {
        var elements = document.getElementsByClassName(className);
        for (var i = 0; i < elements.length; i++) {
            if (show === null) {
                elements[i].style.display = elements[i].style.display === 'none' ? '' : 'none';
            } else {
                elements[i].style.display = show ? '' : 'none';
            }
        }
    }

    function initPrintPage(root) {
        var settings = {};
        if (root.dataset.settings) {
            try {
                settings = JSON.parse(root.dataset.settings);
            } catch (_error) {
                settings = {};
            }
        }

        if (typeof window.flatpickr === 'function') {
            window.flatpickr('[id^=dp-]', {dateFormat: 'Y-m-d', allowInput: true, wrap: true});
        }

        var buttons = document.querySelectorAll('[id$=-btn]');
        for (var i = 0; i < buttons.length; i++) {
            buttons[i].classList.remove('btn-primary', 'active');
        }
        if (settings.activeView) {
            var activeBtn = document.getElementById(settings.activeView + '-btn');
            if (activeBtn) {
                activeBtn.classList.add('btn-primary', 'active');
            }
        }

        if (window.jQuery) {
            window.jQuery(document).on('scroll', function () {
                var y = window.jQuery(this).scrollTop();
                if (y > 60) {
                    window.jQuery('#scrollToTop').fadeIn();
                } else {
                    window.jQuery('#scrollToTop').fadeOut();
                }
            });
        }
    }

    carlosPage.start('flowsheetPrint.init', initPrintPage);

    carlosPage.on('click', {
        'flowsheetPrint.back': function (_control, event) {
            event.preventDefault();
            window.parent.history.back();
        },
        'flowsheetPrint.loading': function (btn) {
            var loadingText = btn.getAttribute('data-bs-loading-text') || 'Loading...';
            if (!btn.getAttribute('data-original-text')) {
                btn.setAttribute('data-original-text', btn.textContent);
            }
            btn.disabled = true;
            btn.textContent = loadingText;
        },
        'flowsheetPrint.preview': function (_control, event) {
            var form = document.getElementById('flowsheetPrintForm');
            var checked = form ? form.querySelectorAll('input[type="checkbox"]:checked').length : 0;
            if (checked > 0) {
                if (window.jQuery) {
                    window.jQuery('.alert').fadeOut('slow');
                }
                return;
            }
            if (window.jQuery) {
                window.jQuery('.alert').fadeIn('slow');
            }
            event.preventDefault();
        },
        'flowsheetPrint.selectAll': function (control) {
            var isChecked = Boolean(control.checked);
            var boxes = document.querySelectorAll('[id^=printHP]');
            for (var i = 0; i < boxes.length; i++) {
                boxes[i].checked = isChecked;
                setRefineVisible(boxes[i].value, isChecked);
            }
        },
        'flowsheetPrint.toggleItem': function (control) {
            setRefineVisible(control.value, Boolean(control.checked));
        },
        'flowsheetPrint.openMeasurement': function (control) {
            openRowPopup(control, true);
        },
        'flowsheetPrint.openPopup': function (control) {
            openRowPopup(control, false);
        }
    });

    carlosPage.on('keydown', {
        'flowsheetPrint.openMeasurement': function (control, event) {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                openRowPopup(control, true);
            }
        },
        'flowsheetPrint.openPopup': function (control, event) {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                openRowPopup(control, false);
            }
        }
    });

    carlosPage.on('change', {
        'flowsheetPrint.changeStyle': function (control) {
            var v = control.value;
            var m = control.getAttribute('rel') || control.dataset.measure || '';
            if (v === 'num') {
                toggleByClass('num-' + m, null);
                toggleByClass('range-' + m, false);
            } else if (v === 'range') {
                toggleByClass('range-' + m, null);
                toggleByClass('num-' + m, false);
            } else {
                toggleByClass('range-' + m, false);
                toggleByClass('num-' + m, false);
            }
        }
    });

    carlosPage.on('submit', {
        'flowsheetPrint.submit': function (_form, event) {
            var error = false;
            var boxes = document.querySelectorAll('[id^=printHP]');
            for (var i = 0; i < boxes.length; i++) {
                if (!boxes[i].checked) {
                    continue;
                }
                var v = boxes[i].value;
                var select = document.getElementById('refineSelect-' + v);
                var x = select ? select.value : 'all';

                var numInputs = document.getElementsByClassName('num-' + v);
                for (var j = 0; j < numInputs.length; j++) {
                    if (x === 'num' && numInputs[j].value === '') {
                        numInputs[j].classList.add('input-error');
                        error = true;
                    } else {
                        numInputs[j].classList.remove('input-error');
                    }
                }

                var sDate = document.getElementById('sDate-' + v);
                if (sDate) {
                    if (x === 'range' && sDate.value === '') {
                        sDate.classList.add('input-error');
                        error = true;
                    } else {
                        sDate.classList.remove('input-error');
                    }
                }

                var eDate = document.getElementById('eDate-' + v);
                if (eDate) {
                    if (x === 'range' && eDate.value === '') {
                        eDate.classList.add('input-error');
                        error = true;
                    } else {
                        eDate.classList.remove('input-error');
                    }
                }
            }

            if (error) {
                event.preventDefault();
                return;
            }
            document.querySelectorAll('.loading-print').forEach(function (btn) {
                var loadingText = btn.getAttribute('data-bs-loading-text') || 'Loading...';
                if (!btn.getAttribute('data-original-text')) {
                    btn.setAttribute('data-original-text', btn.textContent);
                }
                btn.disabled = true;
                btn.textContent = '';
                var spinner = document.createElement('span');
                spinner.className = 'spinner-border spinner-border-sm';
                btn.appendChild(spinner);
                btn.appendChild(document.createTextNode(' ' + loadingText));
            });
        }
    });
}());
