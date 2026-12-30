package dev.wander.android.opentagviewer.ui.maps;

/**
 * Whether MapLibre may draw with Vulkan on this phone, which only the phone itself can tell.
 *
 * <p>Some phones say they have Vulkan and have no driver for it, and on others the driver crashes
 * the app while it prepares the first picture. Neither shows in anything a phone reports about
 * itself. So {@link VulkanTrialService} draws a small map with Vulkan in a process of its own, and
 * what became of it is kept here. Until that is known the map is drawn with OpenGL, which every
 * phone this app supports has, so nobody waits for the answer.
 *
 * <p>The answer names the app version, the MapLibre version and the build of Android, because a new
 * driver comes with an update of Android: a change of any of them asks again.
 *
 * <p>Plain Java, so the decision is tested on the JVM.
 */
final class VulkanTrial {
    private static final String WORKS = "=works";
    private static final String FAILS = "=fails";

    private final MapStartGuard.Store store;
    private final String subject;

    VulkanTrial(final MapStartGuard.Store store, final String subject) {
        this.store = store;
        this.subject = subject;
    }

    static String subjectFor(final int appVersionCode, final String libraryVersion, final String androidBuild) {
        return appVersionCode + "/" + libraryVersion + "/" + androidBuild;
    }

    boolean passed() {
        return (this.subject + WORKS).equals(this.store.get());
    }

    boolean isDue() {
        return !this.passed() && !(this.subject + FAILS).equals(this.store.get());
    }

    void record(final boolean works) {
        this.store.set(this.subject + (works ? WORKS : FAILS));
    }

    /**
     * Whether this process may start the map with Vulkan. A start with Vulkan that never got as far
     * as drawing outweighs a trial that did: from then on it is OpenGL.
     *
     * @param vulkanStart the record of starting the map with Vulkan
     */
    boolean mayUse(final MapStartGuard vulkanStart) {
        if (!this.passed()) {
            return false;
        }
        if (vulkanStart.previousStartCrashed()) {
            this.record(false);
            vulkanStart.forget();
            return false;
        }
        return true;
    }
}
