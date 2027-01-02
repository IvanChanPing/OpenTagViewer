package dev.wander.android.opentagviewer;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.intent.Intents.intended;
import static androidx.test.espresso.intent.Intents.intending;
import static androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation.ActivityResult;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.widget.Button;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.ColorUtils;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.intent.Intents;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import dev.wander.android.opentagviewer.anisette.FakeAnisetteSource;
import dev.wander.android.opentagviewer.db.datastore.UserAuthDataStore;
import dev.wander.android.opentagviewer.db.datastore.UserSettingsDataStore;
import dev.wander.android.opentagviewer.db.repo.UserAuthRepository;
import dev.wander.android.opentagviewer.db.repo.UserSettingsRepository;
import dev.wander.android.opentagviewer.db.repo.model.UserSettings;
import dev.wander.android.opentagviewer.python.AppDependencies;
import dev.wander.android.opentagviewer.python.FakeAppleAuthService;
import dev.wander.android.opentagviewer.service.web.FakeAnisetteServerTester;
import dev.wander.android.opentagviewer.util.android.AppCryptographyUtil;

/**
 * A remote Anisette server signs in and then loads no locations, so the app must not lead anybody
 * there, and must lead back whoever is there already.
 *
 * <p>Since 2026-10-12 Apple gives the Find My token only to a sign-in from a Mac or an iPhone
 * (#311). This screen used to offer a server after every refusal by Apple, and stored that choice
 * for good (#347).
 *
 * <p>Everything is real except the three things that reach the network. The Anisette fake steps
 * aside once a server is chosen, as the real source does, so the sign-in is recorded as remote.
 */
@LargeTest
@RunWith(AndroidJUnit4.class)
public class AServerSignInLoadsNoLocationsTest {

    private static final String EMAIL = "someone@example.com";
    private static final String PASSWORD = "hunter2";
    private static final String CODE = "123456";
    private static final String SERVER = "https://ani.sidestore.io";

    private FakeAppleAuthService apple;
    private ActivityScenario<AppleLoginActivity> scenario;

    private DeviceStateGuard deviceState;
    private int nightModeBefore;

    @Before
    public void setUp() {
        this.deviceState = DeviceStateGuard.capture(getInstrumentation().getTargetContext());
        this.nightModeBefore = AppCompatDelegate.getDefaultNightMode();

        signEverybodyOut();
        store(UserSettings.builder().build());

        AppDependencies.replaceServerTester(FakeAnisetteServerTester.thatIsUp());
        AppDependencies.replaceAnisette(settings -> settings.usesLocalAnisette(false)
                ? FakeAnisetteSource.ready()
                : FakeAnisetteSource.unavailable("a remote Anisette server is selected in Settings"));

        Intents.init();
        intending(hasComponent(MapsActivity.class.getName()))
                .respondWith(new ActivityResult(Activity.RESULT_OK, null));
    }

    @After
    public void tearDown() {
        if (this.scenario != null) {
            this.scenario.close();
        }
        Intents.release();
        AppDependencies.reset();
        getInstrumentation().runOnMainSync(
                () -> AppCompatDelegate.setDefaultNightMode(this.nightModeBefore));

        getInstrumentation().waitForIdleSync();
        signEverybodyOut();
        this.deviceState.restore();
    }

    // ----- a refusal never leads to a server ----------------------------------------------------

    @Test
    public void appleDecliningOffersNoServer() {
        launchAgainst(FakeAppleAuthService.appleIsDeclining());
        signIn();

        seesTheError(text(R.string.login_failed_apple_declined));
        offersNothingButTheReport();
    }

    /** Issue #248: the sentence keeps Apple's own text, which carries the code a report needs. */
    @Test
    public void aRefusalBeforeThePasswordOffersNoServer() {
        launchAgainst(FakeAppleAuthService.refusesBeforeThePassword());
        signIn();

        seesTheError(getInstrumentation().getTargetContext().getString(
                R.string.login_failed_refused_before_password,
                "Email verification failed (ec=-1): This action cannot be completed at this time."));
        offersNothingButTheReport();
    }

    // ----- a server's sign-in that cannot load locations ----------------------------------------

    @Test
    public void aServerSignInIsRefusedAndNotStored() {
        aServerIsChosen();
        launchAgainst(FakeAppleAuthService.signsInImmediately().givingServersNoFindMyToken());
        signIn();

        seesTheError(text(R.string.login_failed_no_find_my_token));
        seesTheWayBack();
        nobodyIsSignedIn();
    }

