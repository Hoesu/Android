package com.libraryseat.app;

import android.content.Intent;
import android.net.Uri;
import android.nfc.NfcAdapter;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.FirebaseRefs;
import com.libraryseat.app.data.Seat;

import org.junit.Test;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.containsString;
import static org.junit.Assert.assertEquals;

public class DemoNfcTest {
    private void tag(ActivityScenario<DemoHomeActivity> screen, String seat) {
        // 실제 스티커처럼 체험 계정 플래그 없이 전달한다.
        Intent tag = new Intent(ApplicationProvider.getApplicationContext(), NfcTagActivity.class)
                .setAction(NfcAdapter.ACTION_NDEF_DISCOVERED)
                .setData(Uri.parse("libraryseat://seat/" + seat))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        assertEquals(androidx.lifecycle.Lifecycle.State.RESUMED, screen.getState());
        InstrumentationRegistry.getInstrumentation().startActivitySync(tag);
    }

    @Test public void checkInOutReturnAndLeave() {
        Intent home = new Intent(ApplicationProvider.getApplicationContext(), DemoHomeActivity.class)
                .putExtra(DemoHomeActivity.EXTRA, true);
        try (ActivityScenario<DemoHomeActivity> screen = ActivityScenario.launch(home)) {
            screen.onActivity(a -> DemoHomeActivity.account(a).select(
                    DemoAccount.Mode.CLEAN, FirebaseRefs.serverNow()));
            tag(screen, "A-02");
            onView(withText(R.string.tag_seat_taken)).check(matches(isDisplayed()));
            pressBack();
            tag(screen, "A-01");
            onView(withText(R.string.tag_hours_message)).check(matches(isDisplayed()));
            onView(org.hamcrest.Matchers.allOf(withParent(withId(R.id.hourPicker)), withParentIndex(0))).perform(click());
            onView(withText(containsString("체크인 완료"))).check(matches(isDisplayed()));
            pressBack();
            int[] actions = {R.string.action_go_out, R.string.action_come_back, R.string.action_check_out};
            int[] results = {R.string.tag_go_out_done, R.string.tag_come_back_done, R.string.tag_check_out_done};
            for (int i = 0; i < actions.length; i++) {
                tag(screen, "A-01");
                onView(withText(actions[i])).perform(click());
                onView(withText(results[i])).check(matches(isDisplayed()));
                pressBack();
            }
            screen.onActivity(a -> assertEquals(Seat.STATUS_EMPTY,
                    DemoHomeActivity.account(a).seats.get("A-01").status));
        }
    }

    @Test public void externalTagUsesSuspensionOfVisibleDemoAccount() {
        Intent home = new Intent(ApplicationProvider.getApplicationContext(), DemoHomeActivity.class)
                .putExtra(DemoHomeActivity.EXTRA, true);
        try (ActivityScenario<DemoHomeActivity> screen = ActivityScenario.launch(home)) {
            screen.onActivity(a -> {
                DemoAccount demo = DemoHomeActivity.account(a);
                demo.select(DemoAccount.Mode.SUSPENDED, FirebaseRefs.serverNow());
            });
            tag(screen, "A-01");
            onView(withText(containsString("이용 정지 중"))).check(matches(isDisplayed()));
            onView(withText(R.string.tag_hours_message)).check(doesNotExist());
            pressBack();
            screen.onActivity(a -> assertEquals(Seat.STATUS_EMPTY,
                    DemoHomeActivity.account(a).seats.get("A-01").status));
        }
    }
}
