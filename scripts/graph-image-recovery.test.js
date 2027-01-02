/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const EXTERNAL_RECOVERY = {
    'rx/chartDrugProfile.jsp': {
        starterName: 'chart.graphRecovery',
        scriptPath: '/js/chartDrugProfile.js',
    },
    'carlosrx/chartDrugProfile.jsp': {
        starterName: 'chart.graphRecovery',
        scriptPath: '/js/chartDrugProfile.js',
    },
    'lab/CA/ON/labValuesGraph.jsp': {
        starterName: 'lab.graphRecovery',
        scriptPath: '/js/lab/labValuesGraph.js',
    },
};

for (const page of Object.keys(EXTERNAL_RECOVERY)) {
    const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp', page), 'utf8');
    const inlineScript = source.match(/<script data-carlos-graph-recovery>([\s\S]*?)<\/script>/)?.[1];
    let runRecovery;
    if (inlineScript) {
        runRecovery = (document) => vm.runInNewContext(inlineScript, {document});
    } else if (Object.hasOwn(EXTERNAL_RECOVERY, page)) {
        const {starterName, scriptPath} = EXTERNAL_RECOVERY[page];
        const escapedStarter = starterName.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        const escapedPath = scriptPath.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
        assert.match(source, new RegExp(`data-start="${escapedStarter}"`), `${page} must register its image failure recovery`);
        assert.match(source, new RegExp(`<carlos:script src="${escapedPath}"`),
            `${page} must load its graph recovery script`);
        const externalScript = fs.readFileSync(path.join(__dirname, '../src/main/webapp', scriptPath.slice(1)), 'utf8');
        runRecovery = (document) => {
            let starter;
            const carlosPage = {
                start(name, fn) {
                    if (name === starterName) starter = fn;
                },
                on() {}
            };
            vm.runInNewContext(externalScript, {
                document,
                window: {location: {reload() {}}, carlosPage},
                carlosPage
            });
            assert.equal(typeof starter, 'function', `${page} must register the ${starterName} starter`);
            starter();
        };
    } else {
        assert.fail(`${page} must register its image failure recovery`);
    }
    for (const [name, complete, naturalWidth, initiallyHidden] of [
        ['pending image', false, 0, true],
        ['cached failure', true, 0, false],
        ['healthy image', true, 1000, true]
    ]) {
        test(`${page}: ${name} preserves recovery for subsequent image errors`, () => {
            const warning = {hidden: true};
            let onError;
            const image = {complete, naturalWidth, addEventListener(event, listener) {
                assert.equal(event, 'error');
                onError = listener;
            }};
            runRecovery({getElementById(id) {
                return id === 'measurementGraph' ? image : id === 'graphUnavailable' ? warning : null;
            }});
            assert.equal(warning.hidden, initiallyHidden);
            assert.equal(typeof onError, 'function');
            onError();
            assert.equal(warning.hidden, false);
        });
    }
    test(`${page}: missing recovery markup raises an explicit error`, () => {
        assert.throws(() => runRecovery({getElementById() {return null;}}),
            /Graph recovery markup is missing/);
    });
}
