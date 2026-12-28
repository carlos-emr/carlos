/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthRequestGuardInInterceptor;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.ProductionRestObjectMappers;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolverComposite;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

/** Jersey expectations captured on the pre-migration servlet with synthetic handlers. */
@Tag("unit")
@Tag("rest")
class RestScalarBindingUnitTest {
    private final Resource resource = new Resource();
    private RestServlet servlet;

    @BeforeEach
    void setUp() throws Exception {
        var guard = new OAuthRequestGuardInInterceptor();
        RestRequestFilter filter = (req, res) -> req.getPathInfo().endsWith("/bounded")
                ? guard.filter(req, res) : req;
        var json = new MappingJackson2HttpMessageConverter(ProductionRestObjectMappers.sessionSurface().copy());
        servlet = new RestServlet(new RestApplication(List.of(resource),
                List.of(new GeneralExceptionMapper(), json), List.of(filter)));
        servlet.init(new MockServletConfig());
    }

    @AfterEach
    void tearDown() {
        servlet.destroy();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1%202", "0x10", "2147483648", "abc"})
    void shouldRefuseInvalidIdsBeforeMutation_whenDeletingOrMerging(String id) throws Exception {
        var delete = request("DELETE", "/records/" + id);
        delete.setPathInfo("/fixture/records/" + id.replace("%20", " "));
        assertThat(dispatch(delete).getStatus()).isEqualTo(404);
        var merge = request("PUT", "/merge");
        merge.setQueryString("parentId=" + id + "&childId=14");
        assertThat(dispatch(merge).getStatus()).isEqualTo(404);
        assertThat(resource.mutations).isZero();
    }

    @Test
    void shouldBindDecimalNumbers_whenPathAndQueryAreValid() throws Exception {
        assertThat(dispatch(request("DELETE", "/records/12")).getContentAsString()).isEqualTo("12");
        var merge = request("PUT", "/merge");
        merge.setQueryString("parentId=%2B12&childId=14&childId=16");
        assertThat(dispatch(merge).getContentAsString()).isEqualTo("12/14");
        assertThat(resource.mutations).isEqualTo(2);
    }

    @Test
    void shouldUseDefaultsForWhitespaceOnlyPrimitives_butNeverTrimIdentifiers() throws Exception {
        var req = request("GET", "/primitive/%20");
        req.setPathInfo("/fixture/primitive/ ");
        req.setQueryString("limit=%20");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("0:10");
        assertThat(dispatch(request("GET", "/primitive/%2012")).getStatus()).isEqualTo(404);
        assertThat(dispatch(request("GET", "/primitive/12%20")).getStatus()).isEqualTo(404);
        assertThat(dispatch(request("GET", "/note/%20")).getStatus()).isEqualTo(404);
        var boxed = request("GET", "/read");
        boxed.setQueryString("count=%20");
        assertThat(dispatch(boxed).getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectOverflowAndWhitespace_whenBindingLongPathValues() throws Exception {
        assertThat(dispatch(request("GET", "/note/2147483648")).getContentAsString()).isEqualTo("2147483648");
        assertThat(dispatch(request("GET", "/note/9223372036854775808")).getStatus()).isEqualTo(404);
        assertThat(dispatch(request("GET", "/note/12%203")).getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "yes", "abc", "+true+", "false"})
    void shouldUseJavaBooleanSemantics_whenFlagIsNotTrue(String flag) throws Exception {
        var req = request("GET", "/read");
        req.setQueryString("attached=" + flag);
        assertThat(dispatch(req).getContentAsString()).isEqualTo("false:null:10:20");
    }

    @Test
    void shouldKeepFirstScalarAndEmptyText_whenKeysRepeatOrDefaultsExist() throws Exception {
        var req = request("GET", "/read");
        req.setQueryString("attached=TrUe&query=alpha&query=beta&size=&count=");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("true:alpha::20");
    }

    @Test
    void shouldBindInferredLongIdsAndBoxedFlags_whenWritingJson() throws Exception {
        var req = update("9223372036854775807");
        req.setQueryString("includeRowVersion=TrUe&includeRowVersion=false&offset=2147483648");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("9223372036854775807:true:2147483648:{}");

        var empty = update("12");
        empty.setQueryString("includeRowVersion=&offset=");
        assertThat(dispatch(empty).getContentAsString()).isEqualTo("12:null:0:{}");

        assertThat(dispatch(update("9223372036854775808")).getStatus()).isEqualTo(404);
        assertThat(resource.mutations).isEqualTo(2);
    }

    @Test
    void shouldKeepEachListValueIntact_whenParametersRepeatOrContainCommas() throws Exception {
        var req = request("GET", "/fields");
        req.setQueryString("includes%5B%5D=head%2Cneck&includes%5B%5D=feet&columns=date,time&sections=first&sections=&sections=last");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("head,neck|feet:date,time:first||last");
    }

    @Test
    void shouldUseSingleDefaultAndEmptyOptionalList_whenOnlyRequiredFieldsArePresent() throws Exception {
        var req = request("GET", "/fields");
        req.setQueryString("sections=notes");
        assertThat(dispatch(req).getContentAsString()).isEqualTo(":author,name:notes");
    }

    @Test
    void shouldRejectMissingRequiredList_whenOnlyOptionalFieldsArePresent() throws Exception {
        var req = request("GET", "/fields");
        req.setQueryString("columns=provider");
        assertThat(dispatch(req).getStatus()).isEqualTo(400);
    }

    @Test
    void shouldConvertTypedFiltersAndKeepUntypedListElementsIntact() throws Exception {
        var req = request("GET", "/filters");
        req.setQueryString("labels=one,two&values=a,b&ids=10&ids=12&active=true&active=false");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("1:one,two:1:a,b:22:[true, false]");
    }

    @Test
    void shouldResolveExplicitNameAliases_whenAnnotationsAreNotSynthesized() throws Exception {
        // Plain MethodParameter instances expose the declared annotations before Spring synthesizes value/name aliases.
        var update = Resource.class.getMethod("update", long.class, Boolean.class, long.class, String.class);
        var fields = Resource.class.getMethod("fields", List.class, List.class, List.class);
        var request = new MockHttpServletRequest();
        request.setParameter("includeRowVersion", "true");
        request.setParameter("includes[]", "head,neck", "feet");
        var web = new ServletWebRequest(request);
        try (var context = new RestApplication(List.of(resource), List.of(), List.of()).createSurface().context()) {
            var adapter = context.getBean(RequestMappingHandlerAdapter.class);
            var resolvers = new HandlerMethodArgumentResolverComposite().addResolvers(adapter.getArgumentResolvers());
            assertThat(resolvers.resolveArgument(new MethodParameter(update, 1), null, web, null)).isEqualTo(true);
            assertThat(resolvers.resolveArgument(new MethodParameter(fields, 0), null, web, null))
                    .isEqualTo(List.of("head,neck", "feet"));
            assertThatThrownBy(() -> resolvers.resolveArgument(new MethodParameter(fields, 2), null, web, null))
                    .isInstanceOf(MissingServletRequestParameterException.class);
        }
    }

    @Test
    void shouldRefuseMissingRequiredId_whenNoDefaultIsDeclared() throws Exception {
        var merge = request("PUT", "/merge");
        merge.setQueryString("childId=14");
        assertThat(dispatch(merge).getStatus()).isEqualTo(400);
        assertThat(resource.mutations).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/program", "/bounded"})
    void shouldReadFirstBodyValues_whenQueryConflictsWithAnIntactOrReplayedForm(String path) throws Exception {
        var req = form(path, "programId=42&programId=55&note=one%2Ctwo&note=three");
        req.setQueryString("programId=11&note=other");
        req.setParameter("programId", "11");
        req.setParameter("note", "other");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("42:one,two");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "programId=42"})
    void shouldRefuseFormBeforeMutation_whenContentTypeIsAbsent(String body) throws Exception {
        var req = request("POST", "/program");
        req.setQueryString("programId=11");
        req.setParameter("programId", "11");
        req.setContent(body.getBytes(StandardCharsets.UTF_8));
        var response = dispatch(req);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getContentAsString()).contains("INTERNAL_ERROR").doesNotContain("IllegalStateException");
        assertThat(resource.mutations).isZero();
    }

    @Test
    void shouldIgnoreQueryOnlyFields_whenThereIsAFormEntity() throws Exception {
        var req = form("/bounded", "note=body");
        req.setQueryString("programId=11");
        req.setParameter("programId", "11");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("null:body");
    }

    @Test
    void shouldDistinguishBareAndEmptyFormFields_whenThereIsNoQuery() throws Exception {
        assertThat(dispatch(form("/program", "note&note=other")).getContentAsString()).isEqualTo("null:null");
        assertThat(dispatch(form("/bounded", "note=")).getContentAsString()).isEqualTo("null:");
        assertThat(dispatch(form("/program", "note=%xx")).getStatus()).isEqualTo(400);
        assertThat(resource.mutations).isEqualTo(2);
    }

    @Test
    void shouldIgnoreQueryFields_whenAnIntactBodyHasOnlySeparators() throws Exception {
        var req = form("/bounded", "&&");
        req.setQueryString("programId=11");
        req.setParameter("programId", "11");
        assertThat(dispatch(req).getContentAsString()).isEqualTo("null:null");
    }

    @Test
    void shouldUseServletParameters_whenLoginFilterHasAlreadyConsumedTheForm() throws Exception {
        var req = form("/program", "");
        req.setQueryString("programId=11");
        req.setParameter("programId", "11", "42");
        req.setParameter("note", "body");
        // Jersey recovered the servlet's first value for scalar fields after parsing.
        assertThat(dispatch(req).getContentAsString()).isEqualTo("11:body");
    }

    @Test
    void shouldRejectMalformedFormIdWith400_whenSameNameAlsoAppearsInQuery() throws Exception {
        var req = form("/program", "programId=0x10");
        req.setQueryString("programId=11");
        req.setParameter("programId", "11");
        assertThat(dispatch(req).getStatus()).isEqualTo(400);
        assertThat(resource.mutations).isZero();
    }

    private MockHttpServletResponse dispatch(MockHttpServletRequest req) throws Exception {
        var res = new MockHttpServletResponse();
        servlet.service(req, res);
        return res;
    }

    private static MockHttpServletRequest update(String id) {
        var req = request("POST", "/note/" + id);
        req.setContentType(MediaType.APPLICATION_JSON_VALUE);
        req.setContent("{}".getBytes(StandardCharsets.UTF_8));
        return req;
    }

    private static MockHttpServletRequest form(String path, String body) {
        var req = request("POST", path);
        req.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        req.setContent(body.getBytes(StandardCharsets.UTF_8));
        return req;
    }

    private static MockHttpServletRequest request(String method, String path) {
        var req = new MockHttpServletRequest(method, "/ws/rs/fixture" + path);
        req.setServletPath("/ws/rs");
        req.setPathInfo("/fixture" + path);
        return req;
    }

    @RequestMapping(value = "/fixture", produces = MediaType.TEXT_PLAIN_VALUE)
    public static class Resource {
        private int mutations;

        @DeleteMapping("/records/{id}")
        public String delete(@PathVariable("id") Integer id) {
            mutations++;
            return id.toString();
        }

        @PutMapping("/merge")
        public String merge(@RequestParam("parentId") Integer parent,
                            @RequestParam(value = "childId", defaultValue = "0") int child) {
            mutations++;
            return parent + "/" + child;
        }

        @GetMapping("/primitive/{id}")
        public String primitive(@PathVariable("id") int id, @RequestParam(value = "limit", defaultValue = "10") int limit) {
            return id + ":" + limit;
        }

        @GetMapping("/note/{id}")
        public String note(@PathVariable(name = "id") Long id) {
            return id.toString();
        }

        @PostMapping(value = "/note/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
        public String update(@PathVariable long id, @RequestParam(name = "includeRowVersion", required = false) Boolean version,
                             @RequestParam(defaultValue = "0") long offset, @RequestBody String body) {
            mutations++;
            return id + ":" + version + ":" + offset + ":" + body;
        }

        @GetMapping("/fields")
        public String fields(@RequestParam(name = "includes[]", required = false) List<String> includes,
                             @RequestParam(defaultValue = "author,name") List<String> columns,
                             @RequestParam List<String> sections) {
            return String.join("|", includes) + ":" + String.join("|", columns) + ":" + String.join("|", sections);
        }

        @GetMapping("/filters")
        public String filters(@RequestParam("labels") List<?> labels, @RequestParam("values") List<Object> values,
                              @RequestParam("ids") List<Integer> ids, @RequestParam("active") boolean[] active) {
            return labels.size() + ":" + labels.getFirst() + ":" + values.size() + ":" + values.getFirst()
                    + ":" + (ids.getFirst() + ids.getLast()) + ":" + java.util.Arrays.toString(active);
        }

        @GetMapping("/read")
        public String read(@RequestParam(value = "attached", defaultValue = "false") boolean attached,
                           @RequestParam(name = "query", required = false) String query,
                           @RequestParam(value = "size", defaultValue = "10") String size,
                           @RequestParam(value = "count", defaultValue = "20") Integer count) {
            return attached + ":" + query + ":" + size + ":" + count;
        }

        @PostMapping(value = {"/program", "/bounded"}, consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
        public String program(@RequestParam(value = "programId", required = false) Integer id,
                              @RequestParam(value = "note", required = false) String note) {
            mutations++;
            return id + ":" + note;
        }
    }
}
