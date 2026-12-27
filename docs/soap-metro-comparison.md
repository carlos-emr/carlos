<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# CARLOS SOAP and REST compatibility

The WAR uses Metro 4.0.5 for SOAP and Spring WebMVC 7.0.11 for REST and OAuth. Spring continues to own the application services, transaction advice and credentials. The change removes CXF, wsdl4j, Jersey, HK2 and JAX-RS (`jakarta.ws.rs`) from the application and test dependencies. See [provider and packaging checks](soap-wsdl-provider.md).

## Incoming requests

[web.xml](../src/main/webapp/WEB-INF/web.xml) maps each of the 13 SOAP endpoints with and without a trailing slash. [MetroEndpoints](../src/main/java/io/github/carlos_emr/carlos/webserv/MetroEndpoints.java) publishes the [existing WSDLs](../src/main/resources/wsdl/published/) and delegates to the Spring beans. SystemInfo remains loopback-only. Login issues tokens. The 11 data services require a WS-Security UsernameToken. The servlet applies the endpoint switch, input limits and XML profiles before dispatch. Request state is scoped to one synchronous servlet invocation.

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

| Contract | Offline evidence |
|---|---|
| [EBS v3.0, pp. 15–17](billing/external/techspec_ebs.pdf) | The IDP request uses SOAP 1.1 over HTTPS with the empty WSDL action, mandatory Security header, UsernameToken and ten-minute timestamp. The peer verifies the signature over the body, timestamp, UsernameToken, EBS and IDP headers. |
| [HCV v4.0](billing/external/techspec_hcv_ebs.pdf) and [MCEDT v3.0](billing/external/techspec_mcedt_ebs.pdf) | The generated clients use both HCV ports and all eight EDT operations. The peer validates business headers, request and response payloads and declared faults against the [archived 2021-11-05 WSDLs and schemas](../archive/config/MCEDT-WSDL-SNAPSHOT/). Tests exercise MTOM uploads, multiple downloaded files, signed and encrypted responses, timeouts and cleanup. |
| [OLIS SOAP and HL7](security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md) | A local HTTPS peer verifies the client certificate, SOAPAction, signature over the SOAP body and timestamp, and HL7 payload. The peer returns a Latin-1 success with empty HTTP parameters, a SOAP fault, an unsupported media type and a response missing the HL7 payload. Fixed-length and chunked replies at the configured byte limit are accepted. One extra byte triggers a local Server fault. |

For MCEDT downloads the first MIME part is the SOAP envelope. The HTTPS transport tests cover quoted and unquoted `start` identifiers, including a stale identifier. The decoder ignores this parameter while preserving the boundary and `start-info`.

HCV and MCEDT use the JVM’s HTTPS proxy selection for their configured service URL. Changing the endpoint on an existing port fails before either destination is contacted. MCEDT uploads with MTOM disabled carry the signed content inline. Download verification supports both content-only signatures and signatures that include the MIME headers.

For mutual TLS, HCV and MCEDT look for `javax.net.ssl.keyStore` on disk first and then on the application classpath. If the property is unset, they use the runtime account’s `~/.keystore` when available. An unusable explicitly configured store prevents the port from opening. SOAP signing credentials are configured separately.

[OntarioEbsContractUnitTest](../src/test/java/io/github/carlos_emr/carlos/integration/ebs/client/ng/OntarioEbsContractUnitTest.java) exercises 37 exchanges. [OlisSoapTransportIntegrationTest](../src/test/java/io/github/carlos_emr/carlos/integration/olis/soap/OlisSoapTransportIntegrationTest.java) exercises 27. Timeouts before HTTP headers, asynchronous acknowledgements (HTTP 202) and gateway rejections such as HTTP 503 remain transport errors. If OLIS starts a SOAP reply and the body is empty, malformed, interrupted or an error page, the client returns a SOAP fault. This lets the gateway link the clinician’s inline consent override to the failed transaction.

