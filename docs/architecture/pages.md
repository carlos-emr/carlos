# Pages that only draw

This page is the standard for every JSP and JSPF of CARLOS. [Web pages](../web-pages.md) says how a request reaches a
controller and what a handler may do. Here you read what is on the page itself: how it gets its values, how it links
its scripts, how a control finds its function, and how you prove that a page has stayed the same after you changed it.

Many pages do not follow the standard yet. They are in one list, see [The list](#the-list-of-unfinished-pages).

## What a finished page is

- It has no Java: no `<% %>`, `<%= %>` or `<%! %>`, no bean, no DAO, no session, no question about a right.
- It draws one prepared, immutable page model with EL, JSTL and the `carlos` tags.
- It [encodes every value](#values-in-the-page) of this model.
- It has no script inside: no `<script>` with code, no `on…` attribute, no `javascript:` address.
- It links its scripts and style sheets with `<carlos:script>` and `<carlos:stylesheet>`.
- It declares `<carlos:scriptPolicy/>`. The browser then refuses every other script.
- It has [no findings of SonarCloud](#without-findings-of-sonarcloud).
- All parts that it includes follow the same rules.

[`PageSourcePolicyUnitTest`](../../src/test/java/io/github/carlos_emr/carlos/web/PageSourcePolicyUnitTest.java) checks
every page, every include and every script file. What only shows in the answer, for example HTML that Java has made, is
found by [`JspRenderServer`](#compare-a-page-with-the-one-before): it draws the pages for the tests and refuses one that
declares the policy and does not keep to it.

## Example

```java
@GetMapping("/lab/Reviews")
@RequiresPrivilege("_lab")
public String show(@RequestParam(name = "days", defaultValue = "7") int days, LoggedInInfo user, Locale locale, Model model) {
    model.addAttribute("page", reviews.assemble(user, days, locale));
    return "lab/reviews";
}

@PostMapping("/lab/ReviewSign")
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public void sign(@RequestParam("review") int review, LoggedInInfo user, HttpServletResponse response) {
    signatures.sign(user, review);
    response.setStatus(HttpServletResponse.SC_NO_CONTENT);
}
```

```java
/** What the page of the open reviews shows. */
public record LabReviewsViewModel(List<Review> reviews, boolean maySign, Settings settings) {

    public LabReviewsViewModel {
        reviews = List.copyOf(reviews);
    }

    public record Review(int id, String title) { }

    /** What the script of the page needs: an address, and texts from LocaleUtils.getMessage(locale, …). */
    public record Settings(String signAddress, String signed, String notSigned, String signedOut) { }
}
```

```jsp
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <title><fmt:message key="lab.reviews.title"/></title>
    <carlos:stylesheet href="/css/lab/reviews.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/reviews.js" defer="defer"/>
</head>
<body>
<div data-start="lab.reviews" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <p><output></output></p>
    <table>
        <tr>
            <th scope="col"><fmt:message key="lab.reviews.review"/></th>
            <th scope="col"><fmt:message key="lab.reviews.signature"/></th>
        </tr>
        <c:forEach items="${page.reviews}" var="review">
            <tr>
                <td><carlos:encode value="${review.title}"/></td>
                <td><c:if test="${page.maySign}">
                    <button type="button" data-on-click="lab.sign" data-review="${carlos:forHtmlAttribute(review.id)}"><fmt:message key="lab.reviews.sign"/></button>
                </c:if></td>
            </tr>
        </c:forEach>
    </table>
</div>
</body>
</html>
```

```js
(function () {
    'use strict';

    let settings;
    let message;

    carlosPage.start('lab.reviews', (part) => {
        settings = JSON.parse(part.dataset.settings);
        message = part.querySelector('output');
    });

    carlosPage.on('click', {
        'lab.sign': async (button) => {
            try {
                await carlosPage.send(settings.signAddress, {review: button.dataset.review});
            } catch (error) {
                message.textContent = error.status === 401 ? settings.signedOut : settings.notSigned;
                return;
            }
            message.textContent = '';
            const signed = document.createElement('span');
            signed.textContent = settings.signed;
            signed.tabIndex = -1;
            // The keyboard keeps its place, and a screen reader reads the new text.
            const hasFocus = document.activeElement === button;
            button.replaceWith(signed);
            if (hasFocus) signed.focus();
        }
    });
}());
```

The script only shows what has happened. The handler decides whether the user may sign.

## Finished pages to look at

| Page | What you can see there |
| --- | --- |
| `admin/securitysearchresults.jsp`, `LoginSearchViewModelAssembler` | A list with a search field and `js/dataTable.js` |
| `oscarMDS/SelectProvider.jsp` and `forwardRecipients.jsp`, `js/mds/forwardRecipients.js` | One page as a window and as a dialog, a window that uses a form of the page behind it, texts for the script |
| `form/formSF36.jsp`, `FormPageViewModelAssembler`, `js/form/questionnaire.js` | A long medical form with values by the names of their columns, several steps on one page, a script that several forms can use |

## The page model

- The handler puts one object into the model, under the name `page`. Only what CARLOS itself adds stands beside it, such
  as the form object, `fieldErrors` and the messages.
- The object is a record named `XxxViewModel`. An `XxxViewModelAssembler` (`@Service`) makes it. See
  [Layer names](layer-names.md). A page that shows two values that its handler has anyway needs no assembler.
- It holds what the page shows, ready to show: names, formatted dates and amounts, addresses, flags. Lists are copied
  with `List.copyOf`. It never holds an entity, a DAO, a service, the session or the request.
- A record is made for one request. Never keep it in the session or in a field.
- Decisions are made before. The page asks `${page.maySign}` and does not compare roles, provinces or settings.
- `null` means "there is none". The `carlos` encoders write nothing for it, and `${empty …}` asks for it.
- A part that is included with `<jsp:include page="/an/address"/>` runs its own controller with its own `page`. The outer
  one has its own again afterwards. A part that is included as a JSP file reads the `page` of the outer page.

### Where the Java of an old page goes

| In the old page | Now |
| --- | --- |
| `request.getParameter(…)` | An argument or a form object of the handler |
| `session.getAttribute("user")`, `LoggedInInfo.getLoggedInInfoFromSession(request)` | The argument `LoggedInInfo user` |
| Another `session.getAttribute(…)` | The handler reads it, or it becomes a parameter. If another page writes it, keep the name until that page is finished |
| `SpringUtils.getBean(XDao.class)`, `<jsp:useBean>` | The assembler has the DAO or service in its constructor |
| `CarlosProperties.getInstance().getProperty(…)` | The assembler reads it and puts a flag or value into the record |
| `response.sendRedirect(…); return;` | `return "redirect:/…"` in the handler |
| `<jsp:forward page="/…"/>` | `return "forward:/…"` in the handler, or the name of the other page |
| A question about a right | [Rights](#rights) |
| A write | A `@PostMapping` with a transactional service, see [Web pages](../web-pages.md) |
| `errorPage="…"` | Nothing. CARLOS shows its error page |
| `<%= x %>` | [An encoded value](#values-in-the-page) |
| `<%= f() %>` where the Java makes HTML | [The page draws it](#html) |
| `if`, `else`, `switch` | `<c:if>`, `<c:choose>`, or `${a ? 'x' : 'y'}` in an attribute |
| A loop with a counter | `<c:forEach items="…" var="row" varStatus="line">` with `${line.index}`, `${line.odd}` |
| `SimpleDateFormat`, `NumberFormat` | The assembler formats. `<fmt:formatDate>` cannot show a `LocalDate` |
| `<%! String f() { } %>` | A method of the assembler |
| `bundle.getString(…)` | `<fmt:message key="…"/>` |

An `include` with a name from the request becomes a `<c:choose>` over the known names, or the handler chooses.

### Rights

The mark on the handler decides who may open the page. A block at the top of an old page that sends the user to
`securityError` repeats it. Before you remove such a block, make sure that the mark asks for the same right or more. If
the block asks for more, change the mark.

Inside the page a right becomes a flag of the page model:

| In the old page | In the assembler |
| --- | --- |
| `<security:oscarSec objectName="_x" rights="r">` | `rights.hasPrivilege(user, "_x", "r", null)` |
| `rights="r" reverse="true"` | `!rights.hasPrivilege(user, "_x", "r", null)` |
| `objectName="_x,_y"` | The same with `"_x,_y"`: one of them is enough |
| `objectName="_demographic$7"` or `"_eChart$7"` with `rights="o"` (the user is locked out) | `!rights.isAllowedAccessToPatientRecord(user, 7)` |
| Another object with a patient and `rights="o"` | `!rights.hasPrivilege(user, "_x", "r", 7)`. Never ask for `"o"`: the answer is always `false` |
| An object without a patient, `rights="o"` and `reverse="true"` | Only in `form/formmentalhealth.jsp`. Everybody may see it who is not locked out, also a user who was never given the object. `hasPrivilege` cannot ask that. `!OscarRoleObjectPrivilege.checkPrivilege(…, "o")` with the roles of the user does |
| `OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(…)` | The same method with `rights` and `user`. `hasPrivilege` with the first object would forget the second |
| `roleName="_principal"` or `"_all"` | Two places in `encounter/Index2.jsp`. They read the policy of everybody, not a right of the user. Keep that question in its own service |
| `roleName="…"` made from the session | Nothing, `user` has the roles |
| More than about five such questions | One `rights.readOnlySnapshot(user, List.of("_x", "_y", …))` and ask it |

`rights` is the `SecurityInfoManager`. For the right to one patient, pass the number of the patient, here 7. Hiding a button
protects nothing. The handler behind the button checks its right itself.

## Shared parts

- A part without values of its own, such as a head that many pages share, is a `.jspf` for `<%@ include %>`.
- A part that needs values is a tag file, `WEB-INF/tags/<module>/<name>.tag`, with declared attributes. Do not hand
  values over in `<c:set>` or in request attributes.
- A part that has its own data and can be loaded alone is a page with its own handler.
- Do not add a layout while you finish an old page. The page must stay as it is, see
  [Compare](#compare-a-page-with-the-one-before).

A part that several pages include is finished once, before the pages. Its new form must also work in pages that are not
finished yet.

## Values in the page

Nobody can see on the page whether a value of the model is harmless. So all of them are encoded, for the place where they
stand:

| Place | Write |
| --- | --- |
| Text | `<carlos:encode value="${review.title}"/>` |
| Text with ends of lines | `${carlos:forHtmlContentWithBreaks(note.text)}`. For the text of a lab `forHtmlContentWithBreakMarkers`, which also knows its `<br />` |
| Attribute | `value="${carlos:forHtmlAttribute(review.title)}"` |
| One value in an address | `href="${pageContext.request.contextPath}/lab/Review?name=${carlos:forUriComponent(review.name)}"` |
| A whole address | The assembler makes it with `LocalAddress`, and the page writes `href="${carlos:forHtmlAttribute(review.address)}"` |
| A value in a sentence | `<fmt:message key="…" var="text"><fmt:param value="${page.count}"/></fmt:message>` and `<carlos:encode value="${text}"/>` |
| Settings for a script | `data-settings="${carlos:forJsonAttribute(page.settings)}"`, see [Values for scripts](#values-for-scripts) |

These need no encoder, because the page makes them itself:

- fixed texts and the choice between them, such as `${page.urgent ? 'red' : 'black'}`, conditions, numbers written in the page,
- the path of the application and the language,
- `${line.index}` and `${line.count}` of a loop, `${fn:length(…)}`, `${page.checked('x')}` of a medical form,
- `${carlos:fileAddress(…)}` and the other functions for files,
- a name that the page has set to one of these with `<c:set>`.

The test demands this of every finished page. It names the value and the page.

A value that the Java has encoded already, for example with `UtilMisc.htmlEscape(…)`, would be encoded twice, and the user
would see `&amp;`. Take the encoder out of the Java. `<c:out>` is not used: it knows only one place.

### HTML

| Who has made it | What to do |
| --- | --- |
| Java, for example `WebUtils.popErrorAndInfoMessagesAsHtml(session)` or a method that returns a table as a text | The Java gives the data to the page model, and the page draws them. A list of messages is `<carlos:messages value="${page.errors}" cssClass="…"/>`. There is no list of methods whose HTML is trusted |
| A page of CARLOS, asked for by a script | `carlosPage.insert(element, html)` or [`load`](#parts-that-are-loaded-later) |
| People, for example a message with markup | `element.innerHTML = carlosPage.clean(html)`. The page links `/library/dompurify/purify.min.js` |

`clean` takes out scripts and everything with which the writer could work the page: `data-on-…`, `data-start` and other `data-`
attributes, fields, buttons, style sheets. Do not call DOMPurify yourself. It keeps `data-` attributes unless it is told
otherwise. If your own script needs one of them, name it: `carlosPage.clean(html, ['data-step'])`.

## Scripts

### Link them

```jsp
<carlos:script src="/js/lab/reviews.js" defer="defer"/>
<carlos:stylesheet href="/css/lab/reviews.css"/>
```

The path begins below the application. The tags write the address with [the version of the
build](../build-identity.md#the-v-token-of-scripts-and-styles) and the integrity value. CARLOS calculates that value from the
file that it serves, so you never write one down. A path that does not exist fails when the page is drawn. For a script that
loads a file later, `${carlos:fileAddress(pageContext, '/js/x.js')}` and `${carlos:fileIntegrity(pageContext, '/js/x.js')}` give
both values. `/csrfguard` answers each session with other bytes, so it has no integrity value. CARLOS links it itself.

A page that is not finished can have an integrity value written in its link. Such a value has to be renewed after each
change of the file, as [MVC architecture](mvc.md#browser-scripts-and-content-security-policy) says. Replace the link with
the tag when you finish the page.

### Write them

- One file for one page: `lab/reviews.jsp` has `js/lab/reviews.js`. What several pages use has a file of its own.
- The file is a function that is called at once, with `'use strict'`, as in the example. It adds no names to `window`,
  except [those that others call](#names-that-others-call).
- Link it in the head with `defer`. It runs when the whole page has been read, in the order of the links.
- Text goes into the page with `textContent`, elements with `createElement`. For HTML there are [two functions](#html).
- Not allowed: `eval`, `new Function`, `setTimeout('text')`, HTML with `on…` attributes. A `document.write` into the page
  itself would now replace the whole page: have the server draw it.
- A text for the user comes from the page, not from the script. `form/formScripts.js`, which many old forms share, still has
  English texts of its own. They wait until that file is finished.

### Declare the policy

`<carlos:scriptPolicy/>` stands before the first output, in the page and not in an include. The browser then runs only
script files of CARLOS. The header is added to the policy that all pages have, see
[Content Security Policy](../security/content-security-policy.md). Add it when nothing of the page is left in the list.
The test then also checks all parts that the page includes and all scripts that it links.

The policy forbids inline scripts also to a library. If one needs them, replace the library or its option.

## Values for scripts

| What the script needs | How it gets it |
| --- | --- |
| One value of one control | `data-review="${carlos:forHtmlAttribute(review.id)}"`, read with `button.dataset.review` |
| Settings and texts of a part | `data-settings="${carlos:forJsonAttribute(page.settings)}"` on the element with `data-start` |
| One text | `<fmt:message key="…" var="t"/>` and `data-text="${carlos:forHtmlAttribute(t)}"` |
| Many rows | JSON from an address of its own with `JsonResponseWriter`, [read with `carlosPage.get`](#requests-from-a-script) |
| The path of the application | An address that is ready to use: `data-address="${pageContext.request.contextPath}/lab/Reviews"` |

Values of `dataset` are texts. Write `Number(…)` or `=== 'true'`. `carlos:forJsonAttribute` takes records, lists and
plain values. It refuses an entity, which would send all its columns to the browser. The settings contain nothing that
the user may not see. The server checks everything again when it comes back.

## Events

A control names its action, and the script says which function belongs to it:

```jsp
<select data-on-change="lab.days">…</select>
<form action="…" method="post" data-on-submit="lab.check">…</form>
```

```js
carlosPage.on('change', {'lab.days': (select) => show(select.value)});
carlosPage.on('submit', {'lab.check': (form, event) => {
    if (!isComplete(form)) event.preventDefault();
}});
```

The attribute is `data-on-` and the name of the event. The function gets the control and the event. This also works for a
control that is added later. The name of an action begins with the name of the module or page.

A control whose action no script has does nothing. So the console names each unknown `data-on-…` and `data-start` as soon as
the page or a new part has been read, and the browser checks fail on that. Before that, `PageSourcePolicyUnitTest` looks for each
name of a finished page in the scripts that the page links.

| In the old page | Now |
| --- | --- |
| `onclick="f(7, this)"` | `data-on-click="x.f" data-id="7"` and `'x.f': (control) => f(Number(control.dataset.id), control)` |
| `onclick="return f()"`, `onsubmit="return f()"` | `if (!f()) event.preventDefault();` What the function returns has no meaning |
| `onclick="return confirm('…')"` | `data-text="…"` and `if (!confirm(control.dataset.text)) event.preventDefault();` |
| `onclick="this.form.what.value='print'"` on one of several submit buttons | The same with `data-on-click`: it runs before the form is sent. An action of the form knows the pressed button as `event.submitter` |
| `<a href="javascript:f()">`, `<a href="#" onclick="…">` that opens an address | The real address in `href`. The function calls `event.preventDefault()` if the browser should not follow it |
| The same, but it does something here | `<button type="button" class="link-button" data-on-click="…">`, which looks like a link. Without `type="button"` it sends the form around it |
| `onclick` on an `<img>`, `<span>`, `<td>` | `<button type="button" class="plain-button" data-on-click="…">` around the picture or the text. It looks like what is inside it, and the keyboard reaches it |
| `<body onload="f()">` | `data-start="x"` on an element and `carlosPage.start('x', (element) => f())` |
| The same in a page that measures itself or prints at once | `window.addEventListener('load', …)` in the script. It waits for the pictures, `data-start` does not |
| `onunload`, `onbeforeunload`, `onresize`, `onscroll` on `<body>` | `window.addEventListener('beforeunload', …)` in the script |
| `onerror` on an `<img>` | `data-on-error`. A picture can fail before the script runs, so ask `image.complete && !image.naturalWidth` in `carlosPage.start` as well |
| `onclick="window.close()"` | `data-on-click="close-window"` |
| `onclick="window.print()"` | `data-on-click="print-page"` |
| `onclick="history.back()"` | `data-on-click="go-back"` |
| `onclick="return confirm('…')"` | `data-on-click="confirm-click" data-confirm="…"` |
| `onclick="location.href='…'"` (same-origin `http:`/`https:` only) | `data-on-click="navigate" data-href="…"` (also accepts `data-url`) |
| `onclick` that refreshes the opener and closes | `data-on-click="close-and-refresh"`. Calls `opener.refresh()` if present, or `opener.location.reload()` with `data-opener-action="reload"` |
| `onsubmit="return confirm('…')"` | `data-on-submit="confirm-submit" data-confirm="…"` on the `<form>` |
| `onchange="this.form.submit()"` | `data-on-change="submit-form"` (add `data-require-value="true"` to skip empty values) |
| `onclick="window.open('…', 'labs', 'width=900,height=700')"` | `<a href="…" data-on-click="open-window" data-window="labs" data-window-size="900x700">`. With `rel="noopener"` the window gets no hold of the page |
| `onload="document.forms[0].keyword.focus()"` | `data-start="focus"` on the field |
| The same with `select()` | `data-start="focus-and-select"`. The first key then replaces the text |
| `onload` that focuses and closes the window | `data-start="auto-close"` (optional non-negative integer `data-delay-ms`) |
| `onload` that prints at once (without waiting for pictures) | `data-start="auto-print"` |
| `onload` that goes back in history | `data-start="auto-back"` |
| `onload` that refreshes the opener and closes | `data-start="auto-close-and-refresh"` (`data-opener-action="reload"` calls `opener.location.reload()` instead of `opener.refresh()`) |
| `onload="window.focus()"` | `data-start="window-focus"` |
| `$('#t').DataTable({…})` | `data-start="data-table"`, see [Tables](#tables) |
| `flatpickr(field, {dateFormat: 'Y-m-d', allowInput: true})` | `data-start="date-picker"` (optional `data-date-format` and `data-allow-input="false"`). The page links `/js/datePicker.js` |
| A code block that loops over controls to bind them | The attribute on each control |
| `form.onsubmit()`, `button.onclick()` called by a script | `form.requestSubmit()`, `button.click()` |

The classes `link-button` and `plain-button` are in `/css/carlosPage.css`. A `<button>` or `<output>` is a field of its form, an
`<a>` is not: a script that counts `form.elements` finds other places. Have it ask for names.

Use the keyboard on each control that you changed. What it could do before, it still does. A picture that only the mouse
could press is now a button, so Tab stops there as well. When a control goes away that had the focus, give the focus to what
stands in its place, as the [example](#example) does.

The listener is on the document. So an action runs after the listeners that a script or library has added to the element
itself, while an old `on…` attribute ran before them. That matters for a form with a check of its own and another listener for
`submit`. If the order counts, or if a library stops the event on its way up, bind the function in `carlosPage.start` with
`addEventListener` on the element itself. Do the same for a widget with events of its own.

### Tables

| Table | What it has |
| --- | --- |
| Sorted and searched with DataTables | `data-start="data-table"` and the options as attributes: `data-page-length="25"`, `data-order="[]"`, `data-language` or `data-language-url`. The page links `/js/dataTable.js` |
| Sorted and cut into pages as displaytag did it | `/js/carlos-tables.js` and `common/carlosTableAssets.jspf`, without a library |
| So long that the server gives one page of it at a time | `WEB-INF/jspf/server-table-page.jspf` |

Keep the kind that the old page has.

## Requests from a script

| What for | Call |
| --- | --- |
| To save something, or to start an action | `carlosPage.send(address, data)`: a POST with the CSRF token |
| To read data | `carlosPage.get(address)` |
| To show a part of the page | `carlosPage.load(element, address)`, see [Parts that are loaded later](#parts-that-are-loaded-later) |

```js
const {count} = await (await carlosPage.send(settings.saveAddress, new FormData(form))).json();
```

`send` and `get` give the `Response` of the browser. The data are an object, in which a list stands for several values of one
name, or

- `new FormData(form)`: the fields of a form, also with files,
- `[['kind', 'a'], ['kind', 'b']]`: pairs of name and value,
- `new Blob([JSON.stringify(rows)], {type: 'application/json'})`: JSON, if the handler reads that.

The page links `/share/javascript/carlosCsrfForm.js`, which knows the token.

These three take the place of `CarlosAjax` (`carlos-ajax.js`), `getCsrfToken()` and `postForm()` (`oscarMDSIndex.js`),
`csrf-token.jspf` with `csrfTokenReady`, and every `fetch`, `$.ajax` or `XMLHttpRequest` of the page itself. A finished page uses
nothing else. If a library wants to ask by itself, as autocomplete does, give it a function that calls `carlosPage.get`.
`carlosPostForm` and `carlosSubmitForm` stay for a POST whose answer is a page or a new window.

### When it fails

Each call throws an error if there is no answer to its question. So each has a `catch` and a message for the user:

| `error.status` | What has happened |
| --- | --- |
| 401 | The session has ended, and the server has sent the script to the page for signing in. The text is `error.refusal.loginRequired` |
| 403 | The user may not do it. Or the session has ended before this request, and with it the token |
| Another number | The answer of the handler, for example 409 for a record that somebody else has changed |
| None | The server could not be reached, or there was no token |

The message goes into an `<output>` that is on the page from the beginning, empty. It has the role `status`, so a screen reader
reads each new text. Never show a success before the answer is there.

A second click sends a second time. Either it does no harm, because a review that is signed stays signed, or the page uses
[the guard for forms](../form-submission-guard.md).

### Requests that wait, and requests at the end

An old request with `async: false` holds the whole browser until the answer is there. Now the function waits for it. A form
goes on its way before that, so stop it first:

```js
'x.save': async (form, event) => {
    event.preventDefault();
    if (await isFree(form)) form.submit();
}
```

`form.submit()` does not ask again, and it leaves out the name of the pressed button. If the handler reads that name, add it
as a hidden field.

`navigator.sendBeacon` and requests in `onunload` become `carlosPage.send(address, data, {keepalive: true})` in a listener for
`pagehide`. They arrive although the page is gone.

## Parts that are loaded later

```js
await carlosPage.load(document.getElementById('details'), button.dataset.address);
```

`load` fetches the part, loads the script files that it links and that the page does not have yet, puts the HTML in place
and starts each new `data-start`. If the user clicks twice, the last answer stays. A failure is
[an error with `status`](#when-it-fails), and the old content stays in place. Show it to the user. For HTML that a script has
already, there is `carlosPage.insert(element, html)`. Only when a library inserts the HTML itself, call
`carlosPage.begin(element)` afterwards.

The part links its scripts itself, with the same tag, so it works in every page that loads it. Put `data-start` on an
element of the part, never on `<body>`: a page that is loaded into another one loses its `<body>`. The Administration panel
loads whole pages this way.

A page that is a window of its own and also a part of others has two files: the part, and the window that includes it with
`<jsp:include page="/WEB-INF/jsp/…"/>`. The handler answers a request for the part (`RequestNegotiation.isAjax`) with the part
alone. The part links its own scripts, but not jQuery and jQuery UI, which the page around it brings.

A widget looks for the dialog around it when it is made, and the focus needs a visible field. So for a part in a dialog of
jQuery UI: make the dialog with `autoOpen: false`, insert the part, then open the dialog.

An inline script of a part does not run with `carlosPage.load`. A page can use it only for parts that are finished. The
loaders `$(…).load()` and `Ajax.Updater` with `evalScripts` stay until then. They also start a finished part.

## Windows and frames

A window tells the one that has opened it what has happened, and that one decides what to do:

```js
// In the window
carlosPage.tell('carlos:lab-signed', {review: 17});
window.close();

// In the page behind it
window.addEventListener('carlos:lab-signed', (event) => remove(event.detail.review));
```

A page in a frame tells the page around it in the same way. `tell` returns `false` if there is no such page any more, or if it
shows another site by now. Never write into the fields of the other page, and never call `window.opener` or `window.parent`
without `carlosPage.opener()`, which has the same checks.

While only one of the two pages is finished, the contract between them stays as it is:

- The window is finished, the page behind it is not: call its function with `carlosPage.opener()?.refreshLabs?.()`, or
  fill in its field as before.
- The page behind is finished, the window is not: [keep the name](#names-that-others-call).

Pages open windows also with `popup`, `popupPage` and `newWindow` of `Oscar.js` and `global.js`. These follow the setting of
the user for tabs and windows. Keep the call, and make it in the action. A link that has always opened a small window has the
action `open-window`.

## Names that others call

A function of a page can be called from outside: by an installed eForm, by a form package, by a window that the page has
opened, or by the page around a frame. Before you move a function, search for its name in

- `src/main/webapp` with `opener.`, `parent.`, `top.` and `window.frames` before it, and in HTML that Java writes,
- `docs/eform-oscar19-compatibility.md` and `src/main/webapp/library/eforms`,
- the packages of [medical forms](../native-forms/spec/runtime.md),
- `scripts/`, because browser checks use the same names, ids and attributes.

If there is a caller, the script keeps the name, says who calls it, and has a test:

```js
// Called by the window of efmpatientformlist.jsp.
window.refreshLabs = () => carlosPage.load(list, list.dataset.address);
```

The same holds for the ids and field names that somebody else reads or fills in. Without a caller, the function gets no
global name.

A medical form also writes its `form_class` as a fixed text: `<input type="hidden" name="form_class" value="SF36"/>`. The
rules of the firewall for the fields in which people write text are made from the source of the forms. A form whose name is
not found there gets no rule, and the firewall can refuse such a text. After a change of a form run
`python3 scripts/waf/generate-form-prose-exclusions.py --check`.

The content of an installed eForm is not a page of CARLOS. These rules do not apply to it, and the pages that
show it (`efmshowform_data.jsp`, `efmformadd_data.jsp`) have [their own policy](../security/content-security-policy.md).
The script `library/eforms/signatureControl.jsp` belongs to the eForms as well.

## The list of unfinished pages

`src/test/resources/policy/unfinished-pages.tsv` names every page, include and script file that breaks a rule, with counts:

| Column | Counts |
| --- | --- |
| `java` | Scriptlets, declarations, expressions, imports, `jsp:useBean` and `jsp:forward` |
| `access` | Java in EL such as `CarlosProperties.getInstance()`, `sessionScope`, `cookie` and every other way to the session, and each tag of a library that is not JSTL and not the one of CARLOS, for example `security:oscarSec` |
| `inline` | Script blocks with code, also in a text that a script writes into the page |
| `handlers` | `on…` attributes, also in a text that a script or the page puts together |
| `addresses` | `javascript:` addresses |
| `eval` | `eval`, `new Function`, timers with a text |
| `unpinned` | Links to scripts and style sheets without an integrity value |
| `policy` | 1 for a whole page that does not declare the script policy |

A page that answers with a script, and a part that is included in the middle of a `<script>`, count as one block with
everything that is in it.

The list only falls, file by file. The test fails

- when a count of a file is higher than in the list, although others have fallen,
- when a file is not in the list. A finished page gets no line. If you move something out of a listed page into a new file, that
  file may have as much as the page has lost,
- when a count is lower than in the list. That is good, so write the list anew:

```bash
mvn test -Dtest=PageSourcePolicyUnitTest -Dcarlos.pages.writeList=true
```

The command refuses as well if anything has risen. If two branches have changed the list, take either side of the conflict and run
it. When the last page is finished, the command deletes the file, and from then on nothing is allowed.

## Compare a page with the one before

A page must look and work the same after you have changed its inside. Compare it:

1. Before you touch the page, write its test with `JspRenderServer`. Give it the controller, the beans that reach the
   database and FAKE data, and ask for the address:

   ```java
   server = JspRenderServer.builder(directory)
           .bean(SecurityInfoManager.class, rights)
           .bean(LabReviewDao.class, reviews)
           .controller(LabReviewsController.class)
           .start();
   JspRenderServer.RenderedPage page = server.open("/lab/Reviews").parameter("days", "30").render(request -> { });
   ```

   `controller(…)` makes the controller and its services from the beans of the test. So the same test runs before and
   after, although the controller gets other arguments. Cover each branch of the page: with and without rows, each right,
   each province, values with quotes and tags, a refused form.
2. Record what the old page answers, change the page, and record again. Each run replaces what the test has recorded there before:

   ```bash
   mvn test -Dtest=LabReviewsPageTest -Dcarlos.pages.record=/tmp/pages/before
   mvn test -Dtest=LabReviewsPageTest -Dcarlos.pages.record=/tmp/pages/after
   ```
3. Compare the two folders. The class needs only jsoup:

   ```bash
   java -cp target/test-classes:$(find ~/.m2 -name 'jsoup-1*.jar' | tail -1) \
       io.github.carlos_emr.carlos.test.web.PageComparison /tmp/pages/before /tmp/pages/after
   ```

The report has a word for each answer, and its last line counts them:

| Word | What it means |
| --- | --- |
| `same` | The page says and does the same: texts, fields, values, addresses, and each control that had a handler has a new one |
| `CHECK` | Only you can judge it. A control had a handler and names no action now, a script is gone and no other came, an element has a new `on…`, an id is there twice. Each function that a control had must have a successor, or a reason why it has none |
| `DIFFERENT` | The lines below show what. A link that has become a button without `type="button"` is one of these, because it now sends the form |
| `NOT COMPARED` | One of the two has failed or is missing. The test forgets a bean, for example. Repair that first |

The exit code is 0 only if every answer is `same`. Below each page you find the scripts and handlers before and after. `ADDED`
names what is new for keyboards and screen readers, such as `tabindex`, `role` and ids. `LOOK` names style sheets, elements and
attributes that only change the look, for example `align` that has become a class. The report cannot say whether they look the
same. Compare the pictures of the same two folders in a browser:

```bash
node scripts/compare-page-look.js /tmp/pages/before /tmp/pages/after \
    --webapp-before /tmp/carlos-before/src/main/webapp --pictures /tmp/pages/pictures
```

It draws each page three times: as the server has sent it, with its scripts, and as it is printed. It names what has moved or
has another colour or size, a page that it could not compare, and each script or style sheet that it did not find. A table whose
script is faster than the font gets other widths. So a page that differs with its scripts is drawn up to four times. A part that
is hidden when the page opens is in no picture: look at it yourself. `--webapp-before` is a checkout from before your change,
with the old scripts and style sheets.

A difference that you want is a decision. Say it in the commit, and have the test check it. Dates of today and random
numbers differ in every run. Give them to the assembler with a `Clock`, or have the page test ignore them.

The comparison does not run scripts. Run the browser checks of the page, or write one:
[Clinical workflow browser checks](../ui-tests/clinical-workflow-browser-checks.md).

### The PDF of a page

The server makes a PDF of a few pages itself, [without a browser](../html-pdf-rendering.md):

- the Annual forms (`form/formannual*.jsp`), when they are attached to a consultation, an email or a fax,
- `demographic/demographicpdflabel.jsp`, `encounter/echarthistoryprint.jsp` and `rx/PrintDrugProfile2.jsp`, when they are attached
  to a message.

No picture shows that. Its engine knows CSS 2.1 and little more, and it runs no script. So these pages show everything without a
script, and you look at the PDF before and after as well: attach the page and open the attachment.

One thing is different there. The classes of `/css/carlosPage.css` are weaker than every other rule in a browser. The engine does
not know the `:where(…)` that makes them so, and gets them as plain classes. If the page has a rule for an element, such as
`td { text-align: left }`, a class like `align-right` wins over it in the PDF.

## The mechanical part

`scripts/finish-page.js` rewrites what is written in a usual way and leaves everything else as it is. It says how much is
left:

```bash
node scripts/finish-page.js src/main/webapp/WEB-INF/jsp/lab/reviews.jsp --mark "_lab r"
# java 41 -> 12, rights 1 -> 0, blocks 2 -> 2, handlers 9 -> 9, addresses 3 -> 3, links 7 -> 0, look 88 -> 88
```

| Part | What it does |
| --- | --- |
| Always | `<%= request.getContextPath() %>` becomes `${pageContext.request.contextPath}`. Links to scripts and style sheets become `<carlos:script>` and `<carlos:stylesheet>` |
| `--mark "_lab r"` | Removes the block at the top that asks for a right, if the mark of the handler asks for the same or more. Give the mark of the handler, not that of the page. Do not use it for a page that another page includes |
| `--values props` | For medical forms. `props.getProperty("x", "")` becomes `${page.values.x}` in the same encoder, and the state of a box becomes `${page.checked('x')}` |
| `--move js/lab/reviews.js` | Moves the first script block without values of the server into a new file. The link has no `defer`, so the block runs at the same moment as before, and its functions keep their global names. It refuses a block with a text over several lines, because the spaces in it belong to the text |
| `--look` | Attributes such as `align`, `bgcolor`, `width`, `cellpadding` and elements such as `<center>`, `<font>` become classes of `/css/carlosPage.css` and styles. Values from the server stay, and so does the `border` of a table with `bordercolor`, `rules` or `frame`. The page must link the style sheet. For a part, all pages around it must |
| `--dry-run` | Changes nothing |

After `--look`, compare the pictures. The classes are weaker than every style sheet of the page, as the attributes were. A
`style` is stronger, also than the rules for print. If a picture differs, a style sheet of the page had won against the attribute:
take that `style` away.

It has no parser for Java or JSP. Compare the page afterwards, as after your own changes. A moved script is still an old
script: put it into a function, bind its events and add `defer` when you finish the page.

## Without findings of SonarCloud

A page or script that you finish is handed over without findings. SonarCloud analyses each pull request. Open the pull
request there and filter "Issues" by your files, also by those that are only moved. A finding in a file that you have not
finished, only linked anew, waits until its own page is finished.

| In the old page | Now |
| --- | --- |
| No `<!DOCTYPE html>`, no `lang` | Both, as in the [example](#example). A page without a doctype gets other rules for sizes: compare the pictures. The usual repairs are in [Add a doctype](#add-a-doctype) |
| `align`, `bgcolor`, `<font>`, `<center>`, `<nobr>`, `<big>` | [`--look`](#the-mechanical-part) |
| A table that only arranges the page | `role="presentation"`. It has no `<th>`: write `<td class="heading-cell">` |
| A table with data | `<th scope="col">` for each column, `<th scope="row">` if a row has a heading. An empty corner is a `<td>` |
| A field whose text stands beside it | `aria-labelledby="days-text"` with the id of the element that has the text. Two ids for a field in a table: row and column |
| A field without a text | `aria-label` with a text of the language bundles. `title` and `placeholder` are no names |
| A field on a new page | `<label for="…">`. On an old page a click on the text would now do something |
| A `<label>` that belongs to no field | `for` with the id of the field |
| A link or picture that is a button | A `<button>`, see [Events](#events) |
| `<img>` and `<input type="image">` without `alt` | `alt` with what it does, or `alt=""` if the text beside it says the same |
| An `<iframe>` without `title`, an empty heading, an id that is there twice | A `title`, no heading, two ids. Look first who uses the id. If the page draws only one of the two, the finding is wrong |
| An unused function, a variable without `const` or `let`, `==` | Remove or repair it when the script gets its own file |

Do what the rule means. Never switch a rule or a file off, and never write `NOSONAR`. If a finding is wrong, or its repair would
change the name of a field or an address, leave the code and say why in the pull request.

### Add a doctype

Without a doctype the browser uses other rules for sizes. These lines in the `<style>` of the page keep the look:

| What moves | Repair |
| --- | --- |
| A field with `width: 100%` is wider than the page | `box-sizing: border-box` for the field |
| The first paragraph stands lower | `margin-top: 0` for it |
| A table with a height such as `85%` is lower | `height: 100%` for `html`, `body` and each element between them and the table, for example the form |
| Rows with nothing but a checkbox or a `textarea` have another height | `vertical-align: top` for these fields |

A pixel here or there that is left needs no repair. Say it in the commit.

## Finish a page, step by step

1. Look up who uses the page: its controller, the pages that link, include or load it, who calls its functions, the
   checks in `scripts/`, and the tests that read its source (`grep -rl reviews.jsp src/test scripts`).
2. Write the page test against the old page and record it.
3. Let [the tool](#the-mechanical-part) do what it can. Move the rest of the Java into the assembler and the record, and
   compare. Commit.
4. Move the scripts into a file, the events into attributes and the requests to `carlosPage`, and compare. Declare the policy.
5. Remove what nobody uses any more: functions without a caller, imports, taglibs.
6. Repair the [findings of SonarCloud](#without-findings-of-sonarcloud), and compare the pictures. This is a commit of its own.
7. Write the [list](#the-list-of-unfinished-pages) anew. Adapt the checks in `scripts/` that use changed names, and the tests
   that look for a line in the source of the page. What such a test promises is still tested afterwards, best on the drawn page.
8. Use the page in a browser with the console open, with the mouse and with the keyboard.

The view model, the assembler and the script of an old page are written along that page. So they keep its copyright notice in
full and GPL-3.0-or-later, see [NOTICE.md](../../NOTICE.md#licence-of-each-file). A test of the page is new work under
AGPL-3.0-or-later.
