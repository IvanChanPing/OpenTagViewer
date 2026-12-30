package dev.wander.android.opentagviewer.ui.maps;

/**
 * Remembers that a map was being started, so a map that kills the process is not started again on
 * every launch.
 *
 * <p>{@code MapsActivity} is the home screen and builds the map as it opens. A crash in a map's
 * native code or on its render thread is not an exception that screen could catch, so without this
 * the app would die on every launch and Settings, where another map can be chosen, would be out of
 * reach.
 *
 * <p>The record is written before the map starts and removed once it has drawn. One still there at
 * the next launch means the process died in between, and that launch opens another map. This is
 * {@code NativeLoadGuard} for something that finishes later instead of returning, hence
 * {@link #started} and {@link #finished} where that one has {@code around}.
 *
 * <p>The record names the attempt: only one for the same map, app version and library version
 * counts, so an update of either tries once more.
 *
 * <p>Plain Java, so the decision is tested on the JVM.
 */
final class MapStartGuard {

    /** Where the record lives. A write has to be on disk when {@link #set} returns. */
    interface Store {
        /** The recorded attempt, or null if there is none. */
        String get();

        void set(String attempt);

        void clear();
    }

    private final Store store;
    private final String attempt;
    private boolean starting = false;

    MapStartGuard(final Store store, final String attempt) {
        this.store = store;
        this.attempt = attempt;
    }

    static String attemptFor(final String provider, final int appVersionCode, final String libraryVersion) {
        return provider + "/" + appVersionCode + "/" + libraryVersion;
    }

    /** Whether this exact map was started before and never got as far as drawing. */
    boolean previousStartCrashed() {
        final String recorded = this.store.get();
        if (recorded == null) {
            return false;
        }
        if (recorded.equals(this.attempt)) {
            return true;
        }
        // The app or the library has changed since.
        this.store.clear();
        return false;
    }

    void started() {
        if (!this.starting) {
            this.starting = true;
            this.store.set(this.attempt);
        }
    }

    /**
     * The map has drawn, or the user left before it could.
     *
     * <p>Does nothing unless this guard has a start open: a screen is destroyed after the one
     * beneath it has resumed, and must not remove the record that one has just written.
     */
    void finished() {
        if (this.starting) {
            this.starting = false;
            this.store.clear();
        }
    }

    /** Remove the record so the map is tried again. Returns whether there was one. */
    boolean forget() {
        final boolean crashed = this.previousStartCrashed();
        this.store.clear();
        return crashed;
    }
}
