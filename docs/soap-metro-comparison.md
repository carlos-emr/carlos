<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# CARLOS SOAP and REST compatibility

The WAR uses Spring MVC 7.0.11 for SOAP, REST and OAuth. Spring owns the application services, transaction advice and credentials. The SOAP dispatcher calls the existing service proxies, with JAXB for payload binding and WSS4J for UsernameToken checks. Metro is limited to tests. CXF, wsdl4j, Jersey, HK2 and JAX-RS (`jakarta.ws.rs`) have been removed from both the application and test dependencies. See [provider and packaging checks](soap-wsdl-provider.md).

## Incoming requests

[web.xml](../src/main/webapp/WEB-INF/web.xml) maps each of the 13 SOAP endpoints with and without a trailing slash. [SoapEndpoints](../src/main/java/io/github/carlos_emr/carlos/webserv/SoapEndpoints.java) publishes the [existing WSDLs](../src/main/resources/wsdl/published/) and delegates to the Spring beans. SystemInfo remains loopback-only. Login issues tokens. The 11 data services require a WS-Security UsernameToken. The servlet applies the endpoint switch, input limits and XML profiles before routing the request through an isolated Spring MVC `DispatcherServlet`. Each route resolves to a `SoapEndpoint` that serves the WSDL and validates the request before `SoapOperations` invokes the mapped service method. Request state is scoped to one synchronous servlet invocation.

A `wsdl` query flag selects the packaged contract. The handler sets only the service address on a request-local copy. The host and public port come from the servlet container, so deployments must restrict accepted hosts and trust forwarded values only from their own proxies. The address is metadata for the requesting client. It never selects a server-side connection. For POST requests, the normalized Content-Type selects the SOAP 1.1 reader. Authorization is independent of that header.

The three Spring WebMVC REST applications in [applicationContextREST.xml](../src/main/resources/applicationContextREST.xml) retain their own isolated `DispatcherServlet` surfaces, resources, authentication and representation providers. Session clients use `/ws/rs/*`, OAuth-protected services use `/ws/services/*`, and OAuth initiation, authorization and token exchange use `/ws/oauth/*`. The servlet runs authentication before Spring WebMVC reads application data. The session and OAuth JSON date rules remain separate.

For XML requests to `POST /rx/prescribe`, `CompatibilityJaxbProvider` reads each `<drug>` inside the client’s collection wrapper in order. The same parser limits apply across the whole request. Malformed XML, an unexpected item type or a null entry rejects the entire list before the prescription service runs. Individual fields retain JAXB’s existing conversion behavior.

## Reproducing the checks

Run from the repository root with JDK 25, Maven and Python 3.11 or later. Use an empty Maven build directory for a release check.

```sh
bash scripts/ci/wsdl/run.sh
```

To repeat just the packaged replay after Maven has built a WAR and compiled tests, run `bash scripts/ci/wsdl/metro/run.sh`. The report and diagnostic captures are under `target/metro/comparison.*/`. The comparison uses loopback listeners, generated test clients, synthetic records and test credentials. It does not call an external clinical service.

### HTTP replay

The replay exercises the service servlets on local Tomcat with synthetic service implementations. It omits the application-wide filters. In a full deployment, `ResponseSanitizationFilter` can replace an HTTP 500 SOAP fault with an HTML error page. The typed fault checks below apply at the servlet boundary.

