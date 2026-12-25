# FHIR definitions and faithful native screens

A package carries a [FHIR R4 Questionnaire](https://hl7.org/fhir/R4/questionnaire.html) with a **required CARLOS layout**. The core Questionnaire gives each input a stable identity and type. The layout tells CARLOS where to put it and which approved components to use. The Java host still controls access, data loading, validation, writes, side effects and printing. The form uses the authenticated chart session and the original route.

Clinical approval remains separate. A valid resource can still display the wrong wording, put an answer in the wrong column or fail to preserve a historic record. See the [page-by-page comparison](visual-parity.md) and [per-form requirements](specifications.md).

## CARLOS specification v1

A new definition declares the exact [CARLOS native Questionnaire profile](fhir/native-questionnaire.json) in the FHIR R4 [Meta.profile](https://hl7.org/fhir/R4/resource.html#Meta) array. CARLOS uses the versioned canonical to select the rules for reading the whole definition before decoding its layout. The only supported version is **1.0.0**. The server resolves it locally. It never downloads instructions from a package URL.

| Value | Purpose |
|---|---|
| `meta.profile[0]` ending in `\|1.0.0` | Selects the CARLOS v1 specification for every primary and alternate Questionnaire. |
| `Questionnaire.version` | Identifies this release of the individual form. It must equal the package manifest release, such as `2.0.2` for Rourke 2020. |
| `Questionnaire.url` | Identifies this form and presentation independently of the release. |
| `format` inside the attachment | Chooses the layout encoding. v1 requires layout format 1. |
| `manifest.json` and the clinical ledger | Bind exact bytes to an approved release and recorded visit. A profile declaration provides no authority to install, read or write. |

This is a versioned FHIR profile. The exact-one rule and the closed set of supported elements are CARLOS requirements. An unversioned canonical, a second profile, a duplicate profile, a different namespace or a different version fails installation. A release number, filename, SDC marker or recognized layout cannot substitute for the declaration. The server checks all alternate presentations, even if the clinician opens only the primary one. A failed definition must never switch a saved visit to another edition.

To publish an update, retain the complete old package, increment the individual release, generate each Questionnaire, verify the package and approve the new manifest digest separately. Preserve the old ledger entries. A frozen server inventory identifies the previously issued packages by exact manifest digest, form and release after all file checks. These definitions predate profile declarations. Only an explicit historical lookup, with a different active digest in a format 2 catalogue, may use one of these definitions. A new installation or a current root must supply v1. A captured visit may use its own archived bytes when the current definition is unavailable. Editing any file, recomputing a manifest or adding a catalogue entry cannot grant that exception. Never rewrite an archive or add the profile to a stored visit.

## What travels in the Questionnaire

| Location in the resource | Meaning |
|---|---|
| `url`, `version`, `language`, `title`, `copyright` | Edition and release identity, visible title and rights. The namespace is a project identifier. No network resolution is required. All current resources are experimental drafts. |
| `item[]` | An ordered group per page, or a display item for an information-only page. Its text is the page label. |
| `item[].item[].linkId` | The existing binding key, unique within the resource. Each key occurs once as a question. A mirrored input in the layout refers to the same key. |
| Question `type`, `required`, `readOnly`, `maxLength`, `answerOption` | Semantic and answer constraints. Numeric precision, date format, empty choices and native control grouping are preserved in the layout. Each legacy radio flag stays a separate Boolean, with the original exclusivity rules. Never coerce a blank to false when loading history. |
| Question `text` | Verified standalone wording when available. Screen text remains in its reviewed location. Some input meanings rely on a row heading and a visit column together. |
| `extension` with the CARLOS native-layout URL, `valueAttachment.data` | Base64-encoded UTF-8 JSON, with media type `application/json`, following the [CARLOS layout extension definition](fhir/native-layout.json). The renderer creates approved components and applies bounded presentation properties. The package cannot supply script, a stylesheet, raw HTML, a fetch URL or event handlers. |
| `artifact-versionAlgorithm` and `answerOption.valueCoding.system` | Every current package declares semantic versioning. Every coded choice has a project URI scoped to its form and linkId. Codes preserve the existing stored values. Older R4 packages remain readable. |
| `modifierExtension[0]` and `implicitRules` | The HL7 SDC rendering-critical marker. CARLOS rejects resources that omit or change these markers or declare extra modifiers. |

The following fragment separates the specification version from the rendering requirement. The ordinary extension carries the layout. The modifier identifies which ordinary extension must be understood.

```json
{
  "meta": {
    "profile": ["https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0"]
  },
  "implicitRules": "http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension",
  "modifierExtension": [{
    "url": "http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension",
    "valueCanonical": "https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout"
  }]
}
```

[SDC 4.0.0 Rendering Critical Extension](https://hl7.org/fhir/uv/sdc/en/StructureDefinition-sdc-rendering-criticalExtension.html) is an HL7 trial-use extension on FHIR R4. Its definition requires the reference in `implicitRules`. A receiver unable to support the identified extension should warn and refrain from end-user presentation and data capture. The [FHIR extension rules](https://hl7.org/fhir/R4/extensibility.html) explain why modifiers require special handling. The CARLOS payload, project canonicals and controls are local conventions. They require an implementation in the receiving renderer.

The [SDC rendering guide](https://hl7.org/fhir/uv/sdc/en/rendering.html) and [rendering profile](https://hl7.org/fhir/uv/sdc/en/StructureDefinition-sdc-questionnaire-render.html) support useful portable hints such as item control, orientation, width, media and styled text. They do not specify every legacy control position, toolbar, print rectangle or visit interaction. The initial CARLOS format uses a closed subset of R4 with the required project layout. Additional SDC extensions require explicit support and tests. The [optional synthetic example](examples/README.md) illustrates the separate case where losing a layout hint is safe.

## Inspect the actual screen data

For [Rourke 2017](https://github.com/carlos-emr/carlos-forms-rourke/blob/6eaf92d4b97bdfc32ecc1fd0df931f6353db48a2/rourke-2017/assets/questionnaire.json), run the following from the Rourke repository. It reads no patient data and makes no network requests.

```sh
python3 - <<'PY'
import base64, json, pathlib
q = json.loads(pathlib.Path('rourke-2017/assets/questionnaire.json').read_bytes())
url = 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout'
attachment = next(e['valueAttachment'] for e in q['extension'] if e['url'] == url)
assert attachment['contentType'] == 'application/json'
layout = json.loads(base64.b64decode(attachment['data'], validate=True))
assert q['meta'] == {'profile': ['https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0']}
print(q['title'], q['version'], q['meta']['profile'][0])
print(layout['geometry']['navigation'])
print(len(layout['geometry']['pages']))
print(layout['presentation']['layout'])
print(layout['screen']['textCounters']['c_birthRemarks'])
print(next(x for g in q['item'] for x in g.get('item', []) if x['linkId'] == 'c_birthRemarks'))
PY
```

In layout format 1, `template.pages[].items[]` is an ordered tree of grids, rows, cells, text, controls, mirrors, images and actions. A field node's `key` matches its Questionnaire `linkId`. The corresponding `template.fields` entry supplies page, control and native display metadata. `presentation.layout` sets bounded sheet dimensions, font and toolbar placement. `presentation.labels` maps JSON Pointers to localized messages. `screen.accessibleNames` uses references to visible text. `screen.textCounters` gives print allowances that warn without clipping historical text. Optional `rules` and `scoring` carry the supported calculations and completion policy.

### Screen geometry and interaction

The [v1 layout schema](../../src/main/resources/native-forms/spec/v1/layout.schema.json) defines the shared, declarative screen vocabulary (superseding the earlier retired `geometry.schema.json` draft). Forms with custom layout embed the layout definition inside the required layout attachment. The corresponding authoring JSON stays aligned with the compiled bundle, and the compiler rejects discrepancies before projecting the verified layout into the view.

| Part | Host behaviour |
|---|---|
| `navigation` | A tab strip with a combined view, or rows of page links. The host binds each number to an approved destination. Packages supply the labels and order. |
| `pages[].items` | A tree of table cells, rows, text and approved components. Bounded sizes, spacing, colours, rules and shared row heights define the visual layout. |
| `field` and `mirror` | Every answer occurs exactly once on its declared page. A mirror shares the original value and access rules. It has no separate request parameter. |
| `suggestions` | Optional text completions, including separate labels and values. A datalist permits free text. A closed choice uses FHIR answer options. |
| `caption`, `icon`, `image`, `notice` | Reference links, measured values, calendar buttons, approved package images and read-only information. The renderer uses CARLOS calendar and dialog components. |
| `bulk`, `multi`, `imports` | Positions for actions defined by the verified workflow. Missing, duplicate or misplaced actions fail validation. Data cannot register a new action. |

[DefaultPackageCompiler](../../src/main/java/io/github/carlos_emr/carlos/form/engine/compiler/DefaultPackageCompiler.java) and [NodeCompiler](../../src/main/java/io/github/carlos_emr/carlos/form/engine/compiler/NodeCompiler.java) check the layout at install time. [FormPageAssembler](../../src/main/java/io/github/carlos_emr/carlos/form/engine/web/FormPageAssembler.java) supplies the verified model. The shared [view renderer](../../src/main/webapp/js/native-form/view.js) and [page navigation module](../../src/main/webapp/js/native-form/pages.js) build the screen. Java controllers and services retain authority over validation, permissions, clinical updates and persistence.

The Questionnaire transports the layout. The entire reviewed package is still needed for an installation, including referenced images, clinical PDFs, print coordinates, workflow, rights and checksums. A resource cannot choose a database table, grant permissions, trigger automatic imports or install host behavior. Package inventories are evidence for review. They never authorize SQL. No new service, session sharing, remote code or activation switch is required.

## Author, install and preserve history

1. Author the readable layout in the package source files. Review the labels, keyboard order, units, conditional behavior, accessible names, print placement, untouched fields and source-specific variants. Preserve the clinical titles, keys and inherited licences. Increment the release before generating the signed-off artifact.
2. Run the [package verification tool](../../scripts/native-forms/pack.py) and [schema checker](../../scripts/native-forms/schema_check.py) on the two data worktrees. Review any changed package artifacts and rebuild every affected manifest digest separately in the host catalogue. Tooling intentionally cannot approve a release.
3. At installation [QuestionnaireReader](../../src/main/java/io/github/carlos_emr/carlos/form/engine/compiler/QuestionnaireReader.java) and [DefaultPackageCompiler](../../src/main/java/io/github/carlos_emr/carlos/form/engine/compiler/DefaultPackageCompiler.java) reconstruct and validate the form definition from the verified package. They require the compatibility projection, names, components and bindings to agree, and reject unknown behavior, extra modifiers, missing projections and discrepancies before displaying the form.
4. Schema checks use [JSON Schema Draft 2020-12](https://json-schema.org/draft/2020-12) for project files and HL7's separate draft-06 R4 schema for resources. Java enforces cross-file constraints, duplicate rejection, size limits and the host capability set. Screen tests, storage tests and live comparisons have separate purposes.
5. Apply the [native ledger migration](../../database/mysql/migration/common/V1.0.59.100__native_form_ledger.sql) through the standard CARLOS database migrations before opening a candidate. Verify both supplemental tables and transactional storage. Run the [staging checks](implementation.md#reproduce-the-qualification-stage) on a synthetic installation. In format 2 the active digest must match exactly. Preserve prior digests and archive trees for historical selection. Keep the archived files available beside the active root.
6. Keep the existing clinical store. Loading the Questionnaire creates no answers, rewrites no records and converts no OSCAR rows. The source-specific Walk 5036 layout and unnumbered Rourke numeric page layout have separate resource identifiers. The directory name `rourke-2000` does not change the chart label **Rourke**.

This work does not add a general FHIR endpoint or change the existing DSTU3 integration. A future exchange of answers can use [QuestionnaireResponse](https://hl7.org/fhir/R4/questionnaireresponse.html) with the versioned canonical and scoped mappings. Any such mapping must preserve source, patient, author, row, revision, blank versus absent answers and linked records. It requires separate clinical and interoperability testing.

## Reproduce the static checks

Supply the two checked-out repositories as FORMS and ROURKE. Run from CARLOS after building `target/classes` (the earlier first-engine scripts `native-form-questionnaire.py`, `native-form-specifications.py`, `native-form-fhir-schema.cjs`, and `native-form-fhir-example.py` were retired along with `form/structured`).

```sh
python3 -m unittest discover -s scripts/native-forms -p 'test_*.py'
python3 scripts/native-forms/pack.py check "$PACKAGE_DIR"
lib=$(echo target/carlos-*/WEB-INF/lib)
java -cp "target/classes:$lib/*" io.github.carlos_emr.carlos.form.engine.catalog.VerifyFormsMain check "$PACKAGE_DIR"
```

The [release validation log](evidence/hl7-2026.08.json) covers each of the 67 Questionnaires against R4, SDC Advanced Rendering and the CARLOS v1 profile. Both StructureDefinitions were also checked against R4. Six additional presentations cover the original Walk instructions, unmarked Walk, HOME FAST, Risk Assessment and patient SF-36 records, and the alternate original Rourke layout. The host preserves approved pre-SDC archives. All new exports include the version algorithm.

Run the [offline HL7 validation procedure](fhir/validation.md) to repeat all 203 checks. The [release evidence](evidence/hl7-validation.json) records exact resource digests, counts and limitations for Rourke 2017 and BC-AR 2020. The full catalogue has separate [R4, SDC and CARLOS validation evidence](evidence/hl7-2026.08.json). External terminology validation, independent exchange and clinical release decisions remain separate.