    /** Most accounts go this way, and the first version of the check never saw them. */
    @Test
    public void soIsOneThatNeededACode() {
        aServerIsChosen();
        launchAgainst(FakeAppleAuthService.wantsTwoFactor().givingServersNoFindMyToken());
        signIn();
        enterACode();

        seesTheError(text(R.string.login_failed_no_find_my_token));
        seesTheWayBack();
        onView(withId(R.id.login_2fa_container)).check(matches(not(isDisplayed())));
        nobodyIsSignedIn();
    }

    @Test
    public void takingTheWayBackSignsInFromThisPhone() {
        aServerIsChosen();
        launchAgainst(FakeAppleAuthService.signsInImmediately().givingServersNoFindMyToken());
        signIn();
        takeTheWayBack();
        signIn();

        Eventually.check(() -> intended(hasComponent(MapsActivity.class.getName())));
        assertTrue("the second sign-in used this phone",
                this.apple.anisetteUsed().wasSessionEstablishedLocally());
        assertEquals(UserSettings.ANISETTE_LOCAL, storedSettings().getAnisetteMode());
        assertTrue("and it was kept", someoneIsSignedIn());
    }

    /** The code boxes and the chosen number must not be left over from the first attempt. */
    @Test
    public void takingTheWayBackWorksWithACodeBothTimes() {
        aServerIsChosen();
        launchAgainst(FakeAppleAuthService.wantsTwoFactor().givingServersNoFindMyToken());
        signIn();
        enterACode();
        takeTheWayBack();
        signIn();
        enterACode();

        Eventually.check(() -> intended(hasComponent(MapsActivity.class.getName())));
        assertEquals(2, this.apple.timesCalled("submitCode"));
        assertTrue(someoneIsSignedIn());
    }

    /** This phone is not a remote server, so it is not blamed on one or offered as the fix. */
    @Test
    public void theSameAnswerForThisPhoneAsksForAReport() {
        launchAgainst(FakeAppleAuthService.signsInImmediately().givingNobodyAFindMyToken());
        signIn();

        seesTheError(text(R.string.login_failed_no_find_my_token_local));
        offersNothingButTheReport();
        nobodyIsSignedIn();
    }

    @Test
    public void theErrorIsReadableInLightMode() {
        theErrorIsReadable(AppCompatDelegate.MODE_NIGHT_NO, "light");
    }

    @Test
    public void theErrorIsReadableInDarkMode() {
        theErrorIsReadable(AppCompatDelegate.MODE_NIGHT_YES, "dark");
    }

    private void theErrorIsReadable(final int nightMode, final String name) {
        getInstrumentation().runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(nightMode));
        aServerIsChosen();
        launchAgainst(FakeAppleAuthService.signsInImmediately().givingServersNoFindMyToken());
        signIn();
        seesTheWayBack();

        this.scenario.onActivity(activity -> {
            assertEquals("this is the theme it says it is",
                    nightMode == AppCompatDelegate.MODE_NIGHT_YES,
                    (activity.getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);

            final Button button = activity.findViewById(R.id.login_error_sign_in_from_this_phone);
            assertEquals("the label is on one line", 1, button.getLineCount());
            assertEquals("the label is whole", 0, button.getLayout().getEllipsisCount(0));

            final int box = activity.findViewById(R.id.login_error_container)
                    .getBackgroundTintList().getDefaultColor();
            final double ratio = ColorUtils.calculateContrast(button.getCurrentTextColor(), box);
            assertTrue("the label is only " + ratio + ":1 against the box", ratio >= 4.5);
        });
        shoot("server-sign-in-error-" + name);
    }

    // ------------------------------------------------------------------------------------

    private static UserSettings.UserSettingsBuilder aServer() {
        return UserSettings.builder()
                .anisetteMode(UserSettings.ANISETTE_REMOTE).anisetteServerUrl(SERVER);
    }

    private void aServerIsChosen() {
        store(aServer().build());
    }

    private void launchAgainst(final FakeAppleAuthService withApple) {
        this.apple = withApple;
        AppDependencies.replaceAuthService(withApple);
        launch();
    }

    private static String text(final int string) {
        return getInstrumentation().getTargetContext().getString(string);
    }

    private static void seesTheError(final String expected) {
        Eventually.check(() -> onView(withId(R.id.login_error_message_text))
                .perform(scrollTo()).check(matches(isDisplayed())));
        onView(withId(R.id.login_error_message_text)).check(matches(withText(expected)));
    }

