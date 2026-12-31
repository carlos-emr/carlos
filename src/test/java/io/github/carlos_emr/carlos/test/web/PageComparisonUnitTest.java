/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("A page before and after its scripts have moved into files")
class PageComparisonUnitTest {

    private static final String BEFORE = """
            <!DOCTYPE html><html><head><title>List</title>
            <link rel="stylesheet" href="/carlos/css/a.css">
            <script src="/carlos/js/global.js"></script>
            <script>
            function sort(a) { }
            function start() { }
            </script></head>
            <body onload="start()">
            <!-- a comment -->
            <a href="javascript:void(0)" onclick="sort('name'); return false">Name</a>
            <a href="#" onclick="popup('/carlos/x?id=7')" class="c">Open</a>
            <img src="x.gif" onclick="pick(7)">
            Some <script>document.x = 1</script> text
            <input type="submit" name="save" value="Save" onclick="return check()">
            <p>One</p><p>Two</p><p>Three</p>
            </body></html>
            """;
    private static final String AFTER = """
            <!DOCTYPE html>
            <html><head><title>List</title><link rel="stylesheet" href="/carlos/css/a.css?v=0123456789" integrity="sha384-x">
            <script src="/carlos/js/list.js?v=0123456789" integrity="sha384-y" defer></script></head>
            <body data-start="list"><div hidden data-settings="{}"></div>
            <button type="button" class="plain-button" data-on-click="list.sort" data-by="name">Name</button>
            <a href="/carlos/x?id=7" data-on-click="open-window" class="c">Open</a>
            <button type="button" class="plain-button" data-on-click="list.pick" data-id="7"><img src="x.gif" alt="Choose"></button>
            Some text
            <input type="submit" name="save" value="Save" data-on-click="list.check">
            <p>One</p><p>Two</p><p>Three</p>
            </body></html>
            """;

    @TempDir
    Path folder;

    @Test
    void shouldFindTheSamePage_whenOnlyItsScriptsDiffer() {
        PageComparison.Result result = compare(BEFORE, AFTER);

        assertThat(result.differences()).isEmpty();
        assertThat(result.toCheck()).isEmpty();
        assertThat(result.scripts()).contains(
                "before: script /carlos/js/global.js", "before: script inline, 2 lines, functions sort start",
                "after: script /carlos/js/list.js?v=0123456789",
                "handler a \"Name\" click: sort('name'); return false -> list.sort",
                "link a \"Open\": # -> /carlos/x?id=7",
                "handler input[name=save] \"Save\" click: return check() -> list.check");
    }

    @Test
    void shouldFindEachDifference_thatAUserCouldSee() {
        for (Map.Entry<String, String> change : Map.of(
                "<p>Two</p>", "<p>2</p>",
                "class=\"c\"", "title=\"d\"",
                "name=\"save\" ", "",
                "<p>Three</p>", "<p>Three</p><p>Four</p>",
                "<title>List</title>", "<title>Other</title>",
                "src=\"x.gif\"", "src=\"x.gif\" title=\"\"",
                "<p>One</p><p>Two</p>", "<p>One<p>Two</p></p>",
                "<div hidden data-settings=\"{}\"></div>", "<div data-settings=\"{}\"></div>",
                "Some text", "Some").entrySet()) {
            assertThat(change.getKey()).isSubstringOf(AFTER);
            assertThat(compare(BEFORE, AFTER.replace(change.getKey(), change.getValue())).differences())
                    .as(change.getValue()).isNotEmpty();
        }
    }

    @Test
    void shouldShowOnlyWhatDiffers_betweenLongPages() {
        assertThat(compare(BEFORE, AFTER.replace("<p>Two</p>", "<p>2</p>")).differences().stream().map(String::strip))
                .containsExactly("-       Two", "+       2");
    }

