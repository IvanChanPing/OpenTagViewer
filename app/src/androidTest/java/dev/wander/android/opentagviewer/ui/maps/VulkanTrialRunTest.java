package dev.wander.android.opentagviewer.ui.maps;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The real other process: that it answers, and that its death is noticed and stays its own. */
@RunWith(AndroidJUnit4.class)
public class VulkanTrialRunTest {

    private static Boolean resultOf(final int request) throws InterruptedException {
        final BlockingQueue<Boolean> result = new LinkedBlockingQueue<>();
        getInstrumentation().runOnMainSync(() -> VulkanTrialRun.start(
                getInstrumentation().getTargetContext(), request, result::add));
        return result.poll(40, TimeUnit.SECONDS);
    }

    /** Which answer depends on the device: not every emulator has Vulkan. */
    @Test
    public void drawingAMapWithVulkanGetsAnAnswer() throws InterruptedException {
        final Boolean works = resultOf(VulkanTrialService.DRAW);
        assertNotNull("no answer from the other process", works);
        Log.i("VulkanTrialRunTest", "Vulkan on this device: " + works);
    }

    @Test
    public void aDriverThatKillsTheProcessIsOneThatDoesNotWork() throws InterruptedException {
        assertEquals(Boolean.FALSE, resultOf(VulkanTrialService.DIE_INSTEAD));
    }
}
