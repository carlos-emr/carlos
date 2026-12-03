# HAPI HL7 v2 upgrade and XML entity hardening (issue #5414)

CARLOS EMR read HL7 v2 messages with HAPI HL7 v2 (`ca.uhn.hapi`) **1.0.1**, a 2010 release. That
parser followed external entities and external DTDs. This note records what was found, what was
changed, and what was and was not verified. It covers `ca.uhn.hapi` only; HAPI FHIR
(`ca.uhn.hapi.fhir`) is a separate dependency on its own version line.

No real patient data, credentials or sensitive files were used. Every message, file and server in
the tests is synthetic and local.

## Result

| | Before | After |
|---|---|---|
| `hapi-base` and `hapi-structures-v22`, `v23`, `v231`, `v25`, `v26` | 1.0.1 (vendored in `local_repo/`) | **2.6.0** from Maven Central, one `hapi-hl7.version` property |
| External general entities, external parameter entities, external DTD | followed (file read, HTTP request) | not loaded |
| `DOCTYPE` in HL7 XML reaching CARLOS code | accepted | refused by `Hl7XmlMessageValidator` before HAPI parses it |
| Transitive `xercesImpl` 2.12.2, `xml-apis` 1.4.01, `commons-cli` 1.0 | on the classpath | gone (the JDK's built-in JAXP parser is used); `joda-time` excluded |

## Where HL7 XML enters CARLOS

HAPI parses XML in one place that CARLOS reaches: `GenericParser` in
`integration.hl7.handlers.PhsStarHandler.init(String)`. `GenericParser` picks the XML parser when
the text looks like HL7 v2 XML, and the pipe parser otherwise.

| Code | HAPI call | Reads XML? |
|---|---|---|
| `PhsStarHandler.init` | `GenericParser.parse` for pipe text, `BoundedHl7XmlParser.parse` for XML (#6494) | **Yes**, if the message is XML |
| 17 lab handlers in `lab.ca.all.parsers` (CML, CLS, MDS, GDML, Spire, IHA, IHAPOI, MEDITECH, PATHL7, Epsilon, Excelleris Ontario, TrueNorth, Alpha, BioTest, CDL, HHS EMR, default) | `PipeParser.parse` | No: `PipeParser` never reads XML |
| `MEDITECHHandler.getXML`, `PATHL7Handler.getXML` | `DefaultXMLParser.encode` | No: encodes a message to XML, parses nothing |
| `HL7A04Data`, `OmpO09Builder` | `PipeParser.encode` / builders | No: build outbound messages |
| Upload handlers `MEDITECHHandler`, `IHAPOIHandler`, `IHAHandler`, `DefaultHandler`, `ExcellerisOntarioHandler`, `PATHL7Handler`, `PathNet.Connection` | CARLOS's own `InboundXmlLimits.newDocumentBuilder` (the `XmlUtils` factory plus explicit limits, #6494) | Yes, but not HAPI: already hardened (`disallow-doctype-decl`) |

**How untrusted input reaches `PhsStarHandler`.** The `PHS` lab type is chosen by the lab upload
route:

- *Manual upload* (`InsideLabUpload2Action`): any user holding `_lab` write privilege can post
  `type=PHS` with a file. The upload popup does not list PHS, and its free-text "Other" box is not
  submitted, but the action takes any registered handler name from the `type` parameter.
- *Signed lab interface* (`LabUpload2Action`): the type comes from the registered upload key, so
  only a sender holding a key configured as `PHS` reaches it.

So the input is attacker-controlled only by an authenticated user with lab-write rights or by a
holder of a PHS interface key. It is not reachable anonymously. Whether the content of a local
file can be read back through a CARLOS page or response was **not** established (the unfixed
library loads the file into its parsed DOM, but the re-encoded pipe message did not carry it); do
not read this as a demonstrated disclosure. It is an unsafe-parser finding with an authenticated
entry point.

## What changed

### 1. HAPI HL7 v2 1.0.1 to 2.6.0 (all six artifacts together)

2.6.0 (February 2025) is the latest release. HAPI 2.x sets `external-general-entities`,
`external-parameter-entities` and `load-external-dtd` to false. It does **not** forbid the
`DOCTYPE` itself, which is why the validator below exists.

The vendored 1.0.1 artifacts under `local_repo/ca/uhn/` (including the unused `v21` and `v24`
structure jars, which were never in the `pom.xml`) are removed. There is no other copy of `ca.uhn.hapi`
in the repository. `dependencies-lock.json` is regenerated: the six HAPI entries move to 2.6.0 with
new integrity hashes, and `commons-cli`, `xercesImpl` and `xml-apis` drop out.

`hapi-base` 2.x declares `joda-time` 2.1, which no class in `hapi-base` or any `hapi-structures`
module uses and whose time zone data dates from 2012; it is excluded.

### 2. `Hl7XmlMessageValidator` (defence in depth)

HAPI 2.6.0 still parses a `DOCTYPE` and expands the internal entities it declares. Measured on
2.6.0: a six-level "billion laughs" message took 1.2 s, and the cost grows exponentially with every added level.
`Hl7XmlMessageValidator.requireNoDocumentType(parser, message)` parses an XML message first with
the project's hardened SAX parser (`XmlUtils.createSecureSAXParserFactory()`), which rejects any
`DOCTYPE` outright. `PhsStarHandler.init` calls it before `GenericParser.parse`. Whether the text is
XML is decided by the same `Parser.getEncoding` call HAPI itself makes, and pipe messages are not
inspected (a result value may legitimately say `<!DOCTYPE`). The exception text is fixed and never
echoes the message.

### 3. Behaviour that HAPI 2.x changes, and how the code keeps it the same

An API-compatible build is not a behaviour-compatible one. Every lab handler was run over every
fixture and a set of synthetic messages on both HAPI versions, and the results were compared
(see Verification). That found four things beyond the compile errors:

1. **Missing repetitions are `RuntimeException`s now.** 1.0.1 threw a checked `HL7Exception` for
   `getORDER_OBSERVATION(7)` on a message with two; 2.6.0 throws a `RuntimeException` caused by one.
   A `catch (HL7Exception)` that still compiled would silently stop catching it. The 14 handler
   blocks that wrapped such lookups now catch `RuntimeException` and call
   `Hl7Utils.rethrowUnlessHl7AccessFailure`, so they still answer with an empty value and other
   runtime failures stay visible. `CLSHandler`'s five public accessors declared
   `throws HL7Exception`; they now convert back with `Hl7Utils.unwrapHl7AccessFailure`.
2. **Generic-message segment names differ, and results would have been dropped.**
   `IHAHandler` and `DefaultGenericHandler` find the nth request as `"OBR" + n`. HAPI 1.0.1 folded
   adjacent same-type segments into repetitions only for the first run of a type; 2.x folds every
   run. With 2.x names, `CC63171.hl7` (requests 19 and 20 are back to back) reported 20 requests
   instead of 21, with no error. `GenericSegmentNames` rebuilds the 1.0.1 names from the message,
   and the handlers use it; their results on the sample labs are unchanged.
3. **Numbered Terser paths.** 1.0.1 could not resolve `/.OBR2-14-1`, so
   `IHAHandler.getRequestDate(i)` always returned the message date for every request after the
   first. 2.x resolves it (by its own names) and would have started storing a different date.
   The message date is now returned explicitly, so the stored value is unchanged.
4. **v2.3 `PID-5` is a repeating field in 2.x.** `getPatientName()` became an array; the call sites
   use `getPatientName(0)`, the first repetition, as before. `ExtraComponents.getComponent` returns
   `Variable` instead of `Varies`.

### 4. Differences that remain, by design

These are what the comparison still shows, none of them in clinical field values:

- **TX values lose trailing blanks; they keep leading blanks.** HL7 v2 defines trailing blanks in
  `TX` as insignificant and leading blanks as significant. 1.0.1 did the reverse. In the sample
  data the only effect is Epsilon's `Clinical History: ` now reading `Clinical History:`.
- **HL7 2.4 and 2.5.1 messages are accepted as generic messages.** There are no 2.4 or 2.5.1
  structure jars, so 1.0.1 refused such a message with an `HL7Exception` and the factory fell back
  to a `null` handler. 2.x parses it as a generic message, so `DefaultGenericHandler`,
  `HHSEmrDownloadHandler` and `IHAHandler` now read it. The version-specific handlers still reject
  it, now with a `ClassCastException` that `Factory` already catches.
- **`getXML()` on the MEDITECH, PATHL7 and IHAPOI handlers** now writes
  `<?xml version="1.0" encoding="UTF-8"?>` and no newline after it. Nothing in CARLOS calls it.
- **`SpireHandler.getZDSName` / `getZDSResultStatus`** return an empty string where they returned
  `null` for an absent field; the only caller encodes both identically.
- **Outbound `OMP^O09` (prescription QR)** encodes exactly as before apart from the timestamp and
  the build stamp. The `ADT^A04` builder changed only its `PID-5` accessor (item 4 above).

### 5. Pre-existing quirks left as they are

The goal was no change in what labs show, so two oddities of the generic handlers are preserved
and noted here for a separate change: only the first `NTE` after a request or result is reachable
when later ones follow in a run; and `IHAHandler.getOBRComment` returns field 3 of whatever segment
follows a request that has no `NTE`.

## Verification

| Check | Result |
|---|---|
| Lab, HL7, HRM and appointment-archive tests (1,855 tests) before and after | 1,855 passed, 0 failed, both times |
| Dependency lock check, clean compile, checkstyle | pass |
| Differential run: every public getter of 17 handlers x 83 messages (5 CML, CLS, 2 Epsilon, MEDITECH, IHAPOI, Excelleris/PATHL7 archives and synthetic ORU in HL7 2.2 to 2.6), about 176,000 observations on each version | identical except the items listed above |
| New tests (below) fail on the vulnerable 1.0.1 baseline and when the fix is removed | confirmed by mutation |

New tests:

- `HostileHl7Xml` (test support): synthetic hostile messages, a disposable marker file and a
  loopback HTTP observer. No public service is contacted.
- `HapiHl7XmlParserHardeningUnitTest`: HAPI itself, with none of CARLOS's checks in front. For an
  external file entity, an external HTTP entity, an external parameter entity, an external DTD and a
  file read through a parameter entity, parsing either rejects or reads the message without the
  external part: no request reaches the observer and the marker never appears. A control shows the
  observer does see a parser left at its defaults. Fails on 1.0.1.
- `Hl7XmlMessageValidatorUnitTest`, `PhsStarHandlerXmlBoundaryUnitTest`: the guard, the handler
  boundary (no record touched), and that valid XML and pipe messages are still read.
- `GenericSegmentNamesUnitTest`: the 1.0.1 naming rules and the 21-request regression.
- `Hl7UtilsUnitTest`, `HapiAccessFailureFallbackUnitTest`: the access-failure helpers, the handler
  fallbacks and the TX behaviour.

## Not verified

- Remote exploitability and disclosure through a CARLOS response were not established (see above).
- Real lab messages from production senders were not available. Coverage is the repository
  fixtures plus synthetic messages; a sender whose messages rely on one of the 1.0.1 behaviours
  listed under "Differences that remain" would see that difference.

## JDK XML limits (issue #6494)

Standalone Xerces left the class path in #5466, so every parse here now runs on the JDK's own
parser, and a parser that is not told otherwise takes its limits from
`$JAVA_HOME/conf/jaxp.properties`. JDK 25 counts every predefined reference (`&amp;`, `&lt;`,
`&gt;`, `&quot;`, `&apos;`) in the whole document against `jdk.xml.maxGeneralEntitySizeLimit` and
`jdk.xml.totalEntitySizeLimit`, 100,000 each. Clinical text full of `&`, `<` and `>` reaches that:
an HRM narrative is unbounded, a lab batch sent as escaped text rather than CDATA escapes every
result, and HAPI's own XML parser (`XMLUtils.parse`, `DocumentBuilderFactory.newInstance()`) uses
the defaults whatever CARLOS's validator accepted.

`InboundXmlLimits` (`utility`) states the limits beside each parse, as the CDS readers do
([`cds-xml-providers.md`](cds-xml-providers.md)):

| Limit | Value | Why |
|---|---|---|
| `jdk.xml.maxGeneralEntitySizeLimit`, `jdk.xml.totalEntitySizeLimit` | `0` (none) | With the `DOCTYPE` refused the only entities are the five one-character references: they cannot expand, and their number grows only with the source. `applyTo` refuses a parser that accepts a `DOCTYPE`. |
| `jdk.xml.maxElementDepth` | 100 | JDK 25 default, stated so a changed `jaxp.properties` or JDK does not move it |
| `jdk.xml.elementAttributeLimit` | 200 | JDK 25 default; `xmlns` declarations count |
| `jdk.xml.maxXMLNameLimit` | 1,000 | JDK 25 default. A non-namespace-aware parse limits the whole qualified name; a namespace-aware one limits prefix and local name separately |

It is used by `HRMReportParser.unmarshal` (the JAXB SAX source), `Hl7XmlMessageValidator`, the
lab upload handlers in the table above and `PathNet.Connection`. `PhsStarHandler.init` parses XML
with `BoundedHl7XmlParser`, a `DefaultXMLParser` whose DOM comes from the validator's limited
builder; `GenericParser` builds its XML parser itself and cannot be given another.

Headroom, measured on JDK 25 (Ubuntu 26.04 OpenJDK 25.0.5.1) with the repository fixtures and
synthetic samples. Before is the JDK default, after is `InboundXmlLimits`:

| Input | Depth | Attributes | Longest name | References | Before | After |
|---|---|---|---|---|---|---|
| 42 demo HRM reports | 7 | 2 | 27 | 0 | read | read |
| 6 Excelleris ON wrapper files (up to 2.1 MB) | 2 | 3 | 13 | 0 | read | read |
| HAPI XML for an ORU^R01, 3 OBX | 7 | 1 | 25 | 28 | read | read |
| Demo HRM report, narrative of 100,000 / 100,001 / 1,000,000 escaped characters | 7 | 2 | 27 | as stated | read / **refused** / **refused** | read |
| Lab batch, 2,000 escaped messages of 20 OBX (5.8 MB) | 2 | 3 | | 362,000 | **refused** | read |
| Same batch in CDATA (4.6 MB) | 2 | 3 | | 0 | read | read |
| HAPI XML for an ORU^R01, 11,111 / 12,000 OBX of escaped text | 7 | 1 | | 100,000 / 108,001 | read / **refused** by `GenericParser` | read |

Only the reference count was reached by input of a realistic shape; depth, attributes and names
stay finite and far above anything these formats produce.

**How a refusal surfaces.** Parser messages quote the document, so none is logged or shown.
`InboundXmlLimits.exceededLimit` reads the JDK message code (`JAXP00010001` to `JAXP00010007`) and
`describe` gives fixed text such as `the XML parser limit jdk.xml.maxElementDepth (100)`. Nothing
is half read:

| Path | Outcome of a file or message past a limit |
|---|---|
| HRM (`HRMReportParser.parseReport`) | `null` and the failure in the error list; log `HRM report refused: it exceeds …`. A schema or well-formedness failure logs fixed text without the limit |
| PHS/STAR (`PhsStarHandler.init`) | `HL7Exception` `HL7 XML message rejected: it exceeds …` before any record is touched; the upload handler logs `PHS/STAR message refused: it exceeds …`, cleans the upload and rethrows |
| PATHL7, Excelleris ON, IHA, MEDITECH, IHAPOI | no message routed; `<type> lab file refused: it exceeds …`; the handler's failure result (MEDITECH and IHAPOI also clean the upload, as for any failure) |
| `DefaultHandler` | as above, and the refused XML is no longer read a second time as pipe-delimited text |
| PathNet | `Retrieve` answers `null`, which rejects the batch; `PathNet batch refused: it exceeds …` |

Problems found and fixed in the same code: `PhsStarHandler.init` logged every message it read
(patient data; it now logs the control id only); HRM and PathNet log lines echoed parser and
schema messages or the report's path; the default DOM error handler printed `[Fatal Error]` with
the parser's message to standard error; and `MEDITECHHandler.parseXml` passed the file's text to
`DocumentBuilder.parse(String)`, which takes a URI, so no MEDITECH XML file could be read.

A HAPI quirk met while testing: `XMLParser.getVersion` finds `MSH.12` under the prefix of the first
`xmlns…="urn:hl7-org:v2xml"` match on the line, so a root that declares other namespaces before
HL7's hides the version from HAPI. CARLOS does not change this.

Out of scope here: the CDS readers (#5845), HTML-to-PDF (`XhtmlDom`, see
[`html-pdf-rendering.md`](html-pdf-rendering.md)), OLIS (removed) and eForm ZIP import (not XML).

Tests at and past each limit: `InboundXmlLimitsUnitTest`, `HRMReportParserXmlLimitsUnitTest`,
`BoundedHl7XmlParserUnitTest`, `PhsStarHandlerXmlBoundaryUnitTest`, `LabUploadXmlLimitsUnitTest` and
`ConnectionXmlLimitsUnitTest`. With the callers reverted to the previous code, 22 of the 31 tests in
the HRM, PHS/STAR, lab upload and PathNet classes fail.

On an installed package, `scripts/inbound-xml-limits-playwright-checks.js` (core tier, Ontario)
drives the HL7 Lab Upload popup and the HRM viewer. Its six steps:

- An Excelleris ON batch with 120,000 escaped characters is stored whole, and a PHS/STAR HL7 v2
  XML message with 100,001 is read.
- An HRM report whose narrative has 150,000 escaped characters opens whole.
- Each of the three nested past depth 100 is refused, stores and shows nothing, and the server log
  names `jdk.xml.maxElementDepth` and nothing from the document.

`scripts/inbound-xml-limits.test.js` pins its synthetic input. The deliberate refusals are listed
in `scripts/lib/server-log-baseline.tsv`, which also explains the PHS/STAR lines that
`lab-hapi-hl7` provokes with its `DOCTYPE` messages (#5414).

Run on Ubuntu 26.04 against the 2026.09.0~snapshot32 packages built from this change, all six
steps pass. With the eleven changed classes compiled from the previous code and swapped into that
install, all six fail: the batch reads "Invalid lab", the PHS/STAR message fails to upload, the
report shows "HRM report not found". None of the nested documents is logged with the limit named
in fixed text. The lab parser printed `[Fatal Error]` to standard error with the archived upload's
file name and the parser's message. PHS/STAR logged `Unexpected error.`, and HRM appended the
parser's `JAXP0001000x` message to `HRM JAXB parse error`.

## Adding code that parses HL7

- Text from outside CARLOS that may be XML goes through `Hl7XmlMessageValidator` before any
  `GenericParser` or `DefaultXMLParser.parse`, and XML is parsed with `BoundedHl7XmlParser`, not
  HAPI's own XML parser. The lab handlers use `PipeParser`, which never reads XML.
- Inbound clinical XML that CARLOS parses itself uses `InboundXmlLimits` (a builder from
  `newDocumentBuilder`, or `applyTo` on a reader), and a failure is logged through
  `exceededLimit`/`describe`, never with the parser's message.
- Do not look repetitions up by HAPI's generic-message names; ask for the repetition by index, or
  use `GenericSegmentNames`.
- Around a typed HAPI accessor that can miss, catch `RuntimeException` and call
  `Hl7Utils.rethrowUnlessHl7AccessFailure`, not `HL7Exception` alone.
- Keep the six `ca.uhn.hapi` artifacts on the single `hapi-hl7.version` property.