    private static void offersNothingButTheReport() {
        onView(withId(R.id.login_error_sign_in_from_this_phone))
                .check(matches(not(isDisplayed())));
        onView(withId(R.id.anisetteRemoteSection)).check(matches(not(isDisplayed())));
        onView(withId(R.id.login_error_export_logs)).perform(scrollTo())
                .check(matches(isDisplayed()));
    }

    private static void seesTheWayBack() {
        Eventually.check(() -> onView(withId(R.id.login_error_sign_in_from_this_phone))
                .perform(scrollTo()).check(matches(isDisplayed())));
    }

    private static void takeTheWayBack() {
        seesTheWayBack();
        Eventually.perform("sign in from this phone",
                () -> UserSettings.ANISETTE_LOCAL.equals(storedSettings().getAnisetteMode()),
                () -> onView(withId(R.id.login_error_sign_in_from_this_phone))
                        .perform(scrollTo(), click()));
        Eventually.check(() -> onView(withId(R.id.login_error_container))
                .check(matches(not(isDisplayed()))));
        TestPace.afterAStep();
    }

    private void enterACode() {
        Eventually.check(() -> onView(withText(getInstrumentation().getTargetContext()
                        .getString(R.string.auth_by_sms_to_x, FakeAppleAuthService.PHONE_ONE)))
                .perform(click()));
        TestPace.afterAStep();
        Eventually.check(() -> onView(withId(R.id.twofactorauth_textinput_1))
                .check(matches(isDisplayed())));
        onView(withId(R.id.twofactorauth_textinput_1)).perform(replaceText(CODE));
        TestPace.afterAStep();
    }

    private void shoot(final String name) {
        final Activity[] shown = new Activity[1];
        this.scenario.onActivity(activity -> shown[0] = activity);
        Shot.of(shown[0], name);
    }

    private static boolean someoneIsSignedIn() {
        return new UserAuthRepository(
                UserAuthDataStore.getInstance(getInstrumentation().getTargetContext()),
                new AppCryptographyUtil()).getUserAuth().blockingFirst().isPresent();
    }

    private static void nobodyIsSignedIn() {
        assertFalse("a session that loads no locations must not be stored", someoneIsSignedIn());
    }

    private void launch() {
        this.scenario = ActivityScenario.launch(AppleLoginActivity.class);
        TestPace.afterAStep();
    }

    /**
     * Fill the account form and sign in, waiting for the login count to actually rise.
     *
     * <p>The count, not the button's exception: a tap can miss the still-closing keyboard and
     * need retrying, while a tap that lands tears the screen down and throws from the same call.
     * Only "did another login happen" tells them apart - and it must be *another*, because this
     * runs a second time in the same test, when one login has already been made.
     */
    private void signIn() {
        final long before = apple.timesCalled("login");

        Eventually.check(() -> onView(withId(R.id.email_or_phone_input_field))
                .perform(scrollTo()).check(matches(isDisplayed())));

        onView(withId(R.id.email_or_phone_input_field)).perform(scrollTo(), replaceText(EMAIL));
        onView(withId(R.id.password_input_field))
                .perform(scrollTo(), replaceText(PASSWORD), closeSoftKeyboard());
        TestPace.afterAStep();

        Eventually.perform("the sign in button", () -> apple.timesCalled("login") > before,
                () -> onView(withId(R.id.login_button_main)).perform(scrollTo(), click()));
        TestPace.afterAStep();
    }

    private static UserSettings storedSettings() {
        return new UserSettingsRepository(UserSettingsDataStore.getInstance(
                getInstrumentation().getTargetContext())).getUserSettings();
    }

    private static void store(final UserSettings settings) {
        new UserSettingsRepository(
                UserSettingsDataStore.getInstance(getInstrumentation().getTargetContext()))
                .storeUserSettings(settings)
                .blockingAwait();
    }

    private static void signEverybodyOut() {
        final UserAuthRepository auth = new UserAuthRepository(
                UserAuthDataStore.getInstance(getInstrumentation().getTargetContext()),
                new AppCryptographyUtil());

        int consecutivelyEmpty = 0;
        for (int attempt = 0; attempt < 40 && consecutivelyEmpty < 3; attempt++) {
            if (auth.getUserAuth().blockingFirst().isEmpty()) {
                consecutivelyEmpty++;
            } else {
                consecutivelyEmpty = 0;
                auth.clearUser().blockingAwait();
            }
            SystemClock.sleep(50);
        }

        if (consecutivelyEmpty < 3) {
            throw new IllegalStateException("a stored session kept coming back");
        }
    }
}
