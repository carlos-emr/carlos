# Web pages

A page of CARLOS has an address, a controller that answers it and usually a JSP that draws it. Spring MVC connects the
three. This guide begins with a small complete page and its tests: copy them and change them. Everything after that is
for looking things up. If you know Spring MVC, read also
[what is different here](#what-is-different-from-plain-spring-mvc). The REST and SOAP services below `/ws` are not
pages.

## Add a page

1. Write [the controller](#the-controller) in the package of its module. Rules and [all writes](#writes) go into a service. See
   [which work belongs where](architecture/mvc.md) and [how to name the classes](architecture/layer-names.md).
2. Write [the JSP](#the-jsp) below `src/main/webapp/WEB-INF/jsp/`, in the folder of its module.
3. Write [the tests](#the-tests).
4. Write the address into [the route table](#the-route-table) with this command, and commit the table. The run itself
   fails, because it compares with the table as it was.

   ```bash
   mvn test -Dtest=PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true
   ```

5. Look through [the other lists that name addresses](#other-lists-that-name-addresses), above all the firewall rules.

No configuration file has to name the page. CARLOS checks every controller when it starts. A mistake stops the start
with a message that names the method and says what is wrong.

### The controller

This page shows the notices of a clinic, with a form to add one. It is made up for this guide, and its service
`ClinicNoticeService` is not shown.

```java
@Controller
public class ClinicNoticesController {

    private final ClinicNoticeService notices;

    public ClinicNoticesController(ClinicNoticeService notices) {
        this.notices = notices;
    }

    @GetMapping("/admin/ClinicNotices")
    @RequiresPrivilege("_admin")
    public String show(Model model) {
        return page(model);
    }

    @PostMapping("/admin/ClinicNoticesSave")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String save(@Valid @ModelAttribute ClinicNoticeForm form, BindingResult problems, LoggedInInfo user,
                       PageMessages messages, Model model) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return page(model);
        }
        notices.save(user, form.title(), form.urgent());
        return "redirect:/admin/ClinicNotices";
    }

    private String page(Model model) {
        model.addAttribute("titles", notices.titles());
        return "admin/clinicNotices";                       // /WEB-INF/jsp/admin/clinicNotices.jsp
    }
}
```

```java
/** What the form sends. */
public record ClinicNoticeForm(
        @Label("encounter.guidelinelist.title")
        @NotBlank(message = "errors.required")
        @Size(max = 60, message = "errors.maxlength")
        String title,

        boolean urgent) {
}
```

- One object answers all requests, also those that run at the same moment. Its fields are `final` and hold what it works
  with, which comes through its only constructor. What belongs to a request is an argument or a local variable: in a
  field, the data of one patient could appear on the page of another.
- Each handler says [who may use it](#who-may-use-a-page). The right is checked before the handler is called.
- Each operation has an address of its own. What changes something is a [`@PostMapping`](#http-methods-and-operations).
- [The form class](#form-objects) has exactly the fields of the form. Whoever sends a request can fill in all of them,
  so it is never an entity. [The rules](#rules-for-the-values) on its fields are checked before the handler runs.
- After a write the browser is redirected, so that a reload does not write again.
- Nothing else uses a controller, not even another controller. What they share is in a service or a class of its own.

### The JSP

`src/main/webapp/WEB-INF/jsp/admin/clinicNotices.jsp`:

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
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ClinicNoticesSave" method="post">
    <carlos:messages value="${fieldErrors.title}" cssClass="errorMessage"/>
    <label for="title"><fmt:message key="encounter.guidelinelist.title"/></label>
    <input id="title" name="title" type="text" value="${carlos:forHtmlAttribute(clinicNoticeForm.title)}">
    <input id="urgent" name="urgent" type="checkbox" value="true"<c:if test="${clinicNoticeForm.urgent}"> checked</c:if>>
    <label for="urgent"><fmt:message key="admin.clinicNotices.labelUrgent"/></label>
    <button type="submit"><fmt:message key="admin.clinicNotices.btnSave"/></button>
</form>
<ul>
    <c:forEach items="${titles}" var="title"><li><carlos:encode value="${title}"/></li></c:forEach>
</ul>
</body>
</html>
```

- The form object is in the model as `clinicNoticeForm`, so the page shows again what the user typed.
- Every value is encoded for its place: with `<carlos:encode>` in the text and `carlos:forHtmlAttribute` in an
  attribute.
- The form needs no code for the CSRF token. CARLOS adds it to every form with `method="post"` and a real address.
- The texts are in the `oscarResources` files, in every language. [The translation standards](I18N-STANDARDS.md) say how
  to name them.
- The page has no Java and no script inside. [Pages that only draw](architecture/pages.md) is the standard for a page with
  scripts, windows, parts that are loaded later or more than a few values.

### The tests

[`PageControllerExampleTest`](../src/test/java/io/github/carlos_emr/carlos/app/mvc/PageControllerExampleTest.java) has
this page and these tests, ready to run:

```java
private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
private final ClinicNoticeService notices = mock(ClinicNoticeService.class);
private final ClinicNoticesController controller = new ClinicNoticesController(notices);
private MockHttpServletRequest sent;

@Test
void shouldGoBackToTheList_afterSaving() {
    BindingResult problems = PageRequests.noProblems();
    PageMessages messages = PageRequests.messages();

    String answer = controller.save(new ClinicNoticeForm("FAKE Closed on Friday", true), problems, new LoggedInInfo(),
            messages, new ConcurrentModel());

    assertThat(answer).isEqualTo("redirect:/admin/ClinicNotices");
}

@Test
void shouldShowTheFormAgain_whenTheTitleIsMissing() throws Exception {
    when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);

    assertThat(sendForm(" ").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/clinicNotices.jsp");

    assertThat(sent.getAttribute("fieldErrors")).isEqualTo(Map.of("title", List.of("Title is required")));
    verify(notices, never()).save(any(), any(), anyBoolean());
}

@Test
void shouldSaveWhatTheFormSends_whenTheUserMayWrite() throws Exception {
    when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);

    assertThat(sendForm("FAKE Closed on Friday").getRedirectedUrl()).isEqualTo("/carlos/admin/ClinicNotices");

    verify(notices).save(any(), eq("FAKE Closed on Friday"), eq(true));
}

@Test
void shouldSaveNothing_whenTheUserMayOnlyRead() throws Exception {
    when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);

    assertThat(sendForm("FAKE Closed on Friday").getStatus()).isEqualTo(403);

    verifyNoInteractions(notices);
}

private MockHttpServletResponse sendForm(String title) throws Exception {
    try (PageServletFixture pages = PageServletFixture.with(rights, ClinicNoticesController.class, () -> controller)) {
        sent = pages.signedIn("POST", "/admin/ClinicNoticesSave");
        sent.setParameter("title", title);
        sent.setParameter("urgent", "true");
        return pages.send(sent);
    }
}
```

- A handler is an ordinary method. Call it to test what it does. Nothing checks the rules of the form then.
- `PageServletFixture` is the real page servlet without a container. Send a request through it to test what the
  annotations say: the address, the right, the form and its rules.
- [Testing a page](#testing-a-page) has the tools for the JSP, for a container and for a browser.

## What a handler can take

| Argument | What it is |
|---|---|
| `HttpServletRequest` | The request. The session is `request.getSession(false)`; there is no argument for it |
| `HttpServletResponse` | The response, for a handler that sets a status or writes the answer itself |
| `LoggedInInfo` | The signed-in user. On a public address `null` if nobody is signed in, otherwise never `null` |
| `Locale` | The language of the page |
| `Model` | The values for the JSP. Each becomes a request attribute |
| `PageMessages` | [Messages](#messages) for the user |
| `@ModelAttribute XxxForm` | [The form object](#form-objects). With `@Valid` if its fields have [rules](#rules-for-the-values) |
| `BindingResult` | Directly after the form object: the values that could not be read or break a rule |
| `@RequestParam("name")`, `@PathVariable("name")` | One value of the request or of the address |
| `@RequestParam("file") MultipartFile`, `List<MultipartFile>` | [Uploaded files](#uploads) |

A `@RequestParam` that may be missing says `required = false` or has a `defaultValue`. A number that may be missing is
an `Integer` or `Long`: there is no `int` for "nothing". The types are those of [form fields](#form-objects). A text
that is no such value, or a file under the name of a text, is a 400.

## Form objects

Up to three plain values are arguments of the handler, each with `@RequestParam`. For more, write a form class.

A form class is made for one form. It is named `XxxForm`, is in the package of its controller, and is a record or, if
the handler has to change it, a class with setters. It has exactly the fields of the form, and it never is, extends or
contains an entity: a sender could then also set what the page does not show.

| Field type | Value | Not sent |
|---|---|---|
| `String` | The text as it was sent. Several texts of one name are joined with `", "` | `null` |
| `String[]`, `List<String>` | Every text of that name. A comma does not divide a text | `null` |
| `boolean`, `Boolean` | True for `true` in any case, otherwise false. A box to tick needs `value="true"` | `false`, `null` |
| `Integer`, `Long`, `BigDecimal` | A number as it is written in the user's language, with or without grouping. It has no exponent and at most 64 characters | `null` |
| An enum | The constant with that name | `null` |
| `List` of `Boolean`, `Integer`, `Long`, `BigDecimal` or an enum | Each text of that name, read as one such value | `null` |
| `MultipartFile`, `List<MultipartFile>` | [The uploaded files](#uploads) | `null` |

- An empty number, `Boolean` or enum field is `null` as well, and in a list it is a `null` in its place. An empty text
  field is an empty text.
- Nothing is guessed. `7 mg`, `7.5` for a whole number, two texts for one number and `12,5` on an English page are not
  readable.
- An unreadable value is a 400. To show the page again instead, take a `BindingResult` directly after the form, as
  [the controller above](#the-controller) does, and give it to `messages.addErrors(problems)`.
- There is no type for a date. Take a `String` and let the service read it.
- The component of a record has exactly the name that the form sends. With setters the first letter can have either
  case. Names such as `patient.name` or `rows[3]` lead nowhere.
- A repeated field differs by the way it is read: a form object joins all texts, while `@RequestParam String` and
  `request.getParameter` give the first.

A form that creates something can arrive twice, after a double click or a reload. A form with all fields of a record can
arrive late, after somebody else has changed the record. [Form submission guard](form-submission-guard.md) has the
answer to both.

### A handler names its fields

A handler says which fields it takes. A `@RequestParam` of the type `Map` or `MultiValueMap` hides that and takes whatever a
sender adds, and an `HttpSession` hides what is read from the session. CARLOS does not start with such an argument.

- **Fields with fixed names** go into a form record.
  [ReportProvidersForm](../src/main/java/io/github/carlos_emr/carlos/report/pageUtil/ReportProvidersForm.java) has the name of a
  report and the providers that are ticked for it:

  ```java
  public record ReportProvidersForm(String action, List<String> provider) {
  }
  ```

- **Boxes of one kind** have one name and arrive as a list, as the providers of this form do.
- **Numbered names** are for rows in which several fields belong together. One small static method of a record takes the
  `HttpServletRequest` and returns the rows. Its comment names the pattern of the names, and it is tested. The handler calls it
  and reads no such field itself.
  [BillingFormServiceCodeInput](../src/main/java/io/github/carlos_emr/carlos/billing/web/BillingFormServiceCodeInput.java) reads
  `group1_service0` with `group1_service0_order` this way.
- **A form of a CARLOS page changes its field names together with its page.** An old name is kept only for a proven caller
  outside CARLOS, such as an installed eForm, and then with a contract test that sends what this caller sends.
- **A page that replaces a stored list also sends one empty value of that name**, because a browser sends nothing for a box
  without a tick. A save without that field is refused with 400, and what is stored stays.
  [The test](../src/test/java/io/github/carlos_emr/carlos/report/pageUtil/DbManageProviderControllerUnitTest.java) shows these
  requests. A single box that is missing still means "off", and for a caller outside CARLOS a missing field keeps the meaning
  that it has today.

### Rules for the values

What a value has to look like is written on the field of the form class, with the annotations of Bean Validation
(`jakarta.validation.constraints`), and the handler takes the form with `@Valid`. A value that breaks a rule is treated
like one that cannot be read: a 400, or the page again if the handler takes a `BindingResult`.

```java
public record ReminderForm(
        @Label("admin.reminders.labelFirst") @NotNull(message = "errors.required") Integer firstDay,
        @Label("admin.reminders.labelLast") @NotNull(message = "errors.required") @Max(value = 365, message = "errors.max")
        Integer lastDay,
        @NotEmpty(message = "admin.reminders.msgNobody")
        List<@Pattern(regexp = "[^,]+,[^,]+", message = "admin.reminders.msgNobody") String> checked) {  // "nurse,3"

    @AssertTrue(message = "admin.reminders.msgOrder")       // a rule between two fields
    public boolean isInOrder() {
        return firstDay <= lastDay;
    }

    public List<@Valid Recipient> getRecipients() {         // the parts of a text have rules of their own
        return checked.stream().map(text -> text.split(",")).map(part -> new Recipient(part[0], part[1])).toList();
    }
}

public record Recipient(
        @NotBlank(message = "admin.reminders.msgNobody") String role,
        @WholeNumber(min = 1, max = 9, message = "admin.reminders.msgTeam") String team) {
}
```

- The rules are checked in three steps, and a step with an error is the last one: the fields of the form; the fields of
  its parts; the rules between fields. So a method of the form never meets a value that cannot be read or breaks a rule,
  and may calculate with it as above. The getters of parts are asked together, and so are the rules between fields;
  none can rely on another.
- The user therefore reads about the fields first, and about a rule between fields only when all fields are in order. An
  existing page that shows both at once needs an entry in [the differences](spring-mvc-migration.md#differences) when
  its checks become rules of the form.
- Except for `@NotNull`, `@NotBlank` and `@NotEmpty`, a rule accepts `null`. A method of the form meets `null` for a
  missing field that has none of these three.
- `@NotBlank` also refuses a text of wide or unusual spaces, which `trim()` leaves over.
- A number is an `Integer`, a `Long` or a `BigDecimal` field, with `@Min`, `@Max` or `@Positive`. If the page tells a
  missing number from an unreadable one, or if it is a part of a text, it is a text with `@WholeNumber`, which reads
  what `Integer.parseInt` reads. The number rules of the library stop the start there: they calculate with all digits
  that somebody sends, and twice as many take four times as long.
- `message` is a key of the `oscarResources` files. The user reads the text in the language of the page. It is needed
  only if the handler takes `BindingResult` and `PageMessages`, because nobody sees it otherwise.
- `{0}` in a text is the name of the field: the text of its `@Label`, which is the key that the page uses for the
  field. The attributes of the rule follow in alphabetical order. `@Size` and `@WholeNumber` have `{1}` for `max` and
  `{2}` for `min`, `@Max` has `{1}` for `value`. The texts `errors.range` and `errors.minlength` have the smaller number
  as `{1}` and say something wrong with `@Size`; `errors.maxlength` is right.
- A field has one error at a time: that it cannot be read, or else the first broken rule in the order in which they are
  written. So `@NotBlank` comes first, then `@WholeNumber`, and then `@WholeNumber(min = 1)` with a text of its own.
  All rules of a field are asked, though: a rule of your own has to stand any text.
- An error of a field is in `fieldErrors`. That of a part or of a rule between fields is in `actionErrors`. A page that
  shows all in one list uses `<carlos:messages value="${actionErrors}" fields="${fieldErrors}" cssClass="…"/>`.
- [The right](#who-may-use-a-page) is checked before the form is filled in. A right that the handler checks itself also
  comes first: ask for it, then look at `problems`.
- What needs the database or another service, such as whether a name is taken, is checked by the service.
- A second operation that accepts less or more has a form class of its own. There are no groups.

What a form can have is a closed list. It goes for the fields and the getters of the form and of its parts:

- text, numbers, booleans, enums, dates and uploaded files, alone, in an array or in a `List`. A field that the request
  fills in has one of [the types above](#form-objects);
- its parts, which are other classes made for a form and with rules of their own: `@Valid Row` or `List<@Valid Row>`.

A method that is no getter, such as `rowsByName()`, can give anything else, and nothing checks that.

A rule is on a field, and a rule between fields on a `boolean isX()`. `@Valid` is on a field, or on a `getX()` of the
form itself, which can have another rule such as `@NotEmpty` beside it. There must be no field with the name `x` then,
because the library asks for both together. Every other shape and place stops the start, and the message names it. So
does a rule on a `@RequestParam` or behind `@FormField`, `@Valid` on a class without rules, a class with rules without
`@Valid`, a rule that does not fit the type of its field, and a missing text or label.

## What a handler answers

A handler returns a `String`, or nothing if it writes the answer itself.

| Return value | Answer |
|---|---|
| `"admin/clinicNotices"` | The page `/WEB-INF/jsp/admin/clinicNotices.jsp` |
| `"redirect:/admin/ClinicNotices"` | The browser goes to another address of CARLOS |
| `"forward:/admin/ClinicNotices"` | Another address answers inside the server. Also for a static page, for example `"forward:/close.html"` |
| `null` | The handler has answered through its `HttpServletResponse` |

A page name is always a constant of the program. Never build one from a value of the request: the sender would choose
the page. The servlet also refuses every name and address that is not a plain path of letters, digits, `_`, `-`, `.` and
`/`. A forward can have parameters after a `?`. Of what is below `/WEB-INF` it reaches only the pages in
`/WEB-INF/jsp/`.

A status goes to the response: `response.setStatus(400); return "admin/clinicNotices";` for a page of your own, or
`response.sendError(404); return null;` for the general error page.

With the response as an argument, `null` and `void` mean that the handler has answered. If it wrote nothing, the user
sees an empty page and nothing reports it. So every way through such a handler ends with an answer.

### Redirects

Write a fixed address directly. Add parameters with `LocalAddress`, which encodes the values:

```java
return "redirect:" + LocalAddress.of("/messenger/ViewMessage")
        .with("messageID", message)               // an empty value if there is none
        .withOptional("from", from);              // left out if there is none
```

The address starts with one slash and has no context path. A redirect to another web site is refused with an error. The
model does not go along, and neither do messages.

### Forwards

A forward or include keeps the original HTTP method. The target checks its own right and accepts only the methods
its callers need. Test each one. Pass values to the target in the model where possible. After an include the page
finds the values of its own model again.

The container ignores the status and the redirects of an included address. Where another address is the whole answer,
forward to it: with an include, a failure looks like a success and a redirect like a blank page.

### Downloads and JSON

Data has an address of its own. `JsonResponseWriter` writes JSON and `ReportPdfResponse` a PDF:

```java
@GetMapping("/admin/ClinicNoticesData")
@RequiresPrivilege("_admin")
public void data(HttpServletResponse response) throws IOException {
    JsonResponseWriter.write(response, notices.titles());
}

@GetMapping("/admin/ClinicNoticesPrint")
@RequiresPrivilege("_admin")
public void print(HttpServletResponse response) throws IOException {
    ReportPdfResponse.write(response, "attachment; filename=\"notices.pdf\"", notices::print);     // print(OutputStream)
}
```

`ReportPdfResponse` sends a PDF only when it is complete. A handler that writes another kind of file does the same by
itself:

- It builds the content first, then sets the headers, then writes. An exception before the first byte still gets the
  error page with its status, and what the headers said about the file is taken back.
- Notes such as "printed" and audit entries come before the headers, or are caught and logged after the last byte. A
  failure at that point cannot be shown any more: the connection is cut, so that half a file does not look complete.

`JsonResponseWriter.write(response, status, body)` writes a refusal that a script reads. UTF-8 is set already, and so are
the headers against caches and guessed types. Some older addresses still send a page in one case and a file in another
(#2064); do not add one.

## Messages

`PageMessages` translates and collects what the handler has to say:

| Method | Effect |
|---|---|
| `addError(key, values…)`, `addNote(key, values…)` | A message from the `oscarResources` files, with values for `{0}`, `{1}` |
| `addErrorText(text)`, `addNoteText(text)` | A sentence that is complete already |
| `addFieldError(field, key, values…)` | An error that belongs to a field |
| `addErrors(problems)`, `addErrors(refused)` | The unreadable and refused values of a form object, or the reasons why an upload was refused |
| `text(key, values…)` | Only the translated text |
| `hasErrors()` | Whether an error was added |

The JSP finds them as `actionErrors`, `actionMessages` and `fieldErrors` and shows them with
`<carlos:messages value="…" cssClass="…"/>`. The tag encodes them, so a message never contains HTML, and it draws
nothing if there are none. For the same reason a text that Java code reads from the resource files has no tags, and a
value goes into it as it is. `JspMessageListEncodingPolicyUnitTest` and `MessageMarkupUnitTest` check the pages and the
texts. In the resource files an apostrophe is written twice, as described in
[the translation standards](I18N-STANDARDS.md). A key that no file has is shown as it is.

## Uploads

```java
@PostMapping("/admin/ClinicNoticesImport")
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public String importFile(@RequestParam("file") MultipartFile file, LoggedInInfo user) throws IOException {
    try (InputStream content = file.getInputStream()) {
        notices.importFrom(user, content);
    }
    return "redirect:/admin/ClinicNotices";
}

@ExceptionHandler                                           // a file that is empty, too large or cut off
public String refused(UploadRefusedException refused, PageMessages messages, Model model) {
    messages.addErrors(refused);
    return page(model);
}
```

The form has `enctype="multipart/form-data"`. Up to 50 MiB, 256 files and 256 text fields are accepted, with 16 MiB of
text in all. The text fields are read once, before the page servlet, because the CSRF check needs the token among them;
the filters and the handler see the same ones, as ordinary parameters. The files are stored only when the address, the
HTTP method and the right have been checked, and only for a handler that takes files.

- Take a file as `@RequestParam("file") MultipartFile`, with `required = false` if it may be missing, or as a field of
  the form object. A file input that the user left empty counts as missing.
- A file is temporary and is deleted when the request ends. Copy it to where it belongs. Check the name and the target
  with `PathValidationUtils`, see [Path validation](path-validation-utils.md): the name comes from the sender.
- If a file is empty, or something else is wrong with the files, a handler that takes files does not run. The
  `@ExceptionHandler` of the controller shows the reasons. Without one the user gets a page with the reasons and status
  400.
- Such a method takes the exception and what stands in [the list](#what-a-handler-can-take), but no form object and no
  files, because Spring fills in neither there. A value that the page needs again, such as the number of the patient, is
  a `@RequestParam(required = false) String`. It is `null` if nothing of the form could be used.
- The method runs instead of the handler, so none of the checks inside the handler has run. With `@RequiresSignIn` it
  makes those checks itself before it returns a page.
- A form that did not arrive whole, or that is larger than allowed, is refused for every handler, also for one that
  takes no files: it would take the missing fields for empty ones. Only a page with `@BarePage` still runs, without
  fields.

## Who may use a page

Every handler has exactly one of three marks, on the method or for all its handlers on the class. A mark on the method
replaces that of the class.

| Mark | Who reaches the handler |
|---|---|
| `@RequiresPrivilege("_admin")` | A user with the right to read the security object `_admin`. `level = SecurityInfoManager.WRITE` asks for the right to write. Of several objects, `{"_admin", "_admin.misc"}`, any one is enough |
| `@RequiresSignIn("why that is enough")` | Every signed-in user. The text says why the page needs no right, or which right the handler checks itself |
| `@PublicPage` | Everybody |

The right is checked before the form object is filled in and before a file is stored. A user without it gets the 403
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

Keep the wording of the message. The log repeats only a refusal of this form; any other text could contain something
about the patient and is left out.

### Public pages

`LoginFilter` is asked before the page servlet. Its list `EXEMPT_URLS` is the one place that says which addresses need
no session. A public page has the mark `@PublicPage` and is on that list. The mark alone opens nothing, and an address
on the list without the mark is refused.

### Pages of one province

`@OnlyInProvince(Province.ONTARIO)` on a class says that its pages need tables or services that only this province has. An
installation of another province, by its setting `billregion`, answers 404 for each of its addresses and every HTTP method,
before the right is checked. The class has one of the marks above as well.

### A rare mark

`@BarePage` leaves out the check for requests from other web sites, the page headers and the uploads. It is for an
address that a machine calls, such as those of the ONE ID protocol, and its handler has to protect itself.

## HTTP methods and operations

A browser opens a form at a controller address. The JSP renders the form and submits to the address of the operation.
For a successful save, prefer a redirect to a GET so that refresh repeats the read. On validation failure, render the
form with the submitted values and errors. Preserve an existing popup callback, file response or API response when
a redirect would break its caller.

| Annotation | For |
|---|---|
| `@PostMapping` | Every write. Also a search that takes sensitive criteria only in the request body |
| `@GetMapping` | A page, a file or data that only reads and is only opened by links and scripts. Normally also answers HEAD |
| `@GetOrPostMapping` | A page that only reads and is reached by a POST as well: a form sends its search fields to it, or a handler that has saved something forwards to it |

- Only a POST has to bring the CSRF token. A link on any other web site could start a change that also answers GET, so a
  handler that changes something is always a `@PostMapping`. If an address shows a form for GET and saves it for POST,
  write two handlers for the address: each then has its own right as well.
- Use `@GetOrPostMapping` only for the same read when callers need both methods. Trace and test a caller of each.
  A forward or include keeps the original method. A POST form can still expose a patient identifier in its action URL.
  Send sensitive search values in the body and check the request the browser actually sends.
- The servlet answers `OPTIONS` with the allowed methods. It refuses unsupported methods with 405 and the header
  `Allow`. Keep Spring's implicit HEAD support for GET. Four addresses explicitly refuse HEAD with `@NoHead` alongside
  `@GetMapping`: `/form/cdsExportSettings` and `/form/exportForms`, because the export protocol asks for it, and
  `/oneId/callback` and `/oneId/callbackContinue`, because reading them uses up the ticket of a sign-in.
- Every operation has its own address. No parameter such as `method`, `action` or `submit` chooses between a list and a
  delete: the right, the HTTP method and the firewall rule would then have to fit all of them.
- An address is written as one text on the handler, so that a search finds it. It has no file extension. Upper and lower
  case count, and so does a slash at the end. The few addresses with `.do` or `.jsp` in the route table exist for
  installed eForms, see [OSCAR 19 eForms in CARLOS](eform-oscar19-compatibility.md).

To take an operation out of an older controller, add its name to the address and stay in the same directory, because
pages hold relative links: what `/admin/ManageClinic` did for `method=update` becomes `/admin/ManageClinicUpdate`. (An answer that is
no page has none, so an operation that sends JSON may move to the directory it belongs to.) The old address keeps the
operation it had without the parameter, and refuses the parameter:

```java
@GetOrPostMapping(value = "/admin/ManageClinic", params = "!method")
```

A caller that was forgotten then gets 400, and a line in the log names the address. Where the address goes on taking
other values of the parameter, it refuses only those that chose an operation: `params = "method!=update"`.

Keep an address that is already in use when you give it a better name. A handler can have several:
`@GetMapping({"/new/address", "/old/address"})`. Bookmarks, eForms and the REST answers of `PersonaService`,
`RecordUxService` and `ConsultationWebService` hold addresses of pages.

### Addresses that keep a parameter

Installed eForms, other systems and settings of a clinic call some addresses with a parameter that chooses an operation.
Such an address keeps it and calls the new handlers. If one of the operations writes, the handler refuses GET and HEAD
itself, before it does anything, and is entered in two places:

- `MUTATION_INTENT_PARAMS_BY_ROUTE` in `HttpMethodGuardFilter`, with the parameters. The filter recognizes a write only
  by the name of the address and the value of `method` (#3394).
- `MutatorActionGetRejectionContractUnitTest`: `CONDITIONAL_MUTATORS` for a class that refuses GET only with the
  parameter, `unconditionalMutators()` for one that always does. A class that only reads, but looks like a writer to
  this test, goes into `NON_MUTATOR_GATES`. If the test does not search the package of the class, name the class in
  `IN_SCOPE_EXPLICIT_CLASSES`; add a package to `IN_SCOPE_PACKAGE_PREFIXES` only when all its classes are sorted in.

Write a test of its own as well: a GET with the parameter gives 405 or a refusal, and nothing is written.

## Writes

A handler stores nothing itself: not through a DAO, an `EntityManager`, a Hibernate `Session` or JDBC, and not through a
helper that does. It calls one public method of a service with `@Transactional`, also for a single row. What belongs
together is stored by one such method, so that a failure leaves nothing half done. One simple read through a DAO may stay
in the handler.

```java
@Service
public class ReportProviderListService {
    …
    private final ReportProviderDao providers;
    …
    @Transactional
    public void replace(String report, List<Member> members) {
        providers.removeByAction(report);
        for (Member member : members) {
            …
            providers.persist(provider);
        }
    }
}

@Controller
public class DbManageProviderController {
    private final ReportProviderListService lists;
    …
    @PostMapping("/oscarReport/DbManageProvider")
    // An administrator who is also a doctor has "o" on _admin.reporting from the role doctor, so _admin counts too.
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute ReportProvidersForm form, Model model) {
        if (form.action() == null || form.action().isBlank() || form.provider() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        lists.replace(form.action(), members(form.provider()));
        model.addAttribute("action", form.action());
        return "oscarReport/dbManageProvider";
    }
    …
}
```

The whole example: [the service](../src/main/java/io/github/carlos_emr/carlos/report/service/ReportProviderListService.java),
[the controller](../src/main/java/io/github/carlos_emr/carlos/report/pageUtil/DbManageProviderController.java) and
[its form](../src/main/java/io/github/carlos_emr/carlos/report/pageUtil/ReportProvidersForm.java), with the tests of
[the transactions](../src/test/java/io/github/carlos_emr/carlos/report/service/ReportProviderListDaoTransactionIntegrationTest.java)
and of [the requests](../src/test/java/io/github/carlos_emr/carlos/report/pageUtil/DbManageProviderControllerUnitTest.java).

- **The transaction belongs to Spring's proxy.** It begins when another bean calls the method. A call from inside the same
  object, a private, static or final method and an object made with `new` get none, whatever the annotation says.
- **`@Transactional(readOnly = true)` covers no write.** Hibernate does not flush there, so a change can be lost without an
  error.
- **An exception rolls back when it leaves the method.** One that is caught inside does not: what was stored before it is
  kept. A checked exception needs `rollbackFor = Exception.class`.
- **Rows that others change too** are locked before they are read, with a method such as `findForUpdate`. Everything that a
  transaction reads without a lock shows the moment of its first read, so writing such a row back undoes what a colleague has
  saved in between. Other ways are `@Transactional(isolation = Isolation.READ_COMMITTED)` with each record read at its
  turn, or an `update` of single columns with a condition. H2 does not show this fault. Test it on MariaDB with two
  connections, as the example does.
- **Nothing slow in a transaction**: no other system, no PDF, no upload. Do that before or after it. Where one operation
  has to consist of several transactions, say in the class why.
- **An old class that is made with `new` or has only static methods** and fetches its DAO with `SpringUtils.getBean` counts as
  part of the handler. It becomes a service whose constructor takes the DAO, and the controller takes the service. If installed
  eForms or another published caller need the static method, it stays as one line that calls the service.
- The audit log (`LogAction`) is no write in this sense, and a handler may call it.

Test each such method with a rollback: let its last part fail and read what the database has kept. The test has no
transaction of its own (`@Transactional(propagation = Propagation.NOT_SUPPORTED)`), gets the service with its proxy from
Spring (`beans.createBean(TheService.class)` with an `AutowireCapableBeanFactory`) and removes its rows afterwards. Choose a
failure that both databases know: MariaDB cuts a value that is too long for its column, where H2 refuses it. A case that
needs MariaDB is marked with `@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")` and
stands in a class whose name contains `Dao`, because the MariaDB job of the build selects `*Dao*IntegrationTest`.

### The lists of unfinished writes

`ControllerWritesUnitTest` reads the compiled classes and follows every call of every controller through helpers and services
to the place that stores something. What a method is called does not matter. A new case fails the build. The old ones stand in
`src/test/resources/mvc/unfinished-writes.txt`:

| Line | What to do |
|---|---|
| `no transaction: Class.method DaoOrHelper.method` | The class stores something, itself or through a helper, and no service covers it. Move the write into a `@Transactional` method of a service. If the class is a service already, the annotation is missing |
| `several transactions: Service.method` | One way through the method stores more than once, each time in a transaction of its own. Make it one. Where the steps are separate on purpose, name the method in `IN_STEPS` of the test with the reason |
| `no proxy: Class.method Service.method` | The called method declares a transaction that does not begin, because the call stays inside the object. Declare it on the method that is called from outside, or move the inner method to another service |

A DAO method with `Propagation.MANDATORY` works only in the transaction of its caller. `TransactionDemandsUnitTest` follows the
calls from each handler, servlet, filter, web service and job, and fails with the whole way if one reaches such a method while no
transaction is open: put `@Transactional` on the service method on that way; a call within the same object does not begin one. If
a way holds for a reason that the test cannot see, add the call with its reason to `HOLDING`; JSPs and programs with a `main`
method are not looked at.

`BeanLookupsUnitTest` works with a list as well, for classes that fetch their beans with `SpringUtils.getBean` or from the servlet context
(`src/test/resources/mvc/classes-that-fetch-beans.txt`).

**Look for a caller first.** Delete a method that nobody calls, instead of repairing it. Some lines stand for such methods.

After a repair this command takes the lines off that are done. It never adds one: while a line is new it changes nothing, and
the test fails and names the line.

```bash
mvn test -Dtest=ControllerWritesUnitTest,BeanLookupsUnitTest -Dcarlos.shortenLists=true
```

When a class or method on a list only gets another name, repeat the command with `-Dcarlos.renameInLists=true` instead. It
puts the new lines in the place of the old ones. That run fails and prints both, and the next one passes. Compare them: each
new one must be an old one with another name. The command refuses if there are more new lines than old ones.

When both sides of a merge have changed a list, keep only the lines that both have, then run the test. It names what is
missing. Put a line back by hand if one side had only renamed it, and repair everything else in the code:

```bash
F=src/test/resources/mvc/unfinished-writes.txt
git show :2:$F | grep -Fxf <(git show :3:$F) > $F
```

The test does not see everything. Left to the review are:

- writes in a JSP, a servlet, a filter or an interceptor. A controller whose page stores something has no line;
- work that a transaction gives to another thread, or that runs after its commit (`afterCommit`). It counts as covered,
  although the transaction does not hold for it. A `TimerTask` and the listener of an application event are not followed;
- a `TransactionTemplate` that is set to read only. It counts as covering, although it covers no write;
- an entity that a transaction has read and that is changed without a call to store it;
- a handler that calls two services one after the other;
- a second write of the same kind in a method that is on the list, and a new controller that calls a listed service. Neither
  makes a new line.

## Errors

A handler does not catch what it cannot handle. The page servlet answers for it, and does the same if a JSP fails while
it is drawn:

| What happened | Answer |
|---|---|
| The session ended while the request ran | The login page, or 401 for a script |
| The controller or a `@ControllerAdvice` has an `@ExceptionHandler` for the exception | What that method answers |
| A value or a form could not be read | 400 |
| `SecurityException`, `AccessDeniedException` | 403 with the refusal page |
| `ResponseStatusException`, for example with `HttpStatus.NOT_FOUND` for a record that does not exist | Its status |
| Anything else | 500 with the error page, or with the page that the controller has for a `PageFault` |

The refusal page and the error page show an incident number. It is the [number of the request](#following-a-request).
The log has the same number with the type of the exception, the controller and the provider number. The text of an
exception appears neither on the page nor in the log, because it can contain anything, a patient's name included. So
write what you need for a diagnosis to the log yourself, through `LogSafe`. A handler that catches a failure, for example
to show its own message, logs it with `LogSafe.exceptionTrace(failure)`: the types and the first places in the code (32
for each), without the texts. Never hand the exception itself to the logger, and do not log its type alone, because that
does not show where a save failed:

```java
logger.error("Failed to add lot number record: {}", LogSafe.exceptionTrace(failure));
```

A box inside a larger page cannot show the general error page. Its controller declares the page that takes its place;
status, incident number and log entry stay the same:

```java
@ExceptionHandler(PageFault.class)
public String failed() {
    return "encounter/LeftNavBarError";
}
```

A handler for `PageFault` always names a page. It must not write to the response: what the failed handler wrote may still be
in there, and the text would end up behind it.

A module with an error page of its own has a class with `@ControllerAdvice` for its package. `OntarioBillingFailures`
and `McedtFailures` are examples. Their methods call `IncidentLog.expected(…)`, so that these cases get a number as
well. An `@ExceptionHandler` for another exception answers like any other handler: it returns the name of a page, or takes
the response and writes to it. It names the exceptions of its module. CARLOS does not start with one that takes
`SecurityException`, `AccessDeniedException` or a type above or below them, such as `Exception`: it would answer a refusal
as well.

## Following a request

Each request gets a number, a random UUID. It stands at the end of every line that the request writes to the log, and at
the end of the first line if a message has several:

```text
2026-12-31 10:15:02,118 WARN  example.ExampleService (ExampleService.java:41) - No template found [request 1b9d6bcd-…]
```

The user sees the same number on a refusal or error page, and the answers for mobile and SMART apps carry it in
`X-Correlation-ID`. `grep -A 40` with this number finds everything that CARLOS logged for that request, also in web
services, with the lines below, such as a trace. There is nothing to do for this: log as usual, and leave the number out
of the message.

- To show a user or a program a reference, take `RequestNumber.current()`. Do not make up another number.
- Work that the request leaves to the Spring executors `taskExecutor` and `applicationEventMulticaster` or to the audit
  log keeps the number. For an executor of your own, submit `RequestNumber.carry(task)`, or set
  `RequestNumberTaskDecorator` if it is one of Spring's.
- A number that a client sends in a header is not used.

`RequestTimingFilter` counts and times all requests. Every hour, and when the server stops, `logs/requests.log` gets one
line for each address, HTTP method and class of answers:

```text
2026-12-31 11:00:00 GET /example/Examples 2xx count=120 mean=35ms max=812ms
2026-12-31 11:00:00 GET /example/Examples 5xx count=1 mean=12ms max=12ms
```

The address is the one that the handler declares, such as `/ws/services/demographics/{id}`, and for a page that passes
the request on it stays the first one. What no handler answers is counted under the pattern of the servlet, `/` or
`*.js` for example. A filter that answers requests itself can give them a fixed address with
`ServerHttpObservationFilter.findObservationContext(request)`, as `MobileProtocol` does with `/mobile/v1/*`. Never take
the address of the request for this: it can contain a patient number.

## Language

A page, its messages and the numbers typed into it have one language: the one the user has chosen, otherwise the first
of the browser's languages that CARLOS has texts in, otherwise English. `request_locale=fr` in an address chooses it for
the rest of the session of a signed-in user, and `request_only_locale=fr` for one request.

A handler that needs the language takes a `Locale`, a JSP has `pageContext.response.locale`, and other code calls
`LocaleUtils.resolveBundleLocale(request)`. Do not use `request.getLocale()`: it is the first language of the browser,
whether CARLOS has texts in it or not.

`LocaleContextHolder.getLocale()` is the language of the server, not the user's. Classes that pages share with web
services and jobs take it from there, `Demographic.getAgeAsOf(…)` for example, and their texts are stored in forms and
bills. Pass them the `Locale` of the handler only for a text that the user just reads.

## JSPs and links

- JSPs are below `/WEB-INF/jsp` and nowhere else, fragments included. `WebXmlServletMappingUnitTest` fails for a new JSP
  outside. The address of a page is that of its controller.
- A JSP shows the values of the model with EL and encodes each of them, for example with `<carlos:encode value="…"/>`.
  It does not look up services or data.
- Links, forms, redirects and scripts use the address, with `${pageContext.request.contextPath}` in front.
- Never build a link from `request.getRequestURI()` in a JSP. While the page is drawn this is the path below
  `/WEB-INF/jsp`, and the link ends in a 404 (#4132).
- `<rewrite:reWrite jspPage="/module/page"/>` adds the context path as well. Its target starts with a slash.
  `FullPathReWriteJspRegressionTest` fails for a relative target and for one that no controller has.
- A form that writes has `method="post"` and a real address in `action`. The script that adds the CSRF token is put into
  complete documents, with `<head>` and `<body>`; a fragment finds it in the page around it.
- A script saves, reads and loads through `carlosPage`, which also adds the token and notices the end of the session. See
  [Requests from a script](architecture/pages.md#requests-from-a-script).

### Addresses of sections

Some sections are known by the address of their directory, for example `/administration/`. This is an ordinary address:
`AdministrationController` declares it together with `/administration` and `/administration/index`. When you
move such a page, look for links to the directory in menus, pop-up windows and relative links, and keep the address. Do
not make `/section/index` the new public address, and do not add a general rule for all directories.

The root of the application and `/index` belong to `RootEntryRedirectFilter`, which shows the login page before a
controller is asked. Nobody has to open `/index` directly.

## The route table

`src/test/resources/mvc/page-routes.tsv` has a row for each address, with its HTTP methods and its handler. The first
lines of the file name the columns. The table is read from the controllers. It makes a changed address visible in a
review, and tests and scripts use it as the list of all addresses.

Do not edit the rows. After a change of an address, a method or a handler run the command of [step 4](#add-a-page) and
commit the table with the change. `python3 scripts/validate_page_routes.py` checks the table against the source without
a build.

The same test fails when an answer names a page or an address that does not exist, and when the name comes from the request.

A test asks for an address with `PageRoutes.of("/tickler/AddTickler")` or `PageRoutes.has(address)`. A Node script uses
`scripts/lib/page-routes.js`.

## Other lists that name addresses

Some protections name single addresses. Nothing tells you that a new address is missing in one of them, so look through
this list. An operation that moved to an address of its own needs the entries of its old address.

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

## Testing a page

| Question | Tool |
|---|---|
| Does the handler do the right thing? | A unit test that creates the controller with mocks and calls the method |
| Do address, right, form object and files work together? | `PageServletFixture` |
| Does it work in a container, with filters, forwards or a lost connection? | `PageTomcat` |
| Does the JSP show it? | `JspRenderServer` |
| Can a user do it? | A browser check |

The classes are in `src/test/java/io/github/carlos_emr/carlos/app/mvc/`, `JspRenderServer` in
`src/test/java/io/github/carlos_emr/carlos/test/web/`.

Cover at least: the page for a user with the right, the refusal without it, the values that are missing, unreadable or
against a rule, and that nothing was saved in the refused cases. `PageRequests.call(controller, "save", request,
response)` calls a handler with a form from the request and checks its rules, but not the right. The route table
already holds the HTTP methods. A family of pages also needs the 404 for an unknown name. With `JspRenderServer` check
that a page shows its values encoded. For browser checks read [Clinical workflow browser
checks](ui-tests/clinical-workflow-browser-checks.md); `scripts/playwright-suite.json` lists them.

Four tests look at all controllers. `PageControllerWiringUnitTest` finds a constructor argument that no bean fits, or
more than one; without it, the page would only fail when somebody opens it. For a bean that may be missing or is made
anew for each use, take an `ObjectProvider`. `ControllerStateUnitTest` finds a field that can change or be filled,
`ControllerWritesUnitTest` a [write](#writes) that no service covers, and `TransactionDemandsUnitTest` a call that needs a
transaction and gets none.

## Families of pages

The rule is one handler for one address. It is easy to find and has its own right and test. Two older families use a
registry:

- `FormViewRoutes`: `ViewFormController` answers `/form/*` for a closed list of medical forms.
- `EFormViewRoutes`: `ViewEFormPageController` has explicit addresses, each with its JSP and its right.

For something new with many similar pages, follow the second. A wildcard answers only for addresses that no other
handler declares. It must check the name against a closed list and never look for a file with that name.

A medical form that is installed as a package needs no controller. The addresses `/form/native…` serve all of them, see
[the runtime contract of native forms](native-forms/spec/runtime.md#http).

## Moving an old JSP page

[Pages that only draw](architecture/pages.md) says what the finished page looks like, how to compare it with the old one
and which list it leaves. For the address and the controller:

- Capture the workflow and its [compatibility checks](architecture/mvc.md#preserve-the-contract-during-a-refactor)
  before changing it. Preserve what the user sees, including error messages, keyboard behavior and printed output.
- Convert a whole controller to a stateless singleton `@Controller` with constructor injection. Keep patient, user,
  input and error data in handler arguments, local variables and the request model. Check inherited fields, advice
  and shared helpers. Even a `static final` array can change. Exercise two simultaneous requests for different users
  and patients.
- Bind the submitted names to explicit arguments or a dedicated form record. Check the operation's right, province
  and patient access. Move business rules and [writes](#writes) into a transactional service. Verify rollback through
  the Spring bean. The JSP and its includes only draw the prepared model.
- Move the JSP below `WEB-INF/jsp` and write a handler for it, also if the page is only shown.
- Change internal links and form actions to the controller address. Check JSPs, scripts, Java code and settings.
  Preserve addresses that installed forms and external callers use. Route historical page addresses through an
  explicit handler and test the original request. Keep REST and SOAP traffic on its published service endpoints.
- Keep a name that users know.
- If installed eForms ask for the old address, answer it on the server as described in
  [OSCAR 19 eForms in CARLOS](eform-oscar19-compatibility.md). Do not add a general rule.
- If the page was the home of a section, read [Addresses of sections](#addresses-of-sections) first.
- Move the rights check from the page to the mark on the handler. A tag in the JSP can hide a button, but does not
  protect the operation behind it.

## What is different from plain Spring MVC

| Part of Spring | In CARLOS | Why |
|---|---|---|
| `@EnableWebMvc` | The lists of arguments and answers are written out in `app/mvc`, and nothing else is accepted | With `@EnableWebMvc` an application can add kinds of arguments, but take none away. The last one in Spring's list fills in any object from the request |
| `MultipartResolver` | CARLOS reads [the uploads](#uploads) itself | Spring stores all files before it looks for the handler, also those of a user without the right. The container and Spring accept empty files, and they answer a refused form themselves, where the user should read the reason on the page |
| Spring Security's proxies, `@PreAuthorize` on a controller | An interceptor has Spring Security check [the three marks](#who-may-use-a-page) | A proxy is called with the finished arguments. A user without the right would first get answers about the values of the form |
| `@Valid` | It works on form objects only. [The message of a rule](#rules-for-the-values) is a key of the text files, and a field gets one error at a time. Methods of the form are asked after its fields. `@Validated` and groups are refused | The library would evaluate expressions in a message and put the refused value into the error, which can be about a patient. The user corrects one thing at a time in a field. The library checks in no order, and a method would have to expect every text |
| `ResponseEntity`, `@ResponseBody` | [`JsonResponseWriter` and `ReportPdfResponse`](#downloads-and-json) | Spring would choose the format by the header `Accept` and refuse a request for it. For an address such as `x.do` it would also add a file name to the answer |
| `MockMvc` | [`PageServletFixture`](#testing-a-page) | `MockMvc` always creates a `DispatcherServlet` of its own, so the page servlet would not be tested |

[How a request reaches a controller](architecture/mvc.md#how-a-request-reaches-a-controller) describes the servlets, the
filters and the steps around a handler.
