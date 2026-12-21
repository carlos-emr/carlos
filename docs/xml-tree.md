# CARLOS XML tree

CARLOS reads, edits and writes XML through its own small, ordered tree in
`io.github.carlos_emr.carlos.utility.xml.tree`. It replaced JDOM2 in 2026.08
([#5482](https://github.com/carlos-emr/carlos/issues/5482)). The text it writes
is a stored-data contract: flowsheets, report templates, archived rows, exports
and SOAP requests keep the same bytes they had under JDOM 2.0.6.1.

## When to use the tree, and when not to

| Need | Use |
| --- | --- |
| Read XML, change it, write it back; build XML by hand; keep attribute order, CDATA, comments and processing instructions where they were | The tree: `XmlUtils.createSecureXmlTreeParser()`, `XmlDocument`, `XmlElement`, `toXml(XmlFormat)` |
| Read XML into a W3C DOM, run a transform or schema validation, or hand a DOM to a library | The secure factories in `XmlUtils` (`createSecureDocumentBuilderFactory()` and the others) |
| Stream through a large document | The JDK's StAX or SAX parser, created from a secure factory |

The JDK DOM is not a substitute for the tree when the output text matters. It
returns attributes sorted by name, so a stored document written through it loses
the order its author gave, and `MeasurementTemplateFlowSheetConfig` then fails to
find the exact `<flowsheet xmlns="flowsheets.oscarehr.org"` text it removes. A
flowsheet would load empty, with no error.

## Parsing

```java
XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
XmlDocument document = parser.parse(inputStream); // or a Reader
XmlElement root = document.getRootElement();
```

The parser is the JDK's own SAX parser, taken from
`SAXParserFactory.newDefaultInstance()` and never from a provider found on the
class path (`XmlTreeParserSecurityUnitTest.shouldUseTheJdkParser_notADiscoveredProvider` pins this). It builds the tree from SAX
content and lexical events. Its protections:

- **Every `DOCTYPE` is refused**, before any entity is resolved.
- **External general and parameter entities and external DTDs are never loaded.**
- **XInclude is off.** An `xi:include` element stays an ordinary element.
- **Secure processing is on**, so the JDK limits apply: 200 attributes per
  element, element depth 100, 100,000 entity references per document.
- **Nothing is printed to `stderr`** when a document is refused.
- **Fail closed.** `new XmlTreeParser()` throws `IllegalStateException` if the JDK
  cannot apply any of these. There is no unprotected parser.

A refused document throws `org.xml.sax.SAXParseException` with the line and
column; an encoding the JDK does not know throws `UnsupportedEncodingException`;
a name, namespace or value the tree refuses throws `IllegalArgumentException`.
XML content is never logged: log the exception class, line and column only.

A byte stream honours its declared encoding and any byte-order mark, as before.
Text that comes just before an empty CDATA section becomes a CDATA node, as it
did under JDOM, so `<i>x<![CDATA[]]>y</i>` is written back as
`<i><![CDATA[x]]>y</i>`.

## Writing

`toXml(XmlFormat)` on an `XmlElement` or an `XmlDocument` is the only code path
from a tree to text (`XmlTreeWriter` is package-private). `XmlFormat.raw()` adds
nothing; `XmlFormat.pretty()` indents. `withExpandedEmptyElements()` writes
`<a></a>` for an empty element, and `withLiteralSupplementaryCharacters()` writes
characters above U+FFFF as themselves.

### The output contract

The rules below are normative. A change to any of them changes stored and
transmitted documents.

1. A document starts with `<?xml version="1.0" encoding="UTF-8"?>` and CRLF,
   whatever encoding the source declared. In `raw` the top-level nodes follow with
   no separator and one CRLF ends the document. In `pretty` a CRLF follows each
   node. An element written alone has no declaration and no trailing line break.
2. A start tag is `<`, the qualified name, namespace declarations, then
   attributes in list order. The element's own namespace is declared first, unless
   that prefix is already bound to that URI in scope (`xmlns=""` is written only
   when a non-empty default namespace is in scope). Every other binding the
   element declares, or its attributes need, that is not already in scope follows,
   ordered by prefix (`String.compareTo`). The `xml` prefix is never declared.
3. An empty element is `<a />`, or `<a></a>` with expanded empty elements. An
   element whose only content is an empty text node is `<a></a>` in `raw` and
   `<a />` in `pretty`.
4. Text escapes `<`, `>` and `&`, turns LF into CRLF and writes CR as `&#xD;`.
   Quotes, apostrophes, tabs and other characters are written as they are.
5. An attribute value is escaped as text, plus `"` as `&quot;`, LF as `&#xA;`,
   CR as `&#xD;` and TAB as `&#x9;`.
6. A character above U+FFFF is `&#x` plus the lower-case hexadecimal code point
   plus `;`, in text and attributes, unless literal supplementary characters are
   requested.
7. CDATA, comments and processing instructions are written verbatim: `<![CDATA[`
   text `]]>`, `<!--` text `-->`, `<?target data?>` or `<?target?>`. There is no
   escaping and no line-end conversion.
8. `pretty` indents two spaces per level with CRLF line breaks. Consecutive text
   and CDATA nodes form a run, trimmed of space, TAB, CR and LF at its two ends
   only; a run with nothing left is dropped. An element whose remaining content is
   one run is written on one line; otherwise every run and every other node
   (element, comment, processing instruction) has its own line, one level deeper.
   `xml:space="preserve"` makes the element and its descendants write as `raw`;
   `xml:space="default"` returns to `pretty`. Any other value, another letter case
   or a `space` attribute in no namespace changes nothing.
9. **TrAX output-escaping switches.** A processing instruction whose target is
   exactly `javax.xml.transform.disable-output-escaping` or
   `javax.xml.transform.enable-output-escaping` is never written. It turns escaping
   off or on for the text, attribute values and namespace declaration URIs that
   follow: they are written exactly as stored, with no entities, no character
   references, no line-end conversion and literal supplementary characters. The
   output need not be well-formed. Names, CDATA, comments and other instructions
   are unaffected. Escaping is on at the start of every `toXml` call. A switch
   inside an element reaches its descendants but not its later siblings. An
   element whose content is only switches is not empty. The parser keeps both
   switches as ordinary processing instructions. Any other target, including
   `Disable-output-escaping` in another letter case, is an ordinary instruction.
   In `pretty`, a switch is never part of a run and gets its own line; a run that
   follows a switch that changed the state is written on that same line.

Examples, in the order the contract pins them (`\r\n` is CRLF):

| Input | Format | Output |
| --- | --- | --- |
| parse `<r a="1"/>`, document | raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<r a="1" />\r\n` |
| parse `<flowsheet xmlns="flowsheets.oscarehr.org" name="n" zeta="1" alpha="2" xmlns:x="urn:x" x:b="3"/>`, root | raw | `<flowsheet xmlns="flowsheets.oscarehr.org" xmlns:x="urn:x" name="n" zeta="1" alpha="2" x:b="3" />` |
| element `t`, text `a<b>c&d"e'f` + LF + `g` + CR + `h` | raw | `<t>a&lt;b&gt;c&amp;d"e'f\r\ng&#xD;h</t>` |
| element `t`, attribute `v` of the same text | raw | `<t v="a&lt;b&gt;c&amp;d&quot;e'f&#xA;g&#xD;h" />` |
| `x` with children `y` (no content) and `z` (`setText("")`) | raw | `<x><y /><z></z></x>` |
| the same | pretty | `<x>\r\n  <y />\r\n  <z />\r\n</x>` |
| `c` holding `XmlCdata("a]]")` then `XmlText("x]]>y")` | raw | `<c><![CDATA[a]]]]>x]]&gt;y</c>` |
| `<r xml:space='preserve'> <a xml:space='default'> <b/> </a> </r>` | pretty | `<r xml:space="preserve"> <a xml:space="default">\r\n    <b />\r\n  </a> </r>` |
| `r[D, "<a>"]`, `D` the disable switch | raw | `<r><a></r>` |
| `r[E, "<a>"]`, `E` the enable switch | raw | `<r>&lt;a&gt;</r>` |
| `r[instruction "javax.xml.transform.Disable-output-escaping", "<a>"]` | raw | `<r><?javax.xml.transform.Disable-output-escaping?>&lt;a&gt;</r>` |
| `r[k[D, "<k>"], "<a>"]` | raw | `<r><k><k></k>&lt;a&gt;</r>` |
| `r[D, k[E, "<k>"], "<a>"]` | raw | `<r><k>&lt;k&gt;</k><a></r>` |
| `r[D]` | raw, and raw with expanded empty elements | `<r></r>` |
| `r[D, "<a>"]` | pretty | `<r>\r\n  <a>\r\n</r>` |
| `r[E, "<a>"]` | pretty | `<r>\r\n  \r\n  &lt;a&gt;\r\n</r>` |
| `r[D, D, "<a>"]` | pretty | `<r>\r\n  \r\n  \r\n  <a>\r\n</r>` |
| parse `<?javax.xml.transform.disable-output-escaping?><z a='&lt;'>&lt;z&gt;</z>`, document | raw | `<?xml version="1.0" encoding="UTF-8"?>\r\n<z a="<"><z></z>\r\n` |
| the same, the root alone | raw | `<z a="&lt;">&lt;z&gt;</z>` |
| parse `<r><?javax.xml.transform.disable-output-escaping?>&lt;p&gt;<?javax.xml.transform.enable-output-escaping x?>&lt;q&gt;</r>`, root | raw | `<r><p>&lt;q&gt;</r>` |
| the same | pretty | `<r>\r\n  <p>\r\n  &lt;q&gt;\r\n</r>` |

The complete set of cases is in `XmlTreeWriterUnitTest` and the golden files.

## Tree semantics worth knowing

- Lists the tree returns are unmodifiable snapshots in document order. Find
  content by index or by identity (`==`), never by `equals`: leaf nodes are records,
  so two `XmlText("a")` are equal.
- `getChild(name)`, `getChildren(name)`, `getChildText(name)` and
  `removeChildren(name)` look in **no namespace**; the two-argument forms compare
  the namespace URI only, never the prefix. `getDescendants(name)` matches any
  namespace.
- `getAttributeValue(name)` finds an attribute in no namespace. A prefixed
  attribute such as `xml:space` is not found by its local name. Namespace
  declarations are never attributes.
- `setAttribute(name, value)` replaces in place when the name exists and appends
  otherwise.
- A refused name, namespace or character throws `IllegalArgumentException`; a
  `null` attribute value throws `NullPointerException`. `saveRule` in
  `Flowsheet2Action` answers the first with HTTP 400, and that behaviour is kept.
- An element that already has a parent cannot be added elsewhere until it is
  `detach()`ed.
- A document with no root throws `IllegalStateException("Root element not set")`
  from `getRootElement()` and `getContent()`.

## Threading

Nothing in a tree is thread-safe, and neither is `XmlTreeParser`. Create a parser
and its trees where they are used. **Never store an `XmlDocument`, an `XmlElement`
or an `XmlTreeParser` in a static field or in a field of a shared (Spring
singleton) object.** `JdomRemovalPolicyUnitTest.shouldHoldNoXmlTreeNode_inAField`
fails the build on a single-line field in `src/main/java` (outside the tree package) that
is declared `private`, `protected`, `public` or `static` (after any same-line annotations;
`final` may follow) and whose type is or contains one of those three types, generic holders such
as `Map<String, XmlDocument>` included. It does not see a package-private field (including one declared only `final`), a
declaration split over several lines or a JSP `<%! %>` declaration, so a reviewer checks those by
hand. `XmlNamespace`, the leaf
records, `XmlAttribute` and `XmlFormat` are immutable and may be shared.

## How equivalence with JDOM was proven

The writer, the node model and the parse failures were frozen from JDOM 2.0.6.1
before any caller was ported, and then checked a second way.

1. **Goldens, taken from the unmodified JDOM code.** `src/test/resources/xml/tree-parity/`
   holds the exact text each caller produced for fixed synthetic inputs (flowsheet
   exports and rule saves, measurement exports, report templates saved twice, archived
   rows). `XmlGoldens.assertMatches` in
   `src/test/java/io/github/carlos_emr/carlos/test/xml/XmlGoldens.java` compares
   them. A golden is never edited to make a test pass: a difference is a defect in
   the new code.
2. **A differential test, run until the dependency was removed.**
   `XmlTreeJdomParityUnitTest` ran JDOM and the tree side by side over every XML
   file in the source tree, 3,000 generated trees, 20,000 generated documents with
   escaping switches, 50,000 generated text-and-CDATA documents and the listed edge
   cases (parse failures, limits, encodings, namespaces). It passed on its last
   run, in the commit that removed JDOM, and was deleted with the jar because it
   cannot compile without it.
3. **Unit tests that stay.** `XmlTreeWriterUnitTest` (the output contract),
   `XmlTreeParserUnitTest` (document order, text and CDATA nodes, parse failures,
   encodings), `XmlTreeParserSecurityUnitTest` (the protections above),
   `XmlElementUnitTest`, `XmlDocumentUnitTest` and `XmlCharactersUnitTest`, plus the
   caller tests that compare against the goldens (`FlowsheetXmlTextUnitTest`,
   `Flowsheet2ActionRuleSaveXmlIntegrationTest`, `ReportTemplateStoredXmlUnitTest`).
   `ArchiveDeletedRecordsXmlUnitTest` pins the archived row XML byte for byte.

Output that is allowed to differ from JDOM's is limited to server log lines that
print the exception from a failed parse or a refused value (now
`SAXParseException` and `IllegalArgumentException`), the CDS ruleset
fingerprint, an identity value rather than output, which included the JDOM jar,
and line endings when a site set the `org.jdom2.output.LineSeparator` system
property, which JDOM read and nothing reads now. See the
[2026.08 release notes](release-notes-2026.08.md).

## Never add JDOM back

JDOM is banned: the `ban-obsolete-jdom` enforcer execution in `pom.xml` fails the
build on `org.jdom:jdom2` anywhere in the dependency graph, and
`JdomRemovalPolicyUnitTest` fails on a reference to the library's package in
`src/main/java`, `src/main/webapp` (JSPs included) or `src/test/java`, on the
dependency in `pom.xml` and on any mention in `dependencies-lock.json`. It does not
read `src/main/resources`. Use the tree. If it lacks something a
caller needs, add the smallest method and pin its output with a test; the package
documentation explains why it stays small. The history and the reason for an
ordered tree rather than the DOM are in [JDOM2 removal](jdom2-maintenance.md).
