/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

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
                "href=\"/carlos/css/a.css?v=0123456789\"", "href=\"/carlos/css/b.css\"",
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
    void shouldReportPagesOfOneSideOnly_asDifferent() throws IOException {
        StringBuilder out = new StringBuilder();

        assertThat(PageComparison.report(Map.of("a", recording(BEFORE), "b", recording(BEFORE)),
                Map.of("a", recording(AFTER)), out)).isFalse();

        assertThat(out.toString().lines().filter(line -> !line.startsWith(" "))).containsExactly(
                "same      a  GET /x", "DIFFERENT b: only before", "1 of 2 answers say and do the same",
                "1 have other elements or attributes for the look (LOOK): compare the pictures with scripts/compare-page-look.js");
        assertThat(PageComparison.report(Map.of(), Map.of(), new StringBuilder())).isFalse();
    }

    private static PageComparison.Result compare(String before, String after) {
        return PageComparison.compare(recording(before), recording(after));
    }

    private static PageRecording recording(String body) {
        return new PageRecording("GET /x", 200, "", "", "", body);
    }
}
