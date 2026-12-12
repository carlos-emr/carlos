/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// The editor is also loaded as a standalone page or as a fragment of an open chart.
if (typeof window.carlosChartContext === 'undefined') {
    window.carlosChartContext = document.currentScript.dataset.chartContext;
}
var Colour = document.currentScript.dataset;
