# Web pages

This guide says how to add or change a page of CARLOS. A page has an address, a controller that answers it and usually
a JSP that draws it. Spring MVC connects the three. The REST and SOAP services below `/ws` are not pages and are not
covered here.

- [CARLOS web MVC standard](architecture/mvc.md): what belongs in a controller, a service, an assembler or a JSP.
- [Layer names](architecture/layer-names.md): how to name the classes.
- [From Struts to Spring MVC](spring-mvc-migration.md): what changed when Struts was replaced, and for whom.

## Steps

1. Put the JSP below `src/main/webapp/WEB-INF/jsp/`, in the folder of its module.
2. Write a controller in the package of the module. Each operation has its own address and its own handler method.
3. Say on each handler [who may use it](#who-may-use-a-page).
4. Use `@GetMapping` for what only reads and `@PostMapping` for what changes something.
5. Write [the tests](#testing-a-page).
6. Let a test write the new address into [the route table](#the-route-table).
7. Go through [the other lists that name addresses](#other-lists-that-name-addresses), above all the firewall rules.

No configuration file has to name the new page. A controller that breaks a rule of this guide stops the start of CARLOS,
and [the message](#what-start-up-refuses) names the method and the rule.

## How an address reaches a controller

### Servlets

`src/main/webapp/WEB-INF/web.xml` divides the addresses between a few servlets:

| Address | Servlet | Answer |
|---|---|---|
| Everything that no other row takes | `pages` at `/`, the class `PageDispatcherServlet` | A page, or 404 if no controller has the address |
| `*.css`, `*.js`, `*.json`, `*.map`, `*.wasm`, `*.html`, `*.htm`, the usual image and font types, and a few single files | `default`, the file servlet of Tomcat | The file |
| `*.jsp`, `*.jspf` | `jsp` | The container draws pages with it. No browser can open a JSP below `WEB-INF` |
| `/ws/…`, `/servlet/…`, `/form/createpdf`, `/csrfguard` and others | One servlet each | Web services, PDFs, images, scripts |

A file of any other type is not sent to browsers. `WebXmlServletMappingUnitTest` fails for such a new file until its type
is added to the servlet `default`, or its name to `src/test/resources/mvc/files-not-served.txt` if nobody should read it
over the network.

### Filters

The filters of `web.xml` run before the servlet, in the order of their mappings. Pages rely on these:

| Filter | What it does for a page |
|---|---|
| `RateLimitFilter`, `CanonicalRequestPathFilter` | Refuse too many requests with 429, and with 400 an address written in a way that filters and servlet could understand differently |
| `DbConnectionFilter` | The first filter of the application, so that it closes old JDBC connections after the controller and the JSP are done (#5305) |
| `RootEntryRedirectFilter` | Answers the root of the application and `/index` with the login page |
| `CarlosCsrfGuardFilter` | Refuses a write without a valid token, see [CSRF protection](csrf-protection-architecture.md) |
| `CsrfGuardScriptInjectionFilter`, `LogoutBroadcastFilter` | Add their scripts to finished HTML pages |
| `HttpMethodGuardFilter` | Refuses GET where the name of an address says that it writes |
| `LoginFilter` | Sends everybody without a session to the login page, except for the addresses on its public list |
| `UserActivityFilter` | Ends the session of a user who has been idle for too long |
| `LegacyPageRedirectFilter` | Leads the OSCAR 19 `.jsp` addresses on its closed list to their pages |
| `LoggedInUserFilter` | Puts the `LoggedInInfo` of the user into the session |
| `NativeFormAddressFilter` | Leads the addresses of [an installed form](#native-forms) to the form engine |
| `ChartProgramContextFilter` | Refuses a request whose chart window belongs to another patient |
| `PrivacyStatementAppendingFilter` | The last one. It adds nothing to what the servlet `pages` answers |

Two rules for a new filter:

- `REQUEST` alone does not see forwards and includes. Map the filter to the dispatcher types it has to cover.
- A filter that decides by the address reads it with `ContainerRequestPath.of(request)`. The page servlet uses the same
  path. `request.getRequestURI()` can spell the same address in other ways.

### Around the handler

The page servlet goes through these steps for each request, and again for each forward or include to another address:

1. It sets UTF-8 and the language of the user. A posted form with files gets a wrapper, but nothing of it is read yet.
2. It looks for the handler. An address that no handler declares is a 404, and so is one of
   [another province](#pages-of-one-province).
3. An address of the BC billing pages is a 404 outside British Columbia.
4. It refuses a request that another web site sent with 403, unless the user followed a plain link.
5. It checks [the declared right](#who-may-use-a-page): 403.
6. It changes [the language](#language) if a parameter asks for that.
7. It prepares the arguments, form object and files included. What cannot be read is a 400.
8. The handler runs.
9. The JSP draws the page, or the browser is sent to another address.

No handler runs for an HTTP method that the address does not accept, nor for `OPTIONS`, which asks what it accepts. After
the steps 3 and 4 the answer is 405, or 200 for `OPTIONS`. Both name the accepted methods in the header `Allow`.

### Which address matches

- An address stands completely on the handler method and is written as one text, so that a search finds it. It is neither
  put together from a part on the class nor inherited by a subclass.
- Upper and lower case count, and so does a slash at the end.
- An address has no file extension: `/admin/ManageClinic`. The few addresses with `.do` or `.jsp` in the route table exist
  for installed eForms, see [OSCAR 19 eForms in CARLOS](eform-oscar19-compatibility.md).
- Two handlers cannot share an address and an HTTP method. A wildcard such as `/form/*` answers only for addresses that
  no other handler declares.
- Address and HTTP method are all that counts. Parameters, headers and content types do not choose a handler.

## A complete example

The page keeps the notices of a clinic: a list, a form to add one, an import from a file and a printout. It is made up for
this guide. Its service `ClinicNoticeService` belongs to it and is not shown.

```java
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)     // for handlers without a mark of their own
public class ClinicNoticesController {

    private static final String PAGE = "admin/clinicNotices";               // /WEB-INF/jsp/admin/clinicNotices.jsp

    private final ClinicNoticeService notices;

    public ClinicNoticesController(ClinicNoticeService notices) {
        this.notices = notices;
    }

    @GetOrPostMapping("/admin/ClinicNotices")
    @RequiresPrivilege("_admin")                                            // to read is enough here
    public String show(Model model) {
        return page(model);
    }

    @PostMapping("/admin/ClinicNoticesSave")
    public String save(@ModelAttribute ClinicNoticeForm form, BindingResult problems, PageMessages messages,
                       LoggedInInfo user, Model model) {
        messages.addErrors(problems);
        if (StringUtils.isBlank(form.title())) {
            messages.addFieldError("title", "admin.clinicNotices.msgTitleMissing");
        }
        if (messages.hasErrors()) {
            return page(model);
        }
        int number = notices.save(user, form);
        return "redirect:" + LocalAddress.of("/admin/ClinicNotices").with("saved", number);
    }

    @PostMapping("/admin/ClinicNoticesImport")
    public String importFile(@RequestParam("file") MultipartFile file, LoggedInInfo user) throws IOException {
        try (InputStream content = file.getInputStream()) {
            notices.importFrom(user, content);
        }
        return "redirect:/admin/ClinicNotices";
    }

    @ExceptionHandler                                                       // a file that is empty, too large, cut off
    public String refused(UploadRefusedException refused, PageMessages messages, Model model) {
        messages.addErrors(refused);
        return page(model);
    }

    @GetMapping("/admin/ClinicNoticesPrint")
    @RequiresPrivilege("_admin")
    public void print(HttpServletResponse response) throws IOException {
        byte[] pdf = notices.print();                                       // complete before the answer begins
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"notices.pdf\"");
        response.setContentLength(pdf.length);
        response.getOutputStream().write(pdf);
    }

    private String page(Model model) {
        model.addAttribute("notices", notices.all());
        return PAGE;
    }
}
```

```java
/** What the form sends. A request can fill in these fields and no others. */
public record ClinicNoticeForm(String title, Integer days, boolean urgent, List<String> rooms) {
}
```

```jsp
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head><title><fmt:message key="admin.clinicNotices.title"/></title></head>
<body>
<carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ClinicNoticesSave" method="post">
    <carlos:messages value="${fieldErrors.title}" cssClass="errorMessage"/>
    <label for="title"><fmt:message key="admin.clinicNotices.labelTitle"/></label>
    <input id="title" name="title" type="text" value="${carlos:forHtmlAttribute(clinicNoticeForm.title)}">
    <button type="submit"><fmt:message key="admin.clinicNotices.btnSave"/></button>
</form>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ClinicNoticesImport" method="post"
      enctype="multipart/form-data">
    <label for="file"><fmt:message key="admin.clinicNotices.labelFile"/></label>
    <input id="file" name="file" type="file">
    <button type="submit"><fmt:message key="admin.clinicNotices.btnImport"/></button>
</form>
<ul>
    <c:forEach items="${notices}" var="notice"><li><carlos:encode value="${notice.title}"/></li></c:forEach>
</ul>
</body>
</html>
```

What the example shows:

- The controller is one object for all requests, also for those that run at the same moment. It is created for the first
  request and has only `final` fields for what it works with. What belongs to a request is an argument or a local variable:
  kept in a field, the data of one patient could appear on the page of another. `ControllerStateUnitTest` fails for a field
  that can change or be filled.
- Everything it works with comes through its only constructor. It uses neither `SpringUtils` nor `@Autowired` fields, and
  it does not create other controllers. For something that may be missing, must not be created early or is made anew for
  each use, take an `ObjectProvider`.
- Nothing else uses a controller: no service, no filter and no JSP names its class. What they share with it is in a class of
  its own.
- Business rules and transactions are in the service. `@Transactional` on a controller is refused at start-up.
- The form object is in the model as `clinicNoticeForm`, so the page can show again what the user typed.
- After a write the browser is redirected, so that a reload does not write again. For a form that must not be saved twice
  after a double click, see [Form submission guard](form-submission-guard.md).
- The texts are in the `oscarResources` files. [The translation standards](I18N-STANDARDS.md) say how to name them.

## What a handler can take

The list is complete. An argument of any other kind stops the start.

| Argument | What it is |
|---|---|
| `HttpServletRequest` | The request. The session is `request.getSession(false)`; there is no argument for it |
| `HttpServletResponse` | The response, for a handler that sets a status or writes the answer itself |
| `LoggedInInfo` | The signed-in user. On a public address `null` if nobody is signed in, otherwise never `null` |
| `Locale` | The language of the page |
| `Model` | The values for the JSP. Each becomes a request attribute |
| `PageMessages` | [Messages](#messages) for the user |
| `@ModelAttribute XxxForm` | [The form object](#form-objects) |
| `BindingResult` | Directly after the form object: the values that could not be read |
| `@RequestParam("name")`, `@PathVariable("name")` | One value of the request or of the address |
| `@RequestParam("file") MultipartFile`, `List<MultipartFile>` | [Uploaded files](#uploads) |

A `@RequestParam` that may be missing says `required = false` or has a `defaultValue`. A number that may be missing is an
`Integer` or `Long`: there is no `int` for "nothing".

The types are those of [form fields](#form-objects), and for an address only those that hold one value. A text that is no
such value, or a file under the name of a text, is a 400.

## Form objects

Up to three plain values are arguments of the handler, each with `@RequestParam`. For more, write a form class.

A form class is made for one form. It is named `XxxForm`, is in the package of its controller, and is a record or, if the
handler has to change it, a class with setters. Whoever sends a request can fill in every field of it. So it has exactly the
fields of the form, and it never is, extends or contains an entity: a sender could then also set what the page does not
show. Start-up refuses it.

| Field type | Value | Not sent |
|---|---|---|
| `String` | The text as it was sent. Several texts of one name are joined with `", "` | `null` |
| `String[]`, `List<String>` | Every text of that name. A comma does not divide a text | `null` |
| `boolean`, `Boolean` | True for `true` in any case, otherwise false. A box to tick needs `value="true"` | `false`, `null` |
| `Integer`, `Long`, `BigDecimal` | A number as it is written in the user's language, with or without grouping | `null` |
| An enum | The constant with that name | `null` |
| `List` of `Boolean`, `Integer`, `Long`, `BigDecimal` or an enum | Each text of that name, read as one such value | `null` |
| `MultipartFile`, `List<MultipartFile>` | The uploaded files | `null` |

- The table is complete, also for what a list is made of. Spring would make many other things out of a text, for example
  load a class or open a file with that name, so any other type stops the start.
- A class with setters has a constructor without arguments. Spring would fill in the arguments of another one, too.
- An empty number, `Boolean` or enum field is `null` as well, and in a list it is a `null` in its place. An empty text
  field is an empty text.
- Nothing is guessed. `7 mg`, `7.5` for a whole number, two texts for one number and `12,5` on an English page are not
  readable.
- With a `BindingResult` after the form the handler decides what an unreadable value means, usually with
  `messages.addErrors(problems)`. Without it the answer is 400.
- The component of a record has exactly the name that the form sends. With setters the first letter can have either case.
- There is no type for a date. Take a `String` and let the service read it.
- Names such as `patient.name` or `rows[3]` lead nowhere. Request headers never fill in a field.
- A repeated field differs by the way it is read: a form object joins all texts, while `@RequestParam String` and
  `request.getParameter` give the first.

## What a handler answers

A handler returns a `String`, or nothing if it writes the answer itself.

| Return value | Answer |
|---|---|
| `"admin/clinicNotices"` | The page `/WEB-INF/jsp/admin/clinicNotices.jsp` |
| `"redirect:/admin/ClinicNotices"` | The browser goes to another address of CARLOS |
| `"forward:/admin/ClinicNotices"` | Another address answers inside the server. Also for a static page, for example `"forward:/close.html"` |
| `null` | The handler has answered through its `HttpServletResponse` |

A page name is always a constant of the program. Never build one from a value of the request: the sender would choose the
page. The servlet also refuses every name and address that is not a plain path of letters, digits, `_`, `-`, `.` and `/`. A
forward can have parameters after a `?`. Of what is below `/WEB-INF` it reaches only the pages in `/WEB-INF/jsp/`.

A status goes to the response: `response.setStatus(400); return "admin/clinicNotices";` for a page of your own, or
`response.sendError(404); return null;` for the general error page. A `void` handler needs the response as an argument.

With the response as an argument, `null` and `void` mean that the handler has answered. If it wrote nothing, the user sees
an empty page and nothing reports it. So every way through such a handler ends with an answer. Without that argument,
`null` is an error.

### Redirects

Write a fixed address directly. Add parameters with `LocalAddress`, which encodes the values:

```java
return "redirect:" + LocalAddress.of("/messenger/ViewMessage")
        .with("messageID", message)               // an empty value if there is none
        .withOptional("orderBy", order);          // left out if there is none
```

The address starts with one slash and has no context path. A redirect to another web site is refused with an error. The
model does not go along, and neither do messages.

### Forwards

The target of a forward or an include is an address like any other: its own right is checked, and its own method applies.
The HTTP method is that of the first request, so the target accepts GET and POST. A value for the target is better put into
the model than into the address. After an include the page finds the values of its own model again.

The container ignores the status of an included address. A JSP that shows nothing but such an address calls
`IncludedResponse.repeatRefusal(request, response)` after the include, as `providercontrol.jsp` does. Otherwise a failure
looks like a success.

### Downloads and JSON

A handler that writes the answer itself follows these rules:

- Build the content first. Then set the headers, then write. An exception before the first byte still gets the error page
  with its status, and what the headers said about the file is taken back.
- Check generated content before you announce it.
- Notes such as "printed" and audit entries come before the headers, or are caught and logged after the last byte. A
  failure at that point cannot be shown any more: the connection is cut, so that half a file does not look complete.
- Write JSON with `JsonResponseWriter.write(response, body)`, or `write(response, status, body)` for a refusal that a
  script reads. Write a PDF with `ReportPdfResponse`, which checks it. Nothing else is needed against caches and guessed
  types: `ResponseDefaultsFilter` sets those headers for every address.
- Use an address of its own for a download. A handler that sometimes shows a page and sometimes sends a file returns the
  page name in one case and `null` in the other.

`@BarePage` leaves out the check for requests from other web sites and the page headers. It is for addresses that a machine
calls, such as the ONE ID protocol, and such a handler has to protect itself.

`@ChangesProvider` marks a page that changes the record or the roles of a provider. ONE ID and SMART hear about the change
that its handler schedules with `OneIdProviderChangeInterceptor` when the request is complete.

## Messages

`PageMessages` translates and collects what the handler has to say:

| Method | Effect |
|---|---|
| `addError(key, values…)`, `addNote(key, values…)` | A message from the `oscarResources` files, with values for `{0}`, `{1}` |
| `addErrorText(text)`, `addNoteText(text)` | A sentence that is complete already |
| `addFieldError(field, key, values…)` | An error that belongs to a field |
| `addErrors(problems)`, `addErrors(refused)` | The unreadable values of a form object, or the reasons why an upload was refused |
| `text(key, values…)` | Only the translated text |
| `hasErrors()` | Whether an error was added |

The JSP finds them as `actionErrors`, `actionMessages` and `fieldErrors` and shows them with
`<carlos:messages value="…" cssClass="…"/>`. The tag encodes them, so a message never contains HTML, and it draws nothing
if there are none. For the same reason a text that Java code reads from the resource files has no tags, and a value goes
into it as it is. `JspMessageListEncodingPolicyUnitTest` and `MessageMarkupUnitTest` check the pages and the texts. In the
resource files an apostrophe is written twice, as described in [the translation standards](I18N-STANDARDS.md). A key that
no file has is shown as it is.

## Uploads

A posted form with files is read before the handler is called, but only after the address, the HTTP method and the right
have been checked. Up to 50 MiB, 256 files and 256 text fields are accepted, with 16 MiB of text in all. Its text fields
are ordinary parameters, and the filters in front of the servlet see the same ones as the handler.

- Take the file as `@RequestParam("file") MultipartFile`, with `required = false` if it may be missing, or as a field of
  the form object. A file input that the user left empty counts as missing.
- A file with content is a temporary file that is deleted when the request ends. Copy it to where it belongs. Check the
  name and the target with `PathValidationUtils`, see [Path validation](path-validation-utils.md): the name comes from the
  sender.
- If a file is empty, or something else is wrong with the files, a handler that takes files does not run. An
  `@ExceptionHandler` for `UploadRefusedException` can show the reasons, as in the example. Without it the user gets a
  page with the reasons and status 400.
- Such a method takes the exception and what stands in [the list](#what-a-handler-can-take), but no form object and no
  files, because Spring fills in neither there. A value that the page needs again, such as the number of the patient, is a
  `@RequestParam(required = false) String`. It is `null` if nothing of the form could be used.
- A form that did not arrive whole, or that is larger than allowed, is refused for every handler, also for one that takes
  no files: it would take the missing fields for empty ones. Only a page with `@BarePage` still runs, without fields.
- A form with files is a request with `multipart/form-data`. A body of another multipart type has no fields.

## HTTP methods and operations

Every handler has exactly one of three annotations. A plain `@RequestMapping` stops the start.

| Annotation | For |
|---|---|
| `@PostMapping` | Everything that changes something |
| `@GetMapping` | A page, a file or data that only reads and is only opened by links and scripts. Also answers HEAD |
| `@GetOrPostMapping` | A page that only reads and is reached by a POST as well: a form sends its search fields to it, or a handler that has saved something forwards to it |

- Take `@GetOrPostMapping` only when a POST really arrives. A forward and an include keep the method of the request, so the
  target of a forward from a `@PostMapping` handler has to accept POST.
- A handler that changes something never has `@GetOrPostMapping`. Only a POST has to bring the CSRF token, so a link on any
  other site could start a change that also answers GET. If an address shows a form for GET and saves it for POST, write two
  handlers for the address, one with `@GetMapping` and one with `@PostMapping`: each then has its own right as well.
- The servlet answers any other method with 405 and the header `Allow`. The handler is not called, and does not check the
  method itself.
- Every operation has its own address. No parameter such as `method`, `action` or `submit` chooses between a list and a
  delete: the right, the HTTP method and the firewall rule would then have to fit all of them.

To take an operation out of an older controller, add its name to the address and stay in the same directory, because pages
hold relative links: `/admin/ManageClinic?method=update` becomes `/admin/ManageClinicUpdate`. (An answer that is no page
has none, so an operation that sends JSON may move to the directory it belongs to.) The old address keeps the operation it
had without the parameter, and refuses the parameter:

```java
@GetOrPostMapping(value = "/admin/ManageClinic", params = "!method")
```

A caller that was forgotten then gets 400, and a line in the log names the address. Where the address goes on taking other
values of the parameter, it refuses only those that chose an operation: `params = "method!=update"`. Addresses that
installed eForms, other systems or settings of a clinic use also keep the old form and call the new handlers. Such a
handler still chooses a write from a parameter, so it refuses GET and HEAD itself before it does anything, and
`MutatorActionGetRejectionContractUnitTest` lists it.

Keep an address that is already in use when you give it a better name. A handler can have several:
`@GetMapping({"/new/address", "/old/address"})`. Bookmarks, eForms and the REST answers of `PersonaService`,
`RecordUxService` and `ConsultationWebService` hold addresses of pages.

## Who may use a page

Every handler has exactly one of three marks, on the method or for all its handlers on the class. A mark on the method
replaces that of the class.

| Mark | Who reaches the handler |
|---|---|
| `@RequiresPrivilege("_admin")` | A user with the right to read the security object `_admin`. `level = SecurityInfoManager.WRITE` asks for the right to write. Of several objects, `{"_admin", "_admin.misc"}`, any one is enough |
| `@RequiresSignIn("why that is enough")` | Every signed-in user. The text says why the page needs no right, or which right the handler checks itself |
| `@PublicPage` | Everybody |

The right is checked before the form object is filled in and before a handler can see a file. A user without it gets the 403
page, and the log says `missing required sec object (_admin)`. The handler does not ask for the same right again.

### Checks that stay in the handler

- a second right that is needed as well
- a right that depends on the request, for example on the type of a document
- a right for one patient

A right can be granted or taken away for a single patient. `@RequiresPrivilege` asks without a patient, so it would turn
away a user who has the right for this patient only. Where the patient decides, the handler asks:

```java
@GetMapping("/example/PatientSummary")
@RequiresSignIn("checks _demographic for the patient")
public String show(@RequestParam("demographicNo") String patient, LoggedInInfo user, Model model) {
    if (!rights.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, patient)) {
        throw new SecurityException("missing required sec object (_demographic)");
    }
    …
}
```

Keep the wording of the message. The log repeats only a refusal of this form; any other text could contain something about
the patient and is left out.

### Public pages

`LoginFilter` is asked before the page servlet. Its list `EXEMPT_URLS` is the one place that says which addresses need no
session. A public page has the mark `@PublicPage` and is on that list. The mark alone opens nothing, and an address on the
list without the mark is refused.

### Pages of one province

`@OnlyInProvince(Province.ONTARIO)` on a class says that its pages need tables or services that only this province has. An
installation of another province, by its setting `billregion`, answers 404 for each of its addresses and every HTTP method,
before the right is checked. The class has one of the marks above as well.

### How the check works

Each mark carries a rule of Spring Security, for example `@PreAuthorize("isAuthenticated()")`. An interceptor of the page
servlet, `AccessInterceptor`, has Spring Security evaluate it for the user of the CARLOS session. For `@RequiresPrivilege`
the rule asks the bean `carlosMethodSecurity`, which asks `SecurityInfoManager`. So the rights stay where administrators
manage them.

Spring Security usually puts a proxy around a class for such rules. A proxy is called with the finished arguments, and that
is too late here: a user without the right would first get answers about the values of the form. So `@PreAuthorize` itself
does nothing on a controller, and start-up refuses it.

## Errors

A handler does not catch what it cannot handle. The page servlet answers for it, and does the same if a JSP fails while it
is drawn:

| What happened | Answer |
|---|---|
| The session ended while the request ran | The login page, or 401 for a script |
| The controller or a `@ControllerAdvice` has an `@ExceptionHandler` for the exception | What that method answers |
| A value or a form could not be read | 400 |
| `SecurityException`, `AccessDeniedException` | 403 with the refusal page |
| `ResponseStatusException`, for example with `HttpStatus.NOT_FOUND` for a record that does not exist | Its status |
| Anything else | 500 with the error page |

The refusal page and the error page show an incident number. The log has the same number with the type of the exception,
the controller and the provider number. The text of an exception appears neither on the page nor in the log, because it can
contain anything, a patient's name included. So write what you need for a diagnosis to the log yourself, through `LogSafe`.

A module with an error page of its own has a class with `@ControllerAdvice` for its package. `OntarioBillingFailures` and
`McedtFailures` are examples. Their methods call `IncidentLog.expected(…)`, so that these cases get a number as well.
An `@ExceptionHandler` answers like any other handler: it returns the name of a page, or takes the response and writes to
it.

## Language

A page, its messages and the numbers typed into it have one language: the one the user has chosen, otherwise the first of
the browser's languages that CARLOS has texts in, otherwise English. `request_locale=fr` in an address chooses it for the
rest of the session of a signed-in user, and `request_only_locale=fr` for one request.

A handler that needs the language takes a `Locale`, a JSP has `pageContext.response.locale`, and other code calls
`LocaleUtils.resolveBundleLocale(request)`. Do not use `request.getLocale()`: it is the first language of the browser,
whether CARLOS has texts in it or not.

`LocaleContextHolder.getLocale()` is the language of the server, not the user's. Classes that pages share with web
services and jobs take it from there, `Demographic.getAgeAsOf(…)` for example, and their texts are stored in forms and
bills. Pass them the `Locale` of the handler only for a text that the user just reads.

## What start-up refuses

CARLOS reads all handlers when it starts. A mistake stops the start with an `InvalidPageException`, which names the method
and every mistake in it:

```text
io.github.carlos_emr.carlos.admin.web.ClinicNoticesController.save: nothing says who may use it: @RequiresPrivilege, @RequiresSignIn or @PublicPage
```

| Message | What to do |
|---|---|
| `nothing says who may use it` | Add one of [the three marks](#who-may-use-a-page) |
| `more than one mark says who may use it` | Leave one mark. Several objects for one right go into one `@RequiresPrivilege` |
| `a superclass or interface says who may use it, not the handler or its class` | Repeat the mark on the handler or its class. A mark is not inherited |
| `@RequiresPrivilege names no right`, `"x" is not the name of a right`, `"x" is not a level a right can have` | Name a security object such as `_admin`, and a level with a constant of `SecurityInfoManager` |
| `answers GET /x, which already belongs to …` | Another handler has this address and method |
| `write the whole address on the method, not a part of it on the class` | Remove the mapping from the class |
| `the address "x" must start with one slash` | Write the address from the root of the application |
| `a page is chosen by address and HTTP method only` | Remove `headers`, `consumes`, `produces` or `version` |
| `params can only refuse a parameter the address no longer takes` | Give [the operation an address of its own](#http-methods-and-operations) |
| `a handler returns the name of its answer, or nothing if it writes the answer itself …` | Return a `String`, or [write to the response](#downloads-and-json) in a `void` handler. Nothing here reads a `ResponseEntity` or a `@ResponseBody` |
| `a handler that returns nothing needs the response to write its answer to` | Add the argument `HttpServletResponse` |
| `nothing says where the argument … comes from` | Use an argument from [the list](#what-a-handler-can-take), or add `@RequestParam` or `@ModelAttribute` |
| `the argument … can be missing, and there is no int for that` | Use `Integer` |
| `… is not a class made for a form` | Write [a form class](#form-objects): no entity and nothing that extends one, no abstract class and no enum |
| `… needs a constructor without arguments` | Give the form class one, or make it a record |
| `… cannot be read from a request as …`, `… but an empty field has no number` | Use a field type from [the table](#form-objects) |
| `… cannot be read from an address as …` | Use a type for one value. An address has no place for a list or a file |
| `a BindingResult belongs directly after the form object it is about` | Move it there. Anywhere else Spring would answer an unreadable value itself, or fail |
| `nothing acts on @Transactional on a page controller` | Remove the annotation, whatever its name is. What it promises would not happen; it belongs on a service |

The start does not create the controllers. A constructor argument that no bean fits, or more than one, would only fail when
somebody opens the page. `PageControllerWiringUnitTest` finds it earlier.

## The route table

`src/test/resources/mvc/page-routes.tsv` has a row for each address, with its HTTP methods and its handler. The first
lines of the file name the columns. The table is read from the controllers. It makes a changed address visible in a review,
and tests and scripts use it as the list of all addresses.

Do not edit the rows. After a change of an address, a method or a handler run

```bash
mvn test -Dtest=PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true
```

and commit the table with the change. This run writes the table and still fails, because it compares with the old one. The
next run passes. `python3 scripts/validate_page_routes.py` checks the table against the source without a build.

The same test fails when an answer names a page or an address that does not exist, and when the name comes from the request.

A test asks for an address with `PageRoutes.of("/tickler/AddTickler")` or `PageRoutes.has(address)`. A Node script uses
`scripts/lib/page-routes.js`.

## Other lists that name addresses

Some protections name single addresses. Nothing tells you that a new address is missing in one of them, so look through this
list. An operation that moved to an address of its own needs the entries of its old address.

| List | The address belongs there if |
|---|---|
| `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf` | Users write free text or formatted text into the page, or it uploads files. Without a rule for this address and field, the firewall of a packaged server refuses ordinary clinical wording with 403. `scripts/waf-exclusion-routes.test.js` only proves that every address in a rule exists |
| `debian/assets/nginx/carlos-emr.conf` | It signs users in or out, or can keep the browser waiting for a very long time |
| `src/main/resources/carlos.properties`, `WAF_RATE_LIMIT_PATHS` | It needs a limit of its own, such as a page where somebody could try passwords |
| `src/main/webapp/WEB-INF/Owasp.CsrfGuard.properties`, `org.owasp.csrfguard.unprotected.*` | Another system posts to it without a page of CARLOS. The handler must then check the sender itself |
| `LoginFilter`, `EXEMPT_URLS` | It is [public](#public-pages) |
| `LoginFilter`, `EXEMPT_URLS_FOR_REQUEST_TIMEOUT` | Pages ask for it by themselves, for example every minute. It must not keep the session of an idle user alive |
| `HttpMethodGuardFilter` | Its last part starts with a word such as `add`, `save` or `delete`, although it only reads. Another name is the better solution |
| `web.xml`, `exclusions` of `LogoutBroadcastFilter` | It answers with HTML that is no page of its own, such as a letter template. Otherwise a script is added to it (#3099) |
| `CdsImportMaintenanceFilter` | It must work while a CDS import holds the system |
| `CrossOriginOpenerPolicyFilter`, `ResponseDefaultsFilter` | It works with a window of another web site, posts to one, or uses the camera |

## JSPs and links

- JSPs are below `/WEB-INF/jsp` and nowhere else, fragments included. `WebXmlServletMappingUnitTest` fails for a new JSP
  outside. The address of a page is that of its controller.
- A JSP shows the values of the model with EL and encodes each of them, for example with `<carlos:encode value="…"/>`. It
  does not look up services or data.
- Links, forms, redirects and scripts use the address, with `${pageContext.request.contextPath}` in front.
- Never build a link from `request.getRequestURI()` in a JSP. While the page is drawn this is the path below `/WEB-INF/jsp`,
  and the link ends in a 404 (#4132).
- `<rewrite:reWrite jspPage="/module/page"/>` adds the context path as well. Its target starts with a slash.
  `FullPathReWriteJspRegressionTest` fails for a relative target and for one that no controller has.
- A form that writes has `method="post"` and a real address in `action`, and stands in a complete document with `<head>` and
  `<body>`. The CSRF token is then added by itself. For requests from scripts see
  [CSRF protection](csrf-protection-architecture.md).

### Addresses of sections

Some sections are known by the address of their directory, for example `/administration/`. This is an ordinary address:
`ViewAdministrationIndexController` declares it together with `/administration` and `/administration/index`. When you move
such a page, look for links to the directory in menus, pop-up windows and relative links, and keep the address. Do not make
`/section/index` the new public address, and do not add a general rule for all directories.

The root of the application and `/index` belong to `RootEntryRedirectFilter`, which shows the login page before a controller
is asked. Nobody has to open `/index` directly.

## Families of pages

The rule is one handler for one address. It is easy to find and has its own right and test. Two older families use a
registry:

- `FormViewRoutes`: `ViewFormController` answers `/form/*` for a closed list of medical forms.
- `EFormViewRoutes`: `ViewEFormPageController` has explicit addresses, each with its JSP and its right.

For something new with many similar pages, follow the second. A wildcard must check the name against a closed list and never
look for a file with that name.

### Native forms

A medical form that is installed as a package needs no controller. The addresses `/form/native…` serve all of them. The form,
the patient and the record are parameters. [The runtime contract](native-forms/spec/runtime.md#http) lists them.

- An address of an earlier page keeps working. The package names it, the policy of the site grants it, and
  `NativeFormAddressFilter` leads it to `/form/native` before the page servlet looks for a controller.
- A package with a fault keeps its addresses. They answer with an explanation, and a save from an old window is refused.
  Neither the earlier page nor its writer answers instead.
- `OriginalFormTable.requireWritable` refuses a new row of an earlier writer where the engine keeps the records, or will
  keep them. Every writer of an original form calls it before it adds a row. If no package takes the address any more,
  `RemovedForms` says so before an empty original page asks for answers that its writer would refuse.
- `PrivacyStatementAppendingFilter` adds nothing to a page of the engine. A page that is printed ends with
  `src/main/webapp/WEB-INF/jsp/form/engine/printed-end.jspf`.
- `nativeSave`, `nativeDraft`, `nativeInvoke`, `nativeReport` and `nativeWindow` take one JSON object by POST and answer
  with JSON, also when they refuse. Only a report answers with a PDF.

## Testing a page

| Question | Tool |
|---|---|
| Does the handler do the right thing? | A unit test that creates the controller with mocks |
| Is the right declared? | `DeclaredRights` |
| Do address, method, right, form object and files work together? | `PageServletFixture` |
| Does it work in a container, with filters, forwards or a lost connection? | `PageTomcat` |
| Does the JSP show it? | `JspRenderServer` |
| Can a user do it? | A browser check |

The classes are in `src/test/java/io/github/carlos_emr/carlos/app/mvc/`, `JspRenderServer` in
`src/test/java/io/github/carlos_emr/carlos/test/web/`.

A handler is an ordinary method, so most tests need nothing else:

```java
@Test
void shouldSendBrowserToList_afterSave() {
    when(notices.save(user, form)).thenReturn(7);

    String answer = controller.save(form, new BeanPropertyBindingResult(form, "form"), messages, user, new ConcurrentModel());

    assertThat(answer).isEqualTo("redirect:/admin/ClinicNotices?saved=7");
}
```

Such a call does not go through the declared right. `DeclaredRights` asks for it as the servlet does:

```java
assertThatThrownBy(() -> DeclaredRights.check(controller, "save", rights, request))
        .isInstanceOf(SecurityException.class).hasMessageContaining("_admin");
```

`PageServletFixture` is the real page servlet without a container. Spring creates the controller from the beans of a root
context, as in the application. `carlosMethodSecurity` is the bean that answers for the declared rights:

```java
GenericApplicationContext root = new GenericApplicationContext();       // rights, notices: mocks
root.registerBean("carlosMethodSecurity", CarlosMethodSecurity.class, () -> new CarlosMethodSecurity(rights));
root.registerBean(ClinicNoticeService.class, () -> notices);
root.refresh();
try (PageServletFixture pages = new PageServletFixture(root, ClinicNoticesController.class)) {
    MockHttpServletRequest request = pages.signedIn("POST", "/admin/ClinicNoticesSave");
    request.addParameter("title", "");

    assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/clinicNotices.jsp");
    assertThat(pages.send(pages.signedIn("GET", "/admin/ClinicNoticesSave")).getStatus()).isEqualTo(405);
}
```

`PageServletFixture.with(type, supplier)` is shorter: it takes a controller that the test creates. It has no root context,
so it suits pages with `@PublicPage` or `@RequiresSignIn`.

Cover at least: the page for a user with the right, the refusal without it, the values that are missing or unreadable, the
wrong HTTP method for a write, and that nothing was saved in the refused cases. A family of pages also needs the 404 for an
unknown name. With `JspRenderServer` check that a page shows its values encoded. For browser checks read
[Clinical workflow browser checks](ui-tests/clinical-workflow-browser-checks.md); `scripts/playwright-suite.json` lists
them.

## Moving an old JSP page

- Move the JSP below `WEB-INF/jsp` and write a handler for it, also if the page is only shown.
- Replace links to `something.jsp` and `something.do` by the address without extension. Search JSPs, scripts, Java code and
  settings.
- Keep a name that users know.
- If installed eForms ask for the old address, answer it on the server as described in
  [OSCAR 19 eForms in CARLOS](eform-oscar19-compatibility.md). Do not add a general rule.
- If the page was the home of a section, read [Addresses of sections](#addresses-of-sections) first.
- Move the rights check from the page to the mark on the handler. A tag in the JSP can hide a button, but does not protect
  the operation behind it.
