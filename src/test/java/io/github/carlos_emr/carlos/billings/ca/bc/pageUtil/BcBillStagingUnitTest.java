/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Each open BC bill is found only by its own key (issue #4673).
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC bill staging")
class BcBillStagingUnitTest {

    private final MockHttpSession session = new MockHttpSession();

    @ParameterizedTest
    @ValueSource(strings = {"", "short", "AAAAAAAAAAAAAAAAAAAAA!", "AAAAAAAAAAAAAAAAAAAAAAA"})
    void shouldFindNoBill_whenTheKeyIsMalformed(String key) {
        open(bill("101"));
        MockHttpServletRequest request = request();
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);

        assertThat(BcBillStaging.resume(request)).isNull();
        assertThat(request.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldDropTheOldestBill_whenMoreBillsAreOpenedThanTheCap() {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i <= BcBillStaging.MAX_ENTRIES; i++) {
            keys.add(open(bill(Integer.toString(100 + i))));
        }

        assertThat(resume(keys.get(0))).isNull();
        assertThat(resume(keys.get(keys.size() - 1)).getPatientNo())
                .isEqualTo(Integer.toString(100 + BcBillStaging.MAX_ENTRIES));
    }

    @Test
    void shouldKeepABillStillInUse_whenOtherBillsNeedRoom() {
        String inUse = open(bill("100"));
        List<String> others = new ArrayList<>();
        for (int i = 1; i < BcBillStaging.MAX_ENTRIES; i++) {
            others.add(open(bill(Integer.toString(100 + i))));
        }
        // The first window continues its bill (Continue, Go Back, Save) after the others opened.
        assertThat(resume(inUse)).isNotNull();

        open(bill("999"));

        assertThat(resume(inUse).getPatientNo()).isEqualTo("100");
        assertThat(resume(others.get(0))).isNull();
    }

    @Test
    void shouldCloseOnlyTheSavedBill_whenItIsFinished() {
        String waiting = open(bill("100"));
        String saved = open(bill("101"));

        finish(saved);

        assertThat(resume(saved)).isNull();
        assertThat(resume(waiting).getPatientNo()).isEqualTo("100");
    }

    @Test
    void shouldFindNoBill_whenASavedBillIsNamedAgain() {
        String saved = open(bill("101"));

        finish(saved);

        // Issue #7115: Back to the bill form and Continue, or an old review, must not bill it again.
        assertThat(resume(saved)).isNull();
    }

    @Test
    void shouldFindNoBill_whenTheRequestHasNoSession() {
        String key = open(bill("101"));
        // A well-formed key from a request whose session ended, or that never had one.
        MockHttpServletRequest noSession = new MockHttpServletRequest();
        noSession.setParameter(BcBillStaging.KEY_PARAMETER, key);

        assertThat(BcBillStaging.resume(noSession)).isNull();
        assertThat(noSession.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isNull();
        assertThat(noSession.getSession(false)).isNull();
    }

    @Test
    void shouldChangeNothing_whenFinishingARequestThatNamesNoBill() {
        String key = open(bill("101"));
        Object before = session.getAttribute(session.getAttributeNames().nextElement());

        BcBillStaging.finish(request());

        assertThat(session.getAttribute(session.getAttributeNames().nextElement())).isSameAs(before);
        assertThat(resume(key)).isNotNull();
    }

    @Test
    void shouldHandTheBillToThePageWithoutStagingIt_whenRendering() {
        String key = open(bill("101"));
        MockHttpServletRequest reRender = request();
        reRender.setAttribute(BcBillStaging.KEY_ATTRIBUTE, key);
        BillingSessionBean shown = bill("101");

        BcBillStaging.render(reRender, shown);

        assertThat(reRender.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isSameAs(shown);
        assertThat(reRender.getAttribute(BcBillStaging.KEY_ATTRIBUTE)).isNull();
        assertThat(resume(key)).isNotSameAs(shown);
    }

    @Test
    void shouldStoreTheUpdatedBill_whenAStepSavesIt() {
        String key = open(bill("101"));
        MockHttpServletRequest step = request();
        step.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean bill = BcBillStaging.resume(step);
        Object before = session.getAttributeNames().nextElement();
        Object storedBefore = session.getAttribute((String) before);

        bill.setDx1("FAKE-dx");
        BcBillStaging.save(step, bill);

        assertThat(session.getAttribute((String) before)).isNotSameAs(storedBefore);
        assertThat(resume(key).getDx1()).isEqualTo("FAKE-dx");
    }

    @Test
    void shouldChangeTheStagedBillOnlyWhenStored_whenAStepEditsItsCopy() {
        BillingSessionBean opened = bill("101");
        String key = open(opened);
        MockHttpServletRequest step = request();
        step.setParameter(BcBillStaging.KEY_PARAMETER, key);

        BillingSessionBean edited = BcBillStaging.resume(step);
        edited.setDx1("FAKE-dx");
        opened.setDx2("FAKE-after-open");

        // Neither the step's copy nor the object the bill was opened with is the staged bill.
        assertThat(step.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isSameAs(edited);
        assertThat(resume(key).getDx1()).isNull();
        assertThat(resume(key).getDx2()).isNull();
        BcBillStaging.save(step, edited);
        assertThat(resume(key).getDx1()).isEqualTo("FAKE-dx");
    }

    @Test
    void shouldSaveTheReviewedBill_whenAnotherWindowContinuesTheSameBillDuringTheSave() {
        String key = open(bill("101"));
        String shown = revisionShownFor(key);
        BcBillStaging.SaveAttempt saving = BcBillStaging.beginSave(saveRequest(key, shown), shown);
        assertThat(saving.outcome()).isEqualTo(BcBillStaging.SaveStart.STARTED);

        // A duplicated tab (or Back, edit and Continue) changes the same bill while the save runs.
        MockHttpServletRequest cont = request();
        cont.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean continued = BcBillStaging.resume(cont);
        continued.setPatientNo("FAKE-202");
        continued.setDx1("FAKE-dx");
        BcBillStaging.save(cont, continued);

        // The save bills the bill as reviewed, never a mix of its own codes and the new header.
        assertThat(saving.bill().getPatientNo()).isEqualTo("101");
        assertThat(saving.bill().getDx1()).isNull();
    }

    @Test
    void shouldSaveTheReviewedBill_whenAContinueEditsItsCopyAsTheSaveStarts() {
        String key = open(bill("101"));
        String shown = revisionShownFor(key);
        // A Continue resumed the bill and is still changing it when the save starts.
        MockHttpServletRequest cont = request();
        cont.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean continued = BcBillStaging.resume(cont);

        BcBillStaging.SaveAttempt saving = BcBillStaging.beginSave(saveRequest(key, shown), shown);
        continued.setDx1("FAKE-dx");

        assertThat(saving.outcome()).isEqualTo(BcBillStaging.SaveStart.STARTED);
        assertThat(saving.bill().getDx1()).isNull();
    }

    @Test
    void shouldPostTheRevisionOfTheBillItShows_whenAnotherContinueStoresBeforeTheReviewRenders() {
        String key = open(bill("101"));
        // Window A continues the bill; before its review renders, a duplicated tab continues the
        // same bill with other codes.
        MockHttpServletRequest first = request();
        first.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean shownByFirst = BcBillStaging.resume(first);
        shownByFirst.setDx1("FAKE-250");
        BcBillStaging.save(first, shownByFirst);
        MockHttpServletRequest second = request();
        second.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean shownBySecond = BcBillStaging.resume(second);
        shownBySecond.setDx1("FAKE-401");
        BcBillStaging.save(second, shownBySecond);

        // Each review posts the revision of the bill it shows, not the bill's revision when it renders.
        String firstRevision = BcBillStaging.revision(first);
        String secondRevision = BcBillStaging.revision(second);
        assertThat(((BillingSessionBean) first.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).getDx1()).isEqualTo("FAKE-250");
        assertThat(firstRevision).isEqualTo("2");
        assertThat(secondRevision).isEqualTo("3");

        // So the first review cannot bill the second window's codes; the second bills its own.
        assertThat(BcBillStaging.beginSave(saveRequest(key, firstRevision), firstRevision).outcome())
                .isEqualTo(BcBillStaging.SaveStart.STALE);
        BcBillStaging.SaveAttempt saving = BcBillStaging.beginSave(saveRequest(key, secondRevision), secondRevision);
        assertThat(saving.outcome()).isEqualTo(BcBillStaging.SaveStart.STARTED);
        assertThat(saving.bill().getDx1()).isEqualTo("FAKE-401");
    }

    @Test
    void shouldShowTheRevisionTheSaveTook_whenTheSaveStarts() {
        String key = open(bill("101"));
        String shown = revisionShownFor(key);
        MockHttpServletRequest save = saveRequest(key, shown);

        assertThat(BcBillStaging.beginSave(save, shown).outcome()).isEqualTo(BcBillStaging.SaveStart.STARTED);
        assertThat(BcBillStaging.revision(save)).isEqualTo(shown);
    }

    @Test
    void shouldShowNoRevision_whenARenderHandsTheBillWithoutStagingIt() {
        String key = open(bill("101"));
        MockHttpServletRequest reload = request();
        reload.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BcBillStaging.resume(reload);

        BcBillStaging.render(reload, bill("101"));

        assertThat(BcBillStaging.revision(reload)).isEmpty();
    }

    @Test
    void shouldLeaveAClosedBillClosed_whenAStepStoresOrFinishesItAgain() {
        String key = open(bill("101"));
        MockHttpServletRequest step = request();
        step.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean continued = BcBillStaging.resume(step);
        String shown = BcBillStaging.revision(step);
        // Another request saved and closed the bill while this step still held its copy.
        finish(key);

        BcBillStaging.save(step, continued);
        BcBillStaging.finish(step);

        assertThat(resume(key)).isNull();
        assertThat(BcBillStaging.revision(step)).isEqualTo(shown);
        assertThat(BcBillStaging.beginSave(saveRequest(key, shown), shown).outcome())
                .isEqualTo(BcBillStaging.SaveStart.EXPIRED);
    }

    @Test
    void shouldKeepNewerChanges_whenAnotherBillFinishesAfterAConcurrentEdit() {
        String key = open(bill("101"));
        var save = request();
        save.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean original = BcBillStaging.resume(save);
        var edit = request();
        edit.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean newer = BcBillStaging.resume(edit);
        newer.setBillingProvider("222");
        BcBillStaging.save(edit, newer);

        assertThat(BcBillStaging.keepNewerDraftAfterSave(save, original)).isTrue();
        assertThat(resume(key).getBillingProvider()).isEqualTo("222");
    }

    @Test
    void shouldNotReportDraftConflict_whenSessionDisappearsAfterCommit() {
        MockHttpServletRequest save = new MockHttpServletRequest();
        save.setAttribute(BcBillStaging.KEY_ATTRIBUTE, open(bill("101")));

        assertThat(BcBillStaging.keepNewerDraftAfterSave(save, bill("101"))).isFalse();
        assertThat(save.getSession(false)).isNull();
    }

    @Test
    void shouldStoreAndCloseQuietly_whenTheSessionEndedAfterTheBillWasCommitted() {
        String key = open(bill("101"));
        // A logout in another tab ended the session after the save committed the bill.
        MockHttpSession ended = new MockHttpSession();
        ended.invalidate();
        HttpServletRequest save = mock(HttpServletRequest.class);
        when(save.getAttribute(BcBillStaging.KEY_ATTRIBUTE)).thenReturn(key);
        when(save.getSession(false)).thenReturn(ended);

        assertThatCode(() -> BcBillStaging.save(save, bill("101"))).doesNotThrowAnyException();
        assertThatCode(() -> BcBillStaging.finish(save)).doesNotThrowAnyException();
    }

    @Test
    void shouldGiveTheBillANewRevision_eachTimeItIsStored() {
        String key = open(bill("101"));
        String opened = revisionShownFor(key);

        MockHttpServletRequest step = request();
        step.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BcBillStaging.save(step, BcBillStaging.resume(step));

        assertThat(opened).isEqualTo("1");
        assertThat(revisionShownFor(key)).isEqualTo("2");
        assertThat(BcBillStaging.revision(request())).isEmpty();
    }

    @Test
    void shouldTakeTheBillForOneSave_whenTheReviewShowsItsCurrentRevision() {
        BillingSessionBean bill = bill("101");
        String key = open(bill);
        MockHttpServletRequest first = saveRequest(key, revisionShownFor(key));

        BcBillStaging.SaveAttempt started = BcBillStaging.beginSave(first, revisionShownFor(key));

        assertThat(started.outcome()).isEqualTo(BcBillStaging.SaveStart.STARTED);
        // The save gets its own copy of the staged bill, and its page is handed the same copy.
        assertThat(started.bill()).isNotSameAs(bill);
        assertThat(started.bill().getPatientNo()).isEqualTo("101");
        assertThat(first.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isSameAs(started.bill());
        // Another review of the same bill holds another token; it waits for this save.
        MockHttpServletRequest second = saveRequest(key, revisionShownFor(key));
        assertThat(BcBillStaging.beginSave(second, revisionShownFor(key)).outcome())
                .isEqualTo(BcBillStaging.SaveStart.BUSY);

        BcBillStaging.endSave(first);
        assertThat(BcBillStaging.beginSave(second, revisionShownFor(key)).outcome())
                .isEqualTo(BcBillStaging.SaveStart.STARTED);
    }

    @Test
    void shouldRefuseTheSave_whenTheReviewShowsAnOlderRevision() {
        String key = open(bill("101"));
        String shown = revisionShownFor(key);
        // The bill changed after the review was rendered: Continue again, or an "Another Bill" save.
        MockHttpServletRequest step = request();
        step.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BcBillStaging.save(step, BcBillStaging.resume(step));

        assertThat(BcBillStaging.beginSave(saveRequest(key, shown), shown).outcome())
                .isEqualTo(BcBillStaging.SaveStart.STALE);
        assertThat(BcBillStaging.beginSave(saveRequest(key, null), null).outcome())
                .isEqualTo(BcBillStaging.SaveStart.STALE);
    }

    @Test
    void shouldFindNoBillToSave_whenTheBillIsClosedOrNeverNamed() {
        String key = open(bill("101"));
        String shown = revisionShownFor(key);
        finish(key);

        assertThat(BcBillStaging.beginSave(saveRequest(key, shown), shown).outcome())
                .isEqualTo(BcBillStaging.SaveStart.EXPIRED);
        assertThat(BcBillStaging.beginSave(saveRequest("short", shown), shown).outcome())
                .isEqualTo(BcBillStaging.SaveStart.EXPIRED);
        MockHttpServletRequest noSession = new MockHttpServletRequest();
        noSession.setParameter(BcBillStaging.KEY_PARAMETER, key);
        assertThat(BcBillStaging.beginSave(noSession, shown).outcome()).isEqualTo(BcBillStaging.SaveStart.EXPIRED);
        // Ending a save that never started changes nothing.
        BcBillStaging.endSave(noSession);
        BcBillStaging.endSave(request());
    }

    @Test
    void shouldLeaveTheDraftUnchanged_whenCleanupHasNoMatchingSave() {
        String key = open(bill("101"));
        String shown = revisionShownFor(key);
        var editor = request();
        editor.setAttribute(BcBillStaging.KEY_ATTRIBUTE, "invalid");
        BcBillStaging.endSave(editor);
        editor.setAttribute(BcBillStaging.KEY_ATTRIBUTE, key);
        BcBillStaging.endSave(editor);
        assertThat(revisionShownFor(key)).isEqualTo(shown);
        assertThat(BcBillStaging.beginSave(saveRequest(key, shown), shown).outcome()).isEqualTo(BcBillStaging.SaveStart.STARTED);
    }

    @Test
    void shouldForgetTheSaveState_whenTheBillIsClosedOrDropped() {
        String saved = open(bill("100"));
        List<String> others = new ArrayList<>();
        for (int i = 1; i <= BcBillStaging.MAX_ENTRIES; i++) {
            others.add(open(bill(Integer.toString(100 + i))));
        }
        finish(others.get(0));

        @SuppressWarnings("unchecked")
        Map<String, ?> states = (Map<String, ?>) session.getAttribute(BcBillStaging.class.getName() + ".saveStates");
        assertThat(states.keySet()).doesNotContain(saved, others.get(0)).hasSize(BcBillStaging.MAX_ENTRIES - 1);
    }

    @Test
    void shouldEndTheSaveQuietly_whenTheSessionEndedWhileTheBillWasSaved() {
        String key = open(bill("101"));
        // A logout in another tab ended the session after this request took it.
        MockHttpSession ended = new MockHttpSession();
        ended.invalidate();
        HttpServletRequest save = mock(HttpServletRequest.class);
        when(save.getAttribute(BcBillStaging.KEY_ATTRIBUTE)).thenReturn(key);
        when(save.getSession(false)).thenReturn(ended);

        assertThatCode(() -> BcBillStaging.endSave(save)).doesNotThrowAnyException();
    }

    /** The revision {@code billingCreated.jsp} renders for the bill {@code key} names. */
    private String revisionShownFor(String key) {
        MockHttpServletRequest page = request();
        page.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BcBillStaging.resume(page);
        return BcBillStaging.revision(page);
    }

    private MockHttpServletRequest saveRequest(String key, String revision) {
        MockHttpServletRequest save = request();
        save.setParameter(BcBillStaging.KEY_PARAMETER, key);
        if (revision != null) {
            save.setParameter(BcBillStaging.REVISION_PARAMETER, revision);
        }
        return save;
    }

    private String open(BillingSessionBean bill) {
        return BcBillStaging.open(request(), bill);
    }

    private void finish(String key) {
        MockHttpServletRequest save = request();
        save.setParameter(BcBillStaging.KEY_PARAMETER, key);
        assertThat(BcBillStaging.resume(save)).isNotNull();
        BcBillStaging.finish(save);
    }

    private BillingSessionBean resume(String key) {
        MockHttpServletRequest request = request();
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);
        return BcBillStaging.resume(request);
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }

    private static BillingSessionBean bill(String patient) {
        BillingSessionBean bill = new BillingSessionBean();
        bill.setPatientNo(patient);
        return bill;
    }
}
