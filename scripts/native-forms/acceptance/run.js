/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

/**
 * Acceptance harness for the original and the migrated forms. FAKE patients and disposable databases only.
 *
 *   node run.js case F03 --program oscar19-5040 [--region ON] [--scenario first,second] [--no-print]
 *   node run.js wave A   --program oscar19-5040 [--region ON]
 *   node run.js plan F03|A|all --program stock-carlos [--region ON]   fixes the answers of the cases before any program runs them
 *   node run.js compare F03|A|all --first oscar19-5040 --second stock-carlos [--region ON] [--allow-setting sqlMode]
 *   node run.js source F03|A|all --first oscar19-5040 --program oscar-pro
 *   node run.js validate [--programs oscar19-5040,stock-carlos] [--wave A | --only F03,F53] [--partial]
 *   node run.js server start|stop|reset --program oscar19-5040 --region ON
 *   node run.js classify                       after a change of intended.json or of the two documents
 *   node run.js summary
 *
 * NF_ACCEPTANCE_CONFIG names a JSON file outside the repository with the addresses, databases and commands of the
 * programs and the evidence folder. The evidence holds licensed wording and stays outside the repository too. Its entry
 * "register" may name {"documents": [...], "rules": "..."} of forms whose corrections are kept elsewhere, like the Rourke records.
 * Use trusted local configuration and rule files. They supply the commands, SQL and regular expressions for the run.
 * Each installation needs a loopback HTTP or HTTPS URL. Registered form addresses must resolve to that same origin.
 * Exit status: 0 nothing unexplained, 1 a failed or missing case, 2 wrong use.
 */
const fs = require('node:fs');
const path = require('node:path');
const {parseArgs} = require('node:util');
const {execFileSync} = require('node:child_process');
const evidence = require('./evidence');
const {SCENARIOS} = require('./inputs');
const ALWAYS = [...SCENARIOS, 'untouched', 'history'];
const {entriesFor} = require('./typed');
const {visitsFor} = require('./visits');
const {workflows, addRegister, differenceIds, applyIntended} = require('./worklist');

function configuration() {
    const file = process.env.NF_ACCEPTANCE_CONFIG;
    if (!file) throw new Error('NF_ACCEPTANCE_CONFIG does not name a configuration file');
    const config = JSON.parse(fs.readFileSync(file, 'utf8')), repository = path.resolve(__dirname, '../../..');
    if (path.resolve(config.evidence).startsWith(repository + path.sep)) throw new Error('The evidence folder must be outside the repository');
    addRegister(config.register);
    return config;
}

const variantsOf = workflow => Object.entries(workflow.variants || {female: 'female'});
const regionsOf = (workflow, region) => (workflow.regions || ['ON', 'BC']).filter(r => !region || r === region);

/** Choice of the worklist by F number, wave letter or "all". */
function select(what) {
    const all = workflows().sort((a, b) => a.id.localeCompare(b.id));
    const chosen = !what || what === 'all' ? all : all.filter(w => what.split(',').some(x => x === w.id || x === w.wave || x === w.package));
    if (!chosen.length) throw new Error(`Nothing in the worklist matches ${what}`);
    return chosen;
}

/** Cases that must exist, from the worklist alone. A form that is absent or cannot be opened proves that with its inventory. */
function expectedCases(chosen, programs, region, known) {
    const cases = [];
    for (const workflow of chosen) for (const r of regionsOf(workflow, region)) for (const [variant] of variantsOf(workflow)) for (const program of programs) {
        const base = {workflow: workflow.id, region: r, variant, program}, inventory = known.get(evidence.caseKey({...base, scenario: 'inventory'}));
        if (known.has(evidence.caseKey({...base, scenario: 'source'}))) { cases.push({...base, scenario: 'source'}); continue; }
        cases.push({...base, scenario: 'inventory'});
        if (inventory && (inventory.status === 'absent' || inventory.status === 'blocked')) continue;
        for (const scenario of [...ALWAYS, ...entriesFor(workflow, r).map(e => `typed-${e.name}`), ...visitsFor(workflow, r).map(v => `visit-${v.name}`)]) cases.push({...base, scenario});
    }
    return cases;
}

function serve(config, program, region, verb) {
    const command = config.programs[program].regions[region][verb];
    if (!command) throw new Error(`${program} ${region} has no command to ${verb}`);
    for (const line of [].concat(command)) execFileSync('bash', ['-c', line], {stdio: 'inherit', env: {...process.env, NODE_OPTIONS: ''}});
}

function prepare(config, id, region) {
    const {Database} = require('./database'), {alignment} = require('./fixtures'), program = config.programs[id], site = program.regions[region];
    const db = new Database(site.database), statements = alignment(db, region, site.patients, program.provider);
    db.run(statements.join(';\n') + ';');
    console.log(`${site.database.name}: ${statements.length} statements aligned the FAKE patients, clinician and clinic`);
}

