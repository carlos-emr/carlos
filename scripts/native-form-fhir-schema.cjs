/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

// Offline check. Obtain https://hl7.org/fhir/R4/fhir.schema.json separately.
// Run from a CARLOS checkout with dependencies installed from package-lock.json.
const fs = require('node:fs');
const path = require('node:path');
const Ajv = require('ajv');
const draft06 = require('ajv/dist/refs/json-schema-draft-06.json');

const BASE = 'https://carlos-emr.github.io/native-forms/';
const LAYOUT = BASE + 'StructureDefinition/native-layout';
const VERSION_ALGORITHM = 'http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm';
const ALGORITHM_SYSTEM = 'http://hl7.org/fhir/version-algorithm';
const CRITICAL = 'http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension';
const DEFINITION = path.resolve(__dirname, '../docs/native-forms/fhir/native-layout.json');
const decoder = new TextDecoder('utf-8', {fatal: true});

function check(condition, message) {
    if (!condition) throw new Error(message);
}

function read(file) {
    try {
        return JSON.parse(decoder.decode(fs.readFileSync(file)));
    } catch (error) {
        throw new Error(`${file}: ${error.message}`);
    }
}

function validators(schema) {
    check(schema.id === 'http://hl7.org/fhir/json-schema/4.0' && schema.$schema === draft06.$id,
        'Expected the HL7 FHIR R4 JSON Schema (draft-06)');
    // HL7 uses pre-Unicode regular expressions. Select each resource definition
    // directly so failures report its actual property instead of the root oneOf.
    const ajv = new Ajv({strict: false, unicodeRegExp: false});
    ajv.addMetaSchema(draft06);
    ajv.addSchema({$schema: schema.$schema, definitions: schema.definitions}, schema.id);
    return function validate(file, type) {
        const validator = ajv.getSchema(`${schema.id}#/definitions/${type}`);
        check(validator, `Missing R4 definition for ${type}`);
        const resource = read(file);
        check(resource?.resourceType === type, `${file}: expected ${type}`);
        check(validator(resource), `${file}: ${ajv.errorsText(validator.errors)}`);
        return resource;
    };
}

function checkLayout(resource) {
    check(resource.implicitRules === CRITICAL, 'Expected the SDC rendering-critical implicitRules link');
    const modifiers = resource.modifierExtension;
    check(Array.isArray(modifiers) && modifiers.length === 1 && modifiers[0]?.url === CRITICAL
        && modifiers[0].valueCanonical === LAYOUT && simpleValue(modifiers[0], 'valueCanonical'),
        'Expected one SDC modifier identifying the native layout');
    const layouts = resource.extension?.filter(entry => entry?.url === LAYOUT);
    check(layouts?.length === 1 && simpleValue(layouts[0], 'valueAttachment'),
        'Expected one native layout extension with a single attachment');
    const attachment = layouts[0].valueAttachment;
    check(attachment?.contentType === 'application/json' && !Object.hasOwn(attachment, 'url')
        && typeof attachment.data === 'string' && attachment.data.length > 0, 'Expected an inline JSON attachment');
    const bytes = Buffer.from(attachment.data, 'base64');
    check(bytes.toString('base64') === attachment.data, 'Invalid base64 layout data');
    const layout = JSON.parse(decoder.decode(bytes));
    check(layout?.format === 1, 'Unsupported native layout format');
    check(resource.extension.length === 2, 'Unexpected Questionnaire extensions');
    const algorithm = resource.extension.find(entry => entry.url === VERSION_ALGORITHM);
    check(algorithm && simpleValue(algorithm, 'valueCoding') && algorithm.valueCoding?.system === ALGORITHM_SYSTEM
        && algorithm.valueCoding.code === 'semver' && /^(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}$/.test(resource.version),
        'Expected a version algorithm (SDC sdc-2) using the CARLOS semver convention (SDC sdc-3)');
    check(Array.isArray(layout.template?.pages) && layout.template.pages.length > 0, 'Missing layout pages');
    checkOptions(resource.item, layout.template.id);
}

function checkOptions(items, form) {
    const pending = [...items];
    while (pending.length) {
        const item = pending.pop();
        for (const child of item.item ?? []) pending.push(child);
        const system = BASE + 'CodeSystem/' + form + '/' + item.linkId;
        for (const option of item.answerOption ?? []) {
            const choices = Object.keys(option).filter(key => /^_?value[A-Z]/.test(key));
            check(choices.length === 1 && choices[0] === 'valueCoding', 'Expected exactly one coded answer value');
            const coding = option.valueCoding;
            check(coding?.code && coding.system === system && coding.display,
                'Expected a local coded option with system and display (SDC sdc-base-1, sdc-base-2)');
        }
    }
}

function simpleValue(extension, valueKey) {
    // The R4 JSON schema permits multiple value[x] choices. FHIR allows one.
    return Object.keys(extension).every(key => ['id', 'url', valueKey].includes(key));
}

function inventory(roots) {
    const files = [];
    const packages = new Set();
    const historical = new Set(['questionnaire-5036.json', 'questionnaire-numeric.json']);
    for (const root of roots) {
        const dirs = fs.readdirSync(root, {withFileTypes: true})
            .filter(entry => entry.isDirectory() && !entry.name.startsWith('.'));
        check(dirs.length, `${root}: no package directories`);
        for (const {name} of dirs) {
            check(!packages.has(name), `Duplicate package directory ${name}`);
            packages.add(name);
            const assets = path.join(root, name, 'assets');
            const names = fs.readdirSync(assets).filter(file => /^questionnaire.*\.json$/.test(file));
            check(names.includes('questionnaire.json'), `${assets}: missing questionnaire.json`);
            for (const file of names) {
                files.push(path.join(assets, file));
                historical.delete(file);
            }
        }
    }
    check(!historical.size, `Missing historical questionnaire(s): ${[...historical].join(', ')}`);
    return {files, packageCount: packages.size};
}

function main([schemaPath, forms, rourke, ...extra]) {
    check(rourke && !extra.length,
        'Usage: node scripts/native-form-fhir-schema.cjs <fhir.schema.json> <carlos-forms> <carlos-forms-rourke>');
    const {files, packageCount} = inventory([forms, rourke]);
    const validate = validators(read(schemaPath));
    const definition = validate(DEFINITION, 'StructureDefinition');
    check(definition.url === LAYOUT && definition.fhirVersion === '4.0.1', 'Unexpected native layout definition');
    for (const file of files) {
        const resource = validate(file, 'Questionnaire');
        try {
            checkLayout(resource);
        } catch (error) {
            throw new Error(`${file}: ${error.message}`);
        }
    }
    console.log(`R4 JSON Schema passed for one StructureDefinition and ${files.length} Questionnaires `
        + `from ${packageCount} packages, including ${files.length - packageCount} alternate layouts. `
        + 'Checked CARLOS layout attachments and SDC markers. Full profile validation is separate.');
}

if (require.main === module) {
    try {
        main(process.argv.slice(2));
    } catch (error) {
        console.error(error.message);
        process.exitCode = 1;
    }
}
module.exports = {checkOptions};
