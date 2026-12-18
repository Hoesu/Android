package com.libraryseat.app;

import android.content.Intent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;

import com.libraryseat.app.data.DemoAccount;
import com.libraryseat.app.data.FirebaseRefs;

import org.junit.Test;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.junit.Assert.assertEquals;

public class ReleaseNoticeTest {
    @Test public void showOnceAfterExpiryWithoutChangingPenalty() {
        Intent home = new Intent(ApplicationProvider.getApplicationContext(), DemoHomeActivity.class)
                .putExtra(DemoHomeActivity.EXTRA, true);
        try (ActivityScenario<DemoHomeActivity> screen = ActivityScenario.launch(home)) {
            onView(withId(R.id.testAlerts)).check(matches(isDisplayed()));
            screen.onActivity(a -> {
                long now = FirebaseRefs.serverNow();
                a.demo.select(DemoAccount.Mode.SUSPENDED, now);
                a.status.refreshDemo(now);
                a.render();
            });
            onView(withText(R.string.release_title)).check(doesNotExist());
            long expired = FirebaseRefs.serverNow() - 1000;
            screen.onActivity(a -> {
                a.demo.suspendedUntil = expired;
                a.status.refreshDemo(FirebaseRefs.serverNow());
                a.render();
            });
            onView(withText(R.string.release_title)).check(matches(isDisplayed()));
            onView(withId(android.R.id.button1)).perform(click());
            screen.onActivity(a -> {
                a.render();
                assertEquals(expired, a.demo.suspendedUntil);
                assertEquals(6L, a.demo.violations);
                a.demo.select(DemoAccount.Mode.CLEAN, FirebaseRefs.serverNow());
            });
            onView(withText(R.string.release_title)).check(doesNotExist());
        }
    }
}
