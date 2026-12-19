# Mapping form data and layout to FHIR R4

These synthetic resources illustrate an exchange format. CARLOS still renders its own native packages. These examples have no connection to clinical records or write operations.

## A single series of three measurements

[Grip questionnaire](grip-questionnaire.json) defines a non-repeating group with the standard `list` control. [Grip response](grip-response.json) points to the same canonical URL and version. Its answers retain the same item identifiers and UCUM kilogram code `kg`.

| Item | Example | Meaning |
|---|---:|---|
| `dom1` | 10 kg | First measurement |
| `dom2` | 20 kg | Second measurement |
| `dom3` | 30 kg | Third measurement |
| `domAvg` | 20 kg | Read-only mean |

The mean of these inputs is exactly 20. A read-only item does not calculate the result. The calculation trigger, treatment of missing inputs, rounding and database precision need an agreed rule and server validation before a real installation. Never recalculate an imported answer on opening. This example covers only the dominant hand.

## A separate repeating visit table

[Visit questionnaire](visits-questionnaire.json) demonstrates one way to encode layout using the standard [item controls](https://hl7.org/fhir/R4/codesystem-questionnaire-item-control.html) and [SDC rendering guidance](https://hl7.org/fhir/uv/sdc/en/rendering.html#itemControl). The repeating group requests `gtable`. Each visit occupies one row. The three single-answer items request 25%, 25% and 50% of the table through the [SDC width extension](https://hl7.org/fhir/uv/sdc/en/StructureDefinition-sdc-questionnaire-width.html). A renderer may display the visits differently.

Use `htable` for choice questions with answer options as rows. Never introduce repetitions to obtain a visual effect. The single measurement series above remains a list. CARLOS controls exact spacing, keyboard behavior, legacy field bindings, provider permissions, print coordinates and any resulting chart updates.

## Carrying an optional CARLOS layout inside a Questionnaire

The [extended questionnaire](grip-layout-questionnaire.json) has its own example canonical URL. It uses the same four questions as the original. The response above still references the original questionnaire. The [draft extension definition](carlos-layout-extension.json) permits one optional, non-modifying extension on `Questionnaire`. The FHIR container is `extension[].valueAttachment`. Its `contentType` is `application/json` and `data` holds base64-encoded UTF-8 JSON. No external URL is needed.

The [decoded layout](grip-layout.json) contains a CARLOS-specific version number and the `pages` fragment of a native package. A grid has one row with four cells. Each `field.key` refers to an existing question by `linkId`. A renderer supporting this example would take the text, units and read-only setting from the question and place it in the corresponding cell. The only allowed style in this example is `paper`. There is no script, calculation, data binding or activation instruction in the attachment. The native CARLOS loader still requires a complete native package.

The ordinary `list` presentation remains meaningful if another renderer ignores the layout. A reader that claims support should report an invalid layout. If presentation is essential to interpretation or safe data capture, [SDC RenderingCriticalExtension](https://hl7.org/fhir/uv/sdc/en/StructureDefinition-sdc-rendering-criticalExtension.html) provides a separate **modifier**. Its `modifierExtension[].valueCanonical` identifies the required extension. SDC then requires `Resource.implicitRules` to link to the **SDC rendering-critical extension definition**. A reader unable to support the required extension should signal an error or warning and refrain from presenting the instance for end-user consumption or data capture. This optional example uses neither that modifier nor `implicitRules`.

## Reproduce and check the example

Run these commands at the CARLOS repository root with Python 3. The first checks the stored fixture offline. The second regenerates it after an intentional source change.

```sh
python3 scripts/native-form-fhir-example.py
python3 scripts/native-form-fhir-example.py --write
```

The script encodes the source as compact JSON, checks an exact byte round trip for that encoding, verifies the four ordered references and rejects 12 invalid fixtures. These include incorrect media types, external URLs, malformed or oversized content, unsupported versions, unrecognized styles and missing or duplicated references.

Other local checks performed for this example included the following.

- All five FHIR resources passed the [HL7 FHIR R4 JSON Schema](https://hl7.org/fhir/R4/fhir.schema.json) for their resource types using Ajv 8. Removing the resource type failed validation. The decoded layout is application data.
- The extension constraint evaluated to true for the fixture and false for a missing or incorrect media type, missing data or an external URL using fhirpath.js 6 with its R4 model.
- The CARLOS JavaScript definition validator accepted the decoded pages in a local test using the four matching native Grip Strength fields. Separate checks verified the original response reference, identifiers, units, read-only mean, example arithmetic, controls and total column width.

These checks cover structure and selected rules. They do not establish full profile or terminology conformance, cross-renderer fidelity or clinical suitability. This optional format is a teaching example. The [runtime](../standards.md) accepts the separate, required CARLOS layout contract.
