package dev.wander.android.opentagviewer.python;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import dev.wander.android.opentagviewer.python.PythonAuthService.LOGIN_STATE;
import dev.wander.android.opentagviewer.python.PythonAuthService.PythonAuthResponse;

/**
 * {@link PythonAuthService#retrieveAuthData} against the app's real Python, for issue #311.
 *
 * <p>The screen's tests fake this call and the Python tests never cross into Java, so neither
 * notices if the refusal stops being recognised on the way over and is stored as a session.
 */
@RunWith(AndroidJUnit4.class)
public class OnlyASessionThatCanLocateIsHandedOverTest {

    private static Python py;

    @BeforeClass
    public static void startPython() {
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(
                    getInstrumentation().getTargetContext().getApplicationContext()));
        }
        py = Python.getInstance();
    }

    /** A finished sign-in with these service tokens, written as a Python dict. */
    private static PythonAuthResponse signedInWith(final String tokens) {
        final PyObject scope = py.getBuiltins().callAttr("dict");
        py.getBuiltins().callAttr("exec", String.join("\n",
                "from findmy.reports.state import LoginState",
                "class Account:",
                "    login_state = LoginState.LOGGED_IN",
                "    service_tokens = " + tokens,
                "    def to_json(self):",
                "        return {'the': 'session'}",
                "account = Account()"), scope);
        return new PythonAuthResponse(
                scope.callAttr("get", "account"), LOGIN_STATE.LOGGED_IN, null);
    }

    @Test
    public void aSignInWithoutTheTokenFailsWithItsReason() {
        final PythonAccountLoginException refused = assertThrows(PythonAccountLoginException.class,
                () -> PythonAuthService.retrieveAuthData(signedInWith("{'mmeAuthToken': 'x'}"))
                        .blockingFirst());

        assertEquals(PythonAccountLoginException.REASON_NO_FIND_MY_TOKEN, refused.getReason());
    }

    @Test
    public void aSignInWithTheTokenIsHandedOver() {
        assertEquals("{\"the\": \"session\"}", new String(PythonAuthService.retrieveAuthData(
                signedInWith("{'searchPartyToken': 'x'}")).blockingFirst()));
    }
}
