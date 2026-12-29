/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
(function () {
  'use strict';

  const config = document.getElementById('cs-config');
  const data = config.dataset;
  if (data.oceanScript === 'true') {
    window.section = 'chartspace';
  }

  // Keep the JSP's dotted label names in maps until the whole tree is built.
  function labelDictionary(entries) {
    const labels = Object.create(null);
    for (const [key, value] of entries) {
      labels[key] = value instanceof Map ? labelDictionary(value) : value;
    }
    return labels;
  }

  function readLabels() {
    const labels = new Map();
    for (const element of config.querySelectorAll('[data-label]')) {
      const path = element.dataset.label.split('.');
      const key = path.pop();
      let group = labels;
      for (const section of path) {
        if (!group.has(section)) group.set(section, new Map());
        group = group.get(section);
      }
      group.set(key, element.textContent);
    }
    return labelDictionary(labels);
  }

  document.addEventListener('DOMContentLoaded', function () {
    window.ChartSpace.init({
      contextPath: data.contextPath,
      demographicNo: data.demographicNo,
      chartContext: data.chartContext,
      carlosRx: data.carlosRx === 'true',
      appointmentNo: data.appointmentNo,
      template: data.sample ? {sample: data.sample, from: data.from} : null,
      widgetCatalogue: JSON.parse(data.catalogue),
      layout: JSON.parse(data.layout),
      widgetKeys: JSON.parse(data.widgetKeys || '{}'),
      expandOnHover: data.expandOnHover === 'true',
      canEdit: data.canEdit === 'true',
      templateUrl: data.contextPath + '/encounter/chartspace/template?from=echart',
      editorScript: data.editorSrc,
      editorIntegrity: data.editorIntegrity,
      canSaveClinic: data.canSaveClinic === 'true',
      layoutSource: data.layoutSource,
      layoutCustomised: data.layoutCustomised === 'true',
      // The versions of the stored layouts this page shows; a save sends its own back (basedOn).
      layoutVersions: {provider: data.layoutVersion, clinic: data.clinicLayoutVersion},
      legacyBoxes: JSON.parse(data.legacyBoxes || '{}'),
      ocean: {
        configured: data.oceanConfigured === 'true',
        shown: data.oceanShown === 'true',
        host: data.oceanHost,
        jquery: data.jquerySrc,
        jqueryIntegrity: data.jqueryIntegrity,
        loader: data.loaderSrc,
        loaderIntegrity: data.loaderIntegrity
      },
      photo: {canWrite: data.canWrite === 'true'},
      headerValues: JSON.parse(data.headerValues),
      i18n: readLabels()
    });
  });
})();