    @Test
    void shouldNameWhatIsForTheLook_withoutADifference() {
        String before = """
                <html><body bgcolor=white><table border=0><tr><th>1.</th><td width="5%" align=right><input type=checkbox name=a></td>
                <td nowrap><font color=red>Good</font></td></tr><tr><td width="5%" align=right></td></tr></table></body></html>
                """;
        String after = """
                <!DOCTYPE html><html lang=en><body class=page><table role=presentation><tr><td>1.</td><td class=box>
                <input type=checkbox name=a aria-labelledby=good></td><td id=good class=text>Good</td></tr><tr><td class=box></td></tr>
                </table></body></html>
                """;

        PageComparison.Result result = compare(before, after);

        assertThat(result.differences()).isEmpty();
        assertThat(result.look()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "no doctype -> <!doctype html>", 1,
                "<body bgcolor=\"white\"> -> <body class=\"page\">", 1,
                "<table border=\"0\"> -> <table>", 1,
                "<th> -> <td>", 1,
                "<td align=\"right\" width=\"5%\"> -> <td class=\"box\">", 2,
                "<td nowrap=\"\"> -> <td class=\"text\">", 1,
                "<font color=\"red\"> -> nothing", 1));
    }

    @Test
    void shouldFindADifference_whenAnElementGoesThatAScriptCanAskFor() {
        assertThat(compare("<p><span id=total>7</span></p>", "<p>7</p>").differences()).hasSize(1);
        assertThat(compare("<p><span class=total>7</span></p>", "<p>7</p>").differences()).isEmpty();
    }

    @Test
    void shouldLeaveOutWhatHasNoMeaning_inAnAttribute() {
        String box = "<p><input type=checkbox name=a %s></p>";

        assertThat(compare(box.formatted("checked='checked'"), box.formatted("checked")).differences()).isEmpty();
        assertThat(compare(box.formatted("checked"), box.formatted("")).differences()).isNotEmpty();
    }

    @Test
    void shouldNameTheStyleSheets_asWhatIsForTheLook() {
        String sheet = "<link rel=stylesheet href=a.css %s><p>One</p>";
        assertThat(compare(sheet.formatted("type=text/css media=all"), sheet.formatted("integrity=x")).look()).isEmpty();
        assertThat(compare(sheet.formatted("media=print"), sheet.formatted("")).look())
                .containsOnlyKeys("style sheet a.css for print -> nothing", "nothing -> style sheet a.css");

        String rules = "<style>\np { color: red }\n</style>";
        PageComparison.Result result = compare(rules + sheet, "<link rel=stylesheet href=b.css>" + sheet);
        assertThat(result.differences()).isEmpty();
        assertThat(result.look()).containsOnlyKeys("style p { color: red } -> nothing", "nothing -> style sheet b.css");
        assertThat(compare(rules + sheet, sheet + rules).look()).containsOnlyKeys("style sheets -> style sheets in another order");
    }

    @Test
    void shouldNameTheControl_whenItsHandlerIsGone() {
        String without = AFTER.replace(" data-on-click=\"list.check\"", "").replace(" data-on-click=\"list.sort\"", "")
                .replace(" data-start=\"list\"", "");

        PageComparison.Result result = compare(BEFORE, without);

        assertThat(result.differences()).isEmpty();
        assertThat(result.toCheck()).containsExactlyInAnyOrder(
                "body had onload=\"start()\" and names no action now",
                "a \"Name\" had onclick=\"sort('name'); return false\" and names no action now",
                "input[name=save] \"Save\" had onclick=\"return check()\" and names no action now");
    }

    @Test
    void shouldCompareStatusAndTarget_andTextThatIsNoPage() {
        PageRecording old = new PageRecording("GET /x", 302, "/carlos/a", "", "", "");
        assertThat(PageComparison.compare(old, new PageRecording("GET /x", 302, "/carlos/b", "", "", "")).differences()).hasSize(1);
        assertThat(PageComparison.compare(old, new PageRecording("GET /x", 200, "/carlos/a", "", "", "")).differences()).hasSize(1);
        assertThat(PageComparison.compare(recording("{\"a\":1}"), recording("{\"a\":2}")).differences()).hasSize(2);
        assertThat(PageComparison.compare(recording("{\"a\":1}"), recording("{\"a\":1}")).differences()).isEmpty();
    }

    @Test
    void shouldReadARecordingAgain_asItWasKept() throws IOException {
        PageRecording recording = new PageRecording("GET /a?b=c", 200, "", "script-src 'self'", "x\ny", "<p>\n\n1</p>\n");
        Files.writeString(folder.resolve("ATest.should-1.page"), recording.toText());

        assertThat(PageRecording.readAll(folder)).containsExactly(Map.entry("ATest.should-1",
                new PageRecording("GET /a?b=c", 200, "", "script-src 'self'", "x y", "<p>\n\n1</p>\n")));
    }

    @Test
    void shouldCompareEachSpaceAndLine_whereTheElementKeepsThem() {
        String field = "<form><textarea name=note>%s</textarea></form>";
        assertThat(compare(field.formatted("One\nTwo"), field.formatted("\r\nOne\r\nTwo")).differences()).isEmpty();
        for (String other : List.of("One Two", "\n\nOne\nTwo", "One\nTwo\n", " One\nTwo", "")) {
            assertThat(compare(field.formatted("One\nTwo"), field.formatted(other)).differences()).as(other).isNotEmpty();
        }
        assertThat(compare("<pre>a   1\n<b>b</b> 2</pre>", "<pre>a   1\n<b>b</b> 2</pre>").differences()).isEmpty();
        assertThat(compare("<pre>a   1\n<b>b</b> 2</pre>", "<pre>a 1\n<b>b</b> 2</pre>").differences())
                .extracting(String::strip).containsExactly("-       a   1⏎", "+       a 1⏎");
        assertThat(compare("<p>a   1\nb</p>", "<p>a 1 b</p>").differences()).isEmpty();
    }

    @Test
    void shouldNotCompare_whenAPageHasFailed() {
        PageRecording page = recording("<p>1</p>");
        PageRecording failed = new PageRecording("GET /x", 500, "", "", "java.lang.IllegalStateException: no bean", "<p>1</p>");
        PageRecording errorPage = new PageRecording("GET /x", 503, "", "", "", "<p>1</p>");
        for (PageRecording other : List.of(failed, errorPage)) {
            assertThat(PageComparison.compare(other, other).state()).isEqualTo(PageComparison.State.NOT_COMPARED);
            assertThat(PageComparison.compare(page, other).state()).isEqualTo(PageComparison.State.NOT_COMPARED);
            assertThat(PageComparison.compare(other, page).failures()).hasSize(1);
        }
        assertThat(PageComparison.compare(page, page).state()).isEqualTo(PageComparison.State.SAME);
    }

    @Test
    void shouldNameWhatIsNew_forKeyboardsAndScreenReaders() {
        PageComparison.Result result = compare("<p><input name=n><input name=m><span>text</span></p>",
                "<p role=group><input name=n id=n tabindex=-1><input name=m tabindex=-1><label for=n>text</label></p>");

        assertThat(result.differences()).isEmpty();
        assertThat(result.state()).isEqualTo(PageComparison.State.SAME);
        assertThat(result.added()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "role=\"group\"", List.of("p \"text\""), "id", List.of("input[id=n][name=n]"),
                "tabindex=\"-1\"", List.of("input[id=n][name=n]", "input[name=m]"), "for=\"n\"", List.of("label \"text\"")));
    }

    @Test
    void shouldAskAPerson_whenAnIdIsThereTwiceOrAHandlerIsNew() {
        assertThat(compare("<p id=a>1</p><input name=n>", "<p id=a>1</p><input name=n id=a>").toCheck()).singleElement().asString()
                .contains("the id a", "2 elements");
        assertThat(compare("<p id=a>1</p><p id=a>2</p>", "<p id=a>1</p><p id=a>2</p>").toCheck()).isEmpty();
        assertThat(compare("<input name=n>", "<input name=n onfocus=f()>").toCheck())
                .containsExactly("input[name=n] has a new onfocus=\"f()\"");
        assertThat(compare("<input name=n>", "<input name=n data-on-focus=x>").toCheck()).isEmpty();
    }

    @Test
    void shouldAskAPerson_whenAScriptIsGoneAndNoOtherCame() {
        String page = "<html><body><p>Saved</p>%s</body></html>";
        String closes = page.formatted("<script>opener.refresh(); window.close();</script>");
        String libraries = page.formatted("<script src='/js/a.js'></script><script src='/js/b.js'></script>");

        assertThat(compare(closes, page.formatted("")).toCheck())
                .containsExactly("the script inline, 1 lines: opener.refresh(); window.close(); is gone, and no other came");
        assertThat(compare(libraries, page.formatted("<script src='/js/a.js?v=0123456789'></script>")).toCheck())
                .containsExactly("the script /js/b.js is gone, and no other came");
        assertThat(compare(closes, page.formatted("<script src='/js/close.js'></script>")).toCheck()).isEmpty();
    }

    @Test
    void shouldFindADifference_whenTheButtonOfALinkSendsTheForm() {
        String link = "<form><a href='#' onclick='f()'>Go</a></form>";
        assertThat(compare(link, "<form><button type=button data-on-click=x>Go</button></form>").differences()).isEmpty();
        assertThat(compare(link, "<form><button data-on-click=x>Go</button></form>").differences()).isNotEmpty();
        assertThat(compare(link, "<form><button type=submit data-on-click=x>Go</button></form>").differences()).isNotEmpty();
    }

    @Test
    void shouldCountEachState_inTheReport() throws IOException {
        PageRecording failed = new PageRecording("GET /x", 500, "", "", "", "");
        StringBuilder out = new StringBuilder();

        assertThat(PageComparison.report(
                Map.of("a", recording(BEFORE), "b", recording(BEFORE), "c", failed, "d", recording("<p>1</p>"), "e", recording("<body onload=f()>1</body>")),
                Map.of("a", recording(AFTER), "c", failed, "d", recording("<p>2</p>"), "e", recording("<body>1</body>")), out)).isFalse();

        assertThat(out.toString().lines().filter(line -> !line.startsWith(" "))).containsExactly(
                "same         a  GET /x", "NOT COMPARED b  GET /x", "NOT COMPARED c  GET /x", "DIFFERENT    d  GET /x", "CHECK        e  GET /x",
                "1 of 5 answers say and do the same, 1 to check, 1 different, 2 not compared",
                "1 have other elements or attributes for the look (LOOK): compare the pictures with scripts/compare-page-look.js");
        assertThat(out).contains("    only before\n", "    before: 500");
    }

    @Test
    void shouldBeContent_onlyIfAllPagesAreTheSame() throws IOException {
        Map<String, PageRecording> old = Map.of("a", recording("<body onload=f()>1</body>"));
        assertThat(PageComparison.report(old, old, new StringBuilder())).isTrue();
        assertThat(PageComparison.report(old, Map.of("a", recording("<body>1</body>")), new StringBuilder())).isFalse();
        assertThat(PageComparison.report(Map.of(), Map.of(), new StringBuilder())).isFalse();
    }

    @Test
    void shouldRemoveTheRecordingsOfAnEarlierRun_ofTheSameTest() throws IOException {
        for (String name : List.of("ATest.should-1", "ATest.should-12", "ATest.shouldNot-1", "BTest.should-1")) {
            Files.writeString(folder.resolve(name + ".page"), "");
        }

        PageRecording.removeEarlierRecordings(folder, "ATest.should");

        try (Stream<Path> left = Files.list(folder)) {
            assertThat(left.map(file -> file.getFileName().toString())).containsExactlyInAnyOrder("ATest.shouldNot-1.page", "BTest.should-1.page");
        }
    }

    private static PageComparison.Result compare(String before, String after) {
        return PageComparison.compare(recording(before), recording(after));
    }

    private static PageRecording recording(String body) {
        return new PageRecording("GET /x", 200, "", "", "", body);
    }
}