Metro can report unknown WS-Policy assertions when parsing the Ontario WSDLs. With Metro’s default container resolver the application parses each packaged contract once. Every port retains its own endpoint, transport and signing configuration. With a custom resolver, Metro loads the contract per port using the explicitly supplied transport. The application configures WSS4J explicitly and tests what the independent peer actually receives.

These checks establish evidence against the archived contracts and the tested IDP profile. Live Ministry acceptance, current external endpoint configuration, production credentials and certification remain unverified.

## Java callers inside the application

The generated SOAP ports, HTTP routes and published payloads are the external contracts covered here. Removing the transport changes several Java extension points. The binary API inventory reports these changes separately from the HTTP comparisons. An extension linked directly against a CXF class must migrate and recompile.

| Previous Java dependency | Affected caller and migration |
|---|---|
| `AbstractWs.context`, `DocumentWs`, `ScheduleWs` | The protected Jakarta `WebServiceContext` remains available. Metro supplies it at publication. Spring service invocations still go through the application proxy. |
| `AuthenticationInWSS4JInterceptor`, `AuthenticationOutWSS4JInterceptor` | Inbound verification is in `MetroSoapHandler` with the Spring validator. The outbound class is a Jakarta SOAP handler and retains the WSS4J password callback. Register the handler on the binding. |
| `SoapRequestContext`, `LoopbackOnlyInInterceptor`, `SoapEndpointSwitchInInterceptor`, `SoapRequestGuardInInterceptor` | Inbound service guards receive a servlet request or a scoped SOAP context. The old CXF message and phase interfaces are gone. |
| `DocumentListProfile`, `DocumentListProfileOutInterceptor`, `ScheduleSyncOutInterceptor` | Document and schedule services select metadata on the scoped request. `MetroSoapServlet` emits the paging and profile headers. |
| `XmlWireProfile`, `XmlProfileInInterceptor`, `XmlProfileOutInterceptor`, `LegacyDrugOrderOutInterceptor` | Both servlets select the XML profile. JAXB adapters read `XmlWireProfile.current()`. The Metro handler and REST writer order legacy responses. |
| `LegacyDrugOrderWriter`, `MoxyAppointmentOrderWriter`, `CompatibilityJaxbProvider` | The writers implement the StAX interface through `XmlWriterSupport`. The REST provider implements Spring's `GenericHttpMessageConverter` directly. CXF and JAX-RS base-class methods are unavailable. |
| `AuthorizeResource` | Spring now provides the OAuth data provider, provider DAO and security DAO through the constructor. Java code that instantiated this resource directly must supply all three. |
| `AuthenticationInInterceptor`, `OAuthInterceptor`, `OAuthRequestGuardInInterceptor` | Spring registers these with the appropriate `RestApplication` as servlet request filters. REST resources use Spring WebMVC annotations and `RestRequestContext`. |
| `JsonDateProfile`, its inbound and outbound interceptors, `DemographicWriteProfile` | JSON profiles use the servlet request and `RestResponseFilter`. Java callers use the scoped profile or pass a servlet request. |
| `EdtClientBuilder`, `DynamicWSS4JInInterceptor`, `DownloadInInterceptor` | HCV and MCEDT callers still use `build(Class)`. Metro builds the generated ports and WSS4J handles message protection. CXF-specific delegate construction, interceptor hooks and conduit configuration have been retired. |
| `AttachmentCachingInterceptor`, `AttachmentCleanupInterceptor`, `AttachmentResolverSpi`, `TransformAttachmentCiphertext`, `CidPrefixResourceResolver` | The EBS transport bounds and closes each response and resolves attachment references for that message. Application startup no longer registers a global attachment resolver. |
| `CxfOlisSoapClient` | Inject `OlisSoapTransport` through the unchanged `olisSoapTransport` bean. Direct construction now uses `MetroOlisSoapClient`. |

The comparison with the previous PR build is a local diagnostic. It does not replace the [published main release comparison](testing/release-2026.08-main-release-comparison.md) or grant an exception to its Java API review.
