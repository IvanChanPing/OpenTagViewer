package dev.wander.android.opentagviewer.ui.maps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which phones get their MapLibre map drawn with Vulkan, and what takes it away again. */
public class VulkanTrialTest {
    private static final String THIS_PHONE = VulkanTrial.subjectFor(7, "13.9.0", "phone/build/1");
    private static final String THE_MAP = MapStartGuard.attemptFor("maplibre", 7, "13.9.0");

    private static final class Remembered implements MapStartGuard.Store {
        String value;

        @Override
        public String get() {
            return this.value;
        }

        @Override
        public void set(final String attempt) {
            this.value = attempt;
        }

        @Override
        public void clear() {
            this.value = null;
        }
    }

    private final Remembered answer = new Remembered();
    private final Remembered starting = new Remembered();
    private int processes = 0;

    private VulkanTrial trial() {
        return new VulkanTrial(this.answer, THIS_PHONE);
    }

    private MapStartGuard launch() {
        this.processes++;
        return new MapStartGuard(this.starting, THE_MAP, "process " + this.processes);
    }

    @Test
    public void aPhoneNobodyHasAskedStartsWithOpenGl() {
        assertFalse(this.trial().mayUse(this.launch()));
        assertTrue(this.trial().isDue());
    }

    @Test
    public void aPhoneThatDrewItUsesVulkanAndIsNotAskedAgain() {
        this.trial().record(true);

        assertTrue(this.trial().mayUse(this.launch()));
        assertFalse(this.trial().isDue());
    }

    @Test
    public void aPhoneThatCouldNotStaysWithOpenGlAndIsNotAskedAgain() {
        this.trial().record(false);

        assertFalse(this.trial().mayUse(this.launch()));
        assertFalse(this.trial().isDue());
    }

    /** The small picture drew, the real map did not: one crash, and never another. */
    @Test
    public void aCrashOfTheRealMapPutsThePhoneBackOnOpenGl() {
        this.trial().record(true);
        this.launch().started();

        assertFalse(this.trial().mayUse(this.launch()));
        assertFalse(this.trial().mayUse(this.launch()));
        assertFalse(this.trial().isDue());
        assertEquals("the OpenGL map must not be taken for the one that crashed", null, this.starting.value);
    }

    @Test
    public void leavingBeforeTheMapIsThereIsNotACrash() {
        this.trial().record(true);
        final MapStartGuard start = this.launch();
        start.started();
        start.finished();

        assertTrue(this.trial().mayUse(this.launch()));
    }

    @Test
    public void anUpdateOfTheAppOfMapLibreOrOfAndroidAsksAgain() {
        for (final String before : new String[]{
                VulkanTrial.subjectFor(6, "13.9.0", "phone/build/1"),
                VulkanTrial.subjectFor(7, "13.8.0", "phone/build/1"),
                VulkanTrial.subjectFor(7, "13.9.0", "phone/build/0")}) {
            for (final boolean works : new boolean[]{true, false}) {
                new VulkanTrial(this.answer, before).record(works);

                assertTrue(before, this.trial().isDue());
                assertFalse(before, this.trial().mayUse(this.launch()));
            }
        }
    }
}
