package dev.wander.android.opentagviewer.ui.maps;

import android.app.Service;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.VisibleForTesting;

import org.maplibre.android.MapLibre;
import org.maplibre.android.RenderingEngine;
import org.maplibre.android.WellKnownTileServer;
import org.maplibre.android.maps.Style;
import org.maplibre.android.snapshotter.MapSnapshotter;

import java.io.File;

/**
 * Draws one small map with Vulkan in a process of its own, so that a driver that crashes takes
 * nothing with it. See {@link VulkanTrial} for why and {@link VulkanTrialRun} for the side that
 * binds this.
 *
 * <p>The picture has an area, a line, a dashed line and a coloured icon, because the driver compiles
 * a program for each of them and that is where the known crashes are. It needs no network.
 *
 * <p>Like {@code AppleLibraryProbeService}, the process ends once the app lets go of it.
 */
public final class VulkanTrialService extends Service {
    private static final String TAG = VulkanTrialService.class.getSimpleName();

    /** The process name after the package, as declared in the manifest. */
    public static final String PROCESS_SUFFIX = ":vulkantrial";

    static final int DRAW = 1;
    static final int DREW = 2;
    static final int COULD_NOT_DRAW = 3;

    /** Tests only: end the process the way a crashing driver does, instead of drawing. */
    @VisibleForTesting
    static final int DIE_INSTEAD = 4;

    private static final int SIZE = 64;
    private static final String DOT = "dot";

    /**
     * Everything is in the text, not added to it: MapLibre reads it while the snapshotter is still
     * being made, which then cannot take a source or a layer yet (maplibre-native #4606).
     */
    private static final String STYLE = ("{'version':8,'sources':{'square':{'type':'geojson','data':"
            + "{'type':'Polygon','coordinates':[[[-20,-20],[20,-20],[20,20],[-20,20],[-20,-20]]]}}},'layers':["
            + "{'id':'area','type':'fill','source':'square','paint':{'fill-color':'#0f0'}},"
            + "{'id':'line','type':'line','source':'square','paint':{'line-width':4}},"
            + "{'id':'dashes','type':'line','source':'square','paint':{'line-width':2,'line-dasharray':[1,1]}},"
            + "{'id':'icon','type':'symbol','source':'square','layout':{'icon-image':'" + DOT + "'},"
            + "'paint':{'icon-color':'#00f'}}]}").replace('\'', '"');

    /** Kept, or it could be collected before it has drawn. */
    private MapSnapshotter snapshotter;

    @Override
    public IBinder onBind(final Intent intent) {
        return new Messenger(new Handler(Looper.getMainLooper(), this::handle)).getBinder();
    }

    private boolean handle(final Message message) {
        if (message.what == DIE_INSTEAD) {
            Process.killProcess(Process.myPid());
        }
        if (message.what != DRAW) {
            return false;
        }
        final Messenger replyTo = message.replyTo;
        try {
            this.draw(replyTo);
        } catch (final Throwable e) {
            // MapLibre throws an Error, not an Exception, when it finds no Vulkan it can use.
            Log.i(TAG, "Vulkan cannot draw a map on this phone", e);
            answer(replyTo, COULD_NOT_DRAW);
        }
        return true;
    }

    private void draw(final Messenger replyTo) {
        final Context context = new FilesOfItsOwn(this.getApplicationContext());
        MapLibre.getInstance(context, null, WellKnownTileServer.MapLibre, RenderingEngine.Type.VULKAN);

        final Bitmap dot = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        dot.eraseColor(Color.WHITE);
        this.snapshotter = new MapSnapshotter(context, new MapSnapshotter.Options(SIZE, SIZE)
                .withLogo(false)
                .withAttribution(false)
                .withStyleBuilder(new Style.Builder().fromJson(STYLE)));
        this.snapshotter.addImage(DOT, dot, true);
        this.snapshotter.start(snapshot -> {
            Log.i(TAG, "Vulkan drew a map in a separate process");
            answer(replyTo, DREW);
        }, error -> {
            Log.i(TAG, "Vulkan could not draw a map: " + error);
            answer(replyTo, COULD_NOT_DRAW);
        });
    }

    private static void answer(final Messenger replyTo, final int what) {
        try {
            replyTo.send(Message.obtain(null, what));
        } catch (final RemoteException e) {
            Log.w(TAG, "The app stopped waiting before the picture was done", e);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Process.killProcess(Process.myPid());
    }

    /** MapLibre keeps downloaded tiles in a database, which two processes must not both open. */
    private static final class FilesOfItsOwn extends ContextWrapper {
        private final File files;

        FilesOfItsOwn(final Context base) {
            super(base);
            this.files = new File(base.getCacheDir(), "vulkan-trial");
            if (!this.files.isDirectory() && !this.files.mkdirs()) {
                Log.w(TAG, "Could not create " + this.files);
            }
        }

        @Override
        public Context getApplicationContext() {
            return this;
        }

        @Override
        public File getFilesDir() {
            return this.files;
        }

        @Override
        public File getCacheDir() {
            return this.files;
        }

        @Override
        public SharedPreferences getSharedPreferences(final String name, final int mode) {
            return super.getSharedPreferences(name + "_vulkan_trial", mode);
        }
    }
}
