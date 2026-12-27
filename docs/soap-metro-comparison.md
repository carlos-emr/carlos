<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Preserving CARLOS SOAP contracts on Metro

**The CARLOS comparison covers 106 frozen cases and 125 additional HTTP cases on Metro.** The candidate runs Metro 4.0.5 for SOAP and CXF 4.1.9 for REST without wsdl4j, the JSR 110 API or the CXF SOAP runtime. It consumes the same 13 published WSDLs. This gives [#7432](https://github.com/carlos-emr/carlos/issues/7432) a path that avoids developing and maintaining a second WSDL provider.

The application POM, dependency lock and release wiring still use CXF SOAP and wsdl4j 1.6.3. The [candidate sources](../src/metro/java/io/github/carlos_emr/carlos/) compile only in the isolated comparison. Deploying the existing WAR does not enable Metro.

## What passed

Each server uses the same application classes and Tomcat 11 loopback harness. The CXF control must match the frozen release fixtures. The [EasyWSDL trial](soap-wsdl-provider.md) retains its exact checks. The first five rows are the frozen cases. The remaining cases compare the same requests against the running CXF control.

| Case | Passed | Checked behavior |
| --- | ---: | --- |
| Published WSDLs | 13/13 | Endpoint address, operations, message references, bindings and inline schemas |
| Successful SOAP calls | 76/76 | Status, selected headers, exact service and operation, request and response schema and XML |
| Faults | 8/8 | Rejection before invocation or declared login fault, status, code, text and detail |
| Anonymous REST requests | 3/3 | Same HTTP 401, selected headers and exact response bytes on the three CXF REST servers |
| XML profiles | 6/6 | All five supported profiles on `isAlive` and HTTP 400 before invocation for an unknown profile |
| WSDL query variants | 5/5 | Uppercase, mixed case, empty assignment, extra query parameter and trailing slash with the exact advertised address |
| Login transport | 6/6 | Trailing slash, ISO-8859-1 and UTF-16 text, absent action, WS-Addressing input action and mismatched action fault |
| Legacy arguments | 9/9 | Both login operations with reversed and nil-marked arguments, empty appointment ID, omitted and differently spelled booleans |
| Date inputs | 75/75 | Three operations, five profiles and five forms covering all six adapter-backed input fields |
| Populated responses | 30/30 | Six operations across all five profiles with synthetic dates, nested prescriptions, lists, character codes and escaped text |

[WireSchema](../scripts/ci/wsdl/metro/WireSchema.java) runs in a separate JDK process. It resolves each port operation to its WSDL messages, parts and global schema elements. A payload valid for another operation fails. Invalid inputs must fail validation. The [comparator](../scripts/ci/wsdl/metro/compare.py) independently compares XML structure, including element order, qualified names, QName references, values and fault text. It checks `Content-Type`, `X-Carlos-XML-Profile` and `Vary`. It accepts equivalent UTF-8 media type spelling. Only the ephemeral loopback authority is replaced in WSDL addresses.

The [additional HTTP probe](../scripts/ci/wsdl/metro/CompatibilityProbe.java) checks values **after** deserialization on both servers. A successful HTTP response with dropped arguments fails the comparison. For example, empty and whitespace-only appointment and measurement dates must bind to null. A date without a time must retain its local calendar date. An invalid nonempty date must fault before dispatch. The comparison checks those faults and the populated responses against CXF.

**Wire bytes still differ.** Metro adds a WSDL comment and changes XML declarations, namespace prefixes and serialization. None of the 13 WSDLs, 76 successful envelopes, eight faults or six profile bodies matched the control byte for byte. Reports retain exact comparisons for identifying consumers that compare raw bytes. The release fixtures have not changed.

The [independent client](../scripts/ci/wsdl/metro/clients/) generates and compiles Jakarta XML Web Services 4.0.3 ports once from the 13 unchanged repository WSDLs. For each server, one JVM uses the frozen WSDLs and overrides the endpoint. A second JVM loads the live `?wsdl` URLs and uses the advertised addresses after verifying them. Each run checks all 76 operations and both typed login faults. This test caught an optional login fault message that an XSD check permits but an existing caller can observe. These are regenerated consumers of the published contracts. They do not cover every third-party client binary.

## How the candidate works

- [MetroEndpoints](../src/metro/java/io/github/carlos_emr/carlos/webserv/MetroEndpoints.java) registers each exact SOAP path with and without a trailing slash before the CXF REST wildcard, checks the configured endpoint policies, and invokes Spring beans through their proxies. The harness supplies synthetic service instances and one resource per REST server. It replaces account lookup and audit storage. No clinical operation runs.
- [MetroSoapServlet](../src/metro/java/io/github/carlos_emr/carlos/webserv/MetroSoapServlet.java) reuses the endpoint switch, loopback check, body limits, XML profiles and paging headers. A JDK 25 scoped value binds the exchange during synchronous servlet dispatch. Additional checks cover populated JAXB character values, legacy drug and appointment ordering, document options, schedule cursors, a proxied request and early rejections.
- [MetroSoapHandler](../src/metro/java/io/github/carlos_emr/carlos/webserv/MetroSoapHandler.java) uses the shared restricted WSS4J UsernameToken configuration, CARLOS validator, audit budget and HTTP failure mapping. It validates document/literal inputs against the published inline schema. On validation failure, [MetroLegacyInputs](../src/metro/java/io/github/carlos_emr/carlos/webserv/MetroLegacyInputs.java) handles specific forms supported by the CARLOS readers. It validates dates through the same adapters as the service, then checks a detached copy against the full schema. JAXB binds the original request. The published schema stays unchanged.
- [Ontario clients](../scripts/ci/wsdl/metro/OntarioClients.java) use local HTTPS peers and synthetic credentials. The generated HCV and EDT ports use archived Ministry metadata. Metro reports unrecognized policy assertions, so the adapter applies WSS4J explicitly. The 37 exchanges cover both HCV ports, a populated validation result, all eight EDT operations (upload, download, submit, list, info, update, delete and getTypeList), typed and generic faults, MTOM, multiple attachments, timeouts, truncation, size limits, spill cleanup, recovery and four concurrent clients. The [fixture](../src/test/java/io/github/carlos_emr/carlos/integration/ebs/client/ng/EbsFixtureContracts.java) checks the logical business XML against the archived Ministry schemas, including headers, requests, responses and declared fault details. Five negative controls include the formerly empty HCV request and missing results.
- The [OLIS adapter](../src/metro/java/io/github/carlos_emr/carlos/integration/olis/soap/MetroOlisSoapClient.java) reuses CARLOS signing and credential handling. Four local exchanges verify mutual TLS, SOAPAction, signature verification by the peer, success, remote fault and oversized fixed-length and chunked responses. No Ministry system is contacted.

## Reproduce

Use Linux, Bash, Python 3.11 or newer, JDK 25 and the project's Maven settings. Build one fresh WAR with test classes. The first command also runs the CXF control and EasyWSDL suites. The scripts accept Maven options such as `-s path/to/settings.xml`.

```sh
scripts/ci/wsdl/run.sh
scripts/ci/wsdl/metro/run.sh
python3 -B scripts/ci/wsdl/metro/test_compare.py
```

The [runner](../scripts/ci/wsdl/metro/run.sh) prints its output directory under `target/metro/`. Inspect `libraries.txt`, the JVM logs and each server's `cases.tsv`, `compatibility.tsv` and synthetic request and response files. The `easy/` and `trial/` directories contain `comparison.tsv`. Startup, sequential request time and heap samples are single-run diagnostics. The runner deletes its temporary classes and libraries. Use `--report-only` only for investigating Metro HTTP differences. Baseline, generated client, transport and incomplete-run failures remain fatal.

The Maven PR workflow runs the strict comparison when the runtime or contract inputs change. The installed Ontario and BC package jobs continue to compare all 13 WSDLs from the release stack against the existing digests.

## Before switching the release

1. Assemble the Metro WAR with the real Spring application. Replace the CXF JAX-WS beans and placeholder web service context, register the Metro servlet, and connect the Ontario adapters to the configured production factories. Keep CXF REST. Verify startup failure for a missing contract and rollback to the existing WAR.
2. Run the complete database-backed suite, populated clinical DTOs, real account and audit integration, and both installed package profiles. Validate long lab uploads with the existing five-minute policy, concurrent request isolation and memory use for maximum-size requests and attachment batches. The candidate currently buffers an inbound envelope for bounded XML preflight.
3. Qualify the Ontario integrations in the authorized conformance environment, including the Ministry's actual signed and encrypted response variants and shared client lifecycle, and verify consumers with any byte-sensitive requirements. Keep strict installed checks for the release baseline until those requirements are resolved.
4. At cutover, update dependency checksums and lock, exclude the CXF SOAP modules and wsdl4j, and enforce their absence on the release and test paths. The current `--require-replacement` inventory targets the alternative CXF provider design and expects one JSR 110 implementation. Metro requires zero. Keep the two inventory policies separate.