async function execute(config, chosen, options) {
    const {createProgram} = require('./programs'), {Runner} = require('./runner'), {Database} = require('./database');
    const harness = evidence.harnessDigest();
    let failed = 0;
    for (const region of options.region ? [options.region] : ['ON', 'BC']) {
        const forms = chosen.filter(w => regionsOf(w, region).length);
        if (!forms.length) continue;
        const program = createProgram(options.program, config, region);
        const databases = Object.values(config.programs).filter(p => p.regions[region]).map(p => new Database(p.regions[region].database));
        const tables = workflow => databases.map(db => {
            const table = workflow.table || db.query('SELECT form_table t FROM encounterForm WHERE form_name = ' + require('./database').literal(workflow.label))[0]?.t;
            return {columns: table ? db.columns(table) : {}, child: workflow.children ? db.columns(workflow.children[0].table)[workflow.children[0].value] : null};
        });
        await program.signIn();
        try {
            const runner = new Runner({program, root: config.evidence, tables, harness, only: options.scenario ? options.scenario.split(',') : null, print: !options['no-print']});
            for (const workflow of forms) for (const [variant, patient] of variantsOf(workflow)) {
                const start = Date.now();
                if (!program.browser.isConnected()) await program.signIn();   // one crashed page must not end the other forms
                if (options.planOnly) { failed += await runner.plan(workflow, variant, program.site.patients[patient]); continue; }
                try { failed += (await runner.run(workflow, variant, program.site.patients[patient])).filter(r => r.status === 'fail' || r.status === 'blocked').length; }
                catch (error) { failed++; console.log(`stopped ${workflow.id}/${region}/${variant}: ${error.stack}`); }
                console.log(`        ${workflow.id} ${workflow.label} ${region} ${variant}: ${((Date.now() - start) / 1000).toFixed(0)} s`);
            }
        } finally { await program.close(); }
    }
    return failed;
}

/** Source comparison for a program of the configuration that has no installation. */
function readSources(config, chosen, options) {
    const {sourceEvidence} = require('./source'), {Database} = require('./database'), harness = evidence.harnessDigest();
    const [first, second] = [options.first, options.program].map(id => ({id, ...config.programs[id]}));
    for (const region of options.region ? [options.region] : ['ON', 'BC']) {
        const menu = new Map(new Database(first.regions[region].database).query('SELECT form_name n, form_value v FROM encounterForm').map(r => [r.n, r.v]));
        for (const workflow of chosen.filter(w => regionsOf(w, region).length)) {
            const address = menu.get(workflow.label);
            const starts = workflow.sources || [...address ? [path.basename(address.split('?')[0])] : [], ...[workflow.direct, ...workflow.pages || []].filter(Boolean).map(p => p + '.jsp')];
            const e = sourceEvidence({root: config.evidence, workflow, region, variant: variantsOf(workflow)[0][0], starts, first, second, reason: second.unavailable, harness});
            console.log([e.status, evidence.caseKey(e), `${(e.sources || []).length} files`, `${e.findings.filter(f => f.kind === 'different').length} differ`, `${e.findings.filter(f => f.check === 'source-control').length} control names differ`].join('\t'));
        }
    }
    return 0;
}

function validate(config, options) {
    const known = new Map(evidence.readAll(config.evidence).filter(i => i.evidence).map(i => [evidence.caseKey(i.evidence), i.evidence]));
    const programs = (options.programs || Object.keys(config.programs).join(',')).split(',');
    const expected = options.partial ? [] : expectedCases(select(options.only || options.wave), programs, options.region, known);
    const {problems, totals} = evidence.validate(config.evidence, expected, {differenceIds: differenceIds()});
    problems.forEach(p => console.log(`${p.at}: ${p.problem}`));
    console.log(JSON.stringify({...totals, problems: problems.length}));
    return problems.length;
}

function summary(config) {
    const rows = new Map();
    for (const {evidence: e} of evidence.readAll(config.evidence)) {
        if (!e) continue;
        const key = [e.workflow, e.label, e.region, e.variant, e.program].join('\t'), row = rows.get(key) || {};
        row[e.status] = [...row[e.status] || [], e.scenario];
        rows.set(key, row);
    }
    for (const [key, row] of [...rows].sort()) console.log(key + '\t' + Object.entries(row).map(([s, list]) => `${s}: ${list.sort().join(' ')}`).join('\t'));
}

async function main() {
    const {values: options, positionals: [verb, what]} = parseArgs({allowPositionals: true, options: Object.fromEntries([
        ...['program', 'region', 'scenario', 'first', 'second', 'programs', 'wave', 'only', 'allow-setting'].map(n => [n, {type: 'string'}]), ...['no-print', 'partial'].map(n => [n, {type: 'boolean'}])])});
    const config = configuration();
    if (verb === 'case' || verb === 'wave') return execute(config, select(what), options);
    if (verb === 'plan') return execute(config, select(what), {...options, planOnly: true});
    if (verb === 'compare') {
        const {compare} = require('./compare');
        let failed = 0;
        for (const w of select(what)) for (const r of regionsOf(w, options.region)) for (const [v] of variantsOf(w)) {
            failed += compare(config.evidence, w, r, v, options.first, options.second, {harness: evidence.harnessDigest(), allowed: (options['allow-setting'] || '').split(',')}).filter(e => e.status === 'fail').length;
        }
        return failed;
    }
    if (verb === 'source') return readSources(config, select(what), options);
    if (verb === 'validate') return validate(config, options);
    if (verb === 'classify') { console.log(`${evidence.classify(config.evidence, applyIntended)} files changed`); return 0; }
    if (verb === 'summary') return summary(config);
    if (verb === 'server') { if (what === 'prepare') prepare(config, options.program, options.region); else serve(config, options.program, options.region, what); return 0; }
    console.error(fs.readFileSync(__filename, 'utf8').split('\n').slice(20, 41).join('\n'));
    process.exitCode = 2;
    return 0;
}

if (require.main === module) main().then(failed => { process.exitCode ||= failed ? 1 : 0; }).catch(error => { console.error(error.message); process.exitCode = 2; });

module.exports = {expectedCases, select, variantsOf, regionsOf};