The [reference fixtures](../src/test/resources/wsdl/) contain synthetic responses captured with CXF before removal, including the additional HTTP cases from [b9733d3](https://github.com/carlos-emr/carlos/commit/b9733d38947c47576af76fd85384ce46e9ec577f). The replay reads WSDL content from the unchanged published files and verifies the original request digests. It never records the current server's output as the expected response. Fixture changes require independent contract evidence.

| Cases | What the gate checks |
|---|---|
| 13 WSDL requests | Service addresses and XML content, including QName references |
| 76 operations | Request and response payloads against the published schemas, status and exact operation dispatch |
| 8 SOAP faults | Login faults, token errors, malformed XML, unknown operations, invalid namespace and numeric input |
| 3 REST requests | Exact anonymous response bytes, status, media type and profile headers |
| 6 XML profiles | Five accepted profiles and an unknown-profile rejection |
| 125 additional requests | Metadata query forms, trailing slash, SOAPAction, character encodings, arguments, dates and populated responses |

The 231 comparisons check HTTP status and headers. XML comparisons preserve names, namespaces, element order and significant text. Prefix choices, WSDL indentation and equivalent XML charset spellings can differ. Raw byte matches are reported separately. Ten additional invalid input cases must fail before service invocation. The Java model tests also regenerate WSDLs from the annotated implementors to detect schema drift hidden by static WSDL publication.

Separate dispatch checks exercise `uploadGammaDynacare` with populated fields in both WSDL order and the [Postman collection](postman-soap-collection.json) order (`file_name`, `oscar_provider_no`, `contents`). The handler reorders only a validation copy for this legacy case. The checks verify all three bound values and reject malformed or duplicate fields before dispatch.

The replay JVM uses UTC to match the timestamps in the frozen responses. Separate HTTP checks exercise date-only values in all 31 top-level date arguments. A date without an offset denotes midnight in the server’s timezone. An explicit offset is preserved. The checks also require a complete SOAP fault if the chosen XML profile cannot represent a schedule code or document status.

A [separate client process](../scripts/ci/wsdl/metro/clients/) generates ports with Metro 4.0.3 from the frozen WSDLs. It calls every operation and catches both declared login faults, first with frozen metadata and again using the running server's WSDL URLs. Service implementations in the replay are synthetic to avoid patient data and database writes. Resource-specific, authorization and persistence tests remain separate.

## Outgoing Ontario requests

The comparisons below used the editions listed in the table. The Ministry publishes current EBS, HCV and MCEDT specifications in its [OHIP publications index](https://www.ontario.ca/page/ohip-publications-medical-claims-and-health-card-validation).

| Contract | Offline evidence |
|---|---|
| EBS v3.0, pp. 15–17 | The IDP request uses SOAP 1.1 over HTTPS with the empty WSDL action, mandatory Security header, UsernameToken and ten-minute timestamp. The peer verifies the signature over the body, timestamp, UsernameToken, EBS and IDP headers. |
| HCV v4.0 and MCEDT v3.0 | The clients exercise both HCV ports and all eight EDT operations. The peer checks business headers, requests, responses and declared faults with the [selected test schemas](#testing-mcedt-and-hcv). Tests exercise MTOM uploads, multiple downloaded files, signed and encrypted responses, timeouts and cleanup. |
| [OLIS SOAP and HL7](security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md) | A local HTTPS peer verifies the client certificate, SOAPAction, signature over the SOAP body and timestamp, and HL7 payload. The peer returns a Latin-1 success with empty HTTP parameters, a SOAP fault, an unsupported media type and a response missing the HL7 payload. Fixed-length and chunked replies at the configured byte limit are accepted. One extra byte triggers a local Server fault. |

HCV and MCEDT check mandatory SOAP headers after verifying a response. A mandatory header that the client cannot process for its own role or the next SOAP actor results in a `MustUnderstand` fault. MCEDT uploads declare binary transfer encoding for the MTOM root and every attached file.

For MCEDT downloads the first MIME part is the SOAP envelope. The HTTPS transport tests cover quoted and unquoted `start` identifiers, including a stale identifier. The decoder ignores this parameter while preserving the boundary and `start-info`.

OLIS connects directly to validated addresses for its configured endpoint. HCV and MCEDT use the JVM’s HTTPS proxy selection for the service URLs configured in `hcv.service.url` and `mcedt.service.url`. SOAP connections do not follow redirects. Configure the destination with `EdtClientBuilderConfig` before building a port. Changing the endpoint on an existing port fails before either destination is contacted. MCEDT uploads with MTOM disabled carry the signed content inline. Download verification supports both content-only signatures and signatures that include the MIME headers.

For mutual TLS, HCV and MCEDT look for `javax.net.ssl.keyStore` on disk first and then on the application classpath. If the property is unset, they use the runtime account’s `~/.keystore` when available. An unusable explicitly configured store prevents the port from opening. SOAP signing credentials are configured separately.

[OntarioEbsContractUnitTest](../src/test/java/io/github/carlos_emr/carlos/integration/ebs/client/ng/OntarioEbsContractUnitTest.java) exercises 37 exchanges. [OlisSoapTransportIntegrationTest](../src/test/java/io/github/carlos_emr/carlos/integration/olis/soap/OlisSoapTransportIntegrationTest.java) exercises 27. Timeouts before HTTP headers, asynchronous acknowledgements (HTTP 202) and gateway rejections such as HTTP 503 remain transport errors. If OLIS starts a SOAP reply and the body is empty, malformed, interrupted or an error page, the client returns a SOAP fault. This lets the gateway link the clinician’s inline consent override to the failed transaction.

### Testing MCEDT and HCV

The clients use compiled Java bindings, configured URLs and explicit WSS4J policy. Deployments need no WSDL or schema files for these services. The path `archive/config/MCEDT-WSDL-SNAPSHOT/` in the binding notices identifies the former location of the 2021-11-05 Ministry contracts. Run a clean build when switching from a checkout that packaged those files.

Normal builds and CI use [synthetic test fixtures](../src/test/resources/ebs/fixture/). The local HTTPS peer checks signatures and validates the messages exchanged by CARLOS. Two small WSDLs let Metro check service names and all four reference ports, including the second EDT port used only for metadata checks. Each WSDL describes one sample operation. The schemas cover the messages for all eight EDT operations and HCV validation.

For a separate comparison with the original contracts, use an authorized copy outside the checkout. Supply a directory with `edt/EDTService_2021-11-05.wsdl` and `hcv/HCValidationService_2021-11-05.wsdl`. Each WSDL needs five siblings named for its service, for example `edt/EDTService.xsd2.xsd` through `edt/EDTService.xsd6.xsd`. The [SHA-256 manifest](../src/test/resources/wsdl/models.properties) lists all paths after the historical `META-INF/ontario/` prefix.

```sh
mvn -B -ntp -Dtest=OntarioEbsContractUnitTest,EdtClientBuilderTransportUnitTest,EbsTransportPolicyUnitTest,WsdlModelContractUnitTest \
    -Dcarlos.ontario.contracts=/path/to/authorized-2021-11-05 test
```

An explicit setting requires all 12 files to match the recorded digests before parsing. A blank path, missing file or changed file fails the test. Neither mode downloads contracts or contacts Ministry endpoints. Only the separate comparison validates against the 2021-11-05 reference files. Live Ministry acceptance, current external endpoint configuration, production credentials and certification remain unverified.

## Java callers inside the application

The generated SOAP ports, HTTP routes and published payloads are the external contracts covered here. Removing the transport changes several Java extension points. The binary API inventory reports these changes separately from the HTTP comparisons. An extension linked directly against a CXF class must migrate and recompile.

| Previous Java dependency | Affected caller and migration |
|---|---|
| `AbstractWs.context`, `DocumentWs`, `ScheduleWs` | The protected `WebServiceContext` field was removed. Read the request from `SoapRequestContext.current()` during synchronous servlet dispatch. It returns null outside that scope. |
| `AuthenticationInWSS4JInterceptor`, `AuthenticationOutWSS4JInterceptor` | `SoapHandler` uses WSS4J with the Spring validator for inbound verification. The outbound class is a Jakarta SOAP handler and retains the WSS4J password callback. Register the handler on the binding. |
| `SoapRequestContext`, `LoopbackOnlyInInterceptor`, `SoapEndpointSwitchInInterceptor`, `SoapRequestGuardInInterceptor` | Inbound service guards receive a servlet request or a scoped SOAP context. The old CXF message and phase interfaces are gone. |
| `DocumentListProfile`, `DocumentListProfileOutInterceptor`, `ScheduleSyncOutInterceptor` | Document and schedule services select metadata on the scoped request. `SoapServlet` emits the paging and profile headers. |
| `XmlWireProfile`, `XmlProfileInInterceptor`, `XmlProfileOutInterceptor`, `LegacyDrugOrderOutInterceptor` | Both servlets select the XML profile. JAXB adapters read `XmlWireProfile.current()`. The SOAP and REST writers order legacy responses. |
| `LegacyDrugOrderWriter`, `MoxyAppointmentOrderWriter`, `CompatibilityJaxbProvider` | The writers implement the StAX interface through `XmlWriterSupport`. The REST provider implements Spring's `GenericHttpMessageConverter` directly. CXF and JAX-RS base-class methods are unavailable. |
| `AuthorizeResource` | Spring now provides the OAuth data provider, provider DAO and security DAO through the constructor. Java code that instantiated this resource directly must supply all three. |
| `AuthenticationInInterceptor`, `OAuthInterceptor`, `OAuthRequestGuardInInterceptor` | Spring registers these with the appropriate `RestApplication` as servlet request filters. REST resources use Spring WebMVC annotations and `RestRequestContext`. |
| `JsonDateProfile`, its inbound and outbound interceptors, `DemographicWriteProfile` | JSON profiles use the servlet request and `RestResponseFilter`. Java callers use the scoped profile or pass a servlet request. |
| `EdtClientBuilder`, `DynamicWSS4JInInterceptor`, `DownloadInInterceptor` | HCV and MCEDT callers still use `build(Class)`. `EdtPort` and `HcvPort` implement the Ontario service interfaces. Their shared `EbsSoapClient` uses WSS4J for message protection. CXF-specific delegate construction, interceptor hooks and conduit configuration have been retired. |
| `BindingProvider`, `EDTService`, `HCValidationService` | Use the typed `EDTDelegate` and `HCValidation` interfaces returned by `EdtClientBuilder`. These ports implement `Closeable` and do not expose a JAX-WS binding. Extensions that construct a Jakarta `Service` directly require their own JAX-WS implementation. |
| `AttachmentCachingInterceptor`, `AttachmentCleanupInterceptor`, `AttachmentResolverSpi`, `TransformAttachmentCiphertext`, `CidPrefixResourceResolver` | The EBS transport bounds and closes each response and resolves attachment references for that message. Application startup no longer registers a global attachment resolver. |
| `CxfOlisSoapClient`, `MetroOlisSoapClient` | Inject `OlisSoapTransport` through the unchanged `olisSoapTransport` bean. Direct construction uses `OlisSoapClient`. |

The comparison with the previous PR build is a local diagnostic. It does not replace the [published main release comparison](testing/release-2026.08-main-release-comparison.md) or grant an exception to its Java API review.
