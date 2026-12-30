package dev.wander.android.opentagviewer.ui.maps;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.VisibleForTesting;

import java.util.function.Consumer;

/**
 * Starts {@link VulkanTrialService} and reports what became of it. Everything here happens on the
 * main thread, and nothing waits.
 *
 * <p>No answer in time is not reported at all, so the next launch asks again.
 */
final class VulkanTrialRun implements ServiceConnection {
    private static final String TAG = VulkanTrialRun.class.getSimpleName();

    /** Starting a process, and writing the report when it crashes, take seconds on an old phone. */
    private static final long TIMEOUT_MS = 30_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final int request;
    private final Consumer<Boolean> onResult;
    private boolean over = false;

    private VulkanTrialRun(final Context context, final int request, final Consumer<Boolean> onResult) {
        this.context = context.getApplicationContext();
        this.request = request;
        this.onResult = onResult;
    }

    static void start(final Context context, final Consumer<Boolean> onResult) {
        start(context, VulkanTrialService.DRAW, onResult);
    }

    @VisibleForTesting
    static void start(final Context context, final int request, final Consumer<Boolean> onResult) {
        final VulkanTrialRun run = new VulkanTrialRun(context, request, onResult);
        if (!run.context.bindService(new Intent(run.context, VulkanTrialService.class), run,
                Context.BIND_AUTO_CREATE)) {
            Log.w(TAG, "Could not start the process to try Vulkan in");
            run.end(null);
            return;
        }
        run.main.postDelayed(() -> run.end(null), TIMEOUT_MS);
    }

    @Override
    public void onServiceConnected(final ComponentName name, final IBinder binder) {
        final Message message = Message.obtain(null, this.request);
        message.replyTo = new Messenger(new Handler(Looper.getMainLooper(), answer -> {
            this.end(answer.what == VulkanTrialService.DREW);
            return true;
        }));
        try {
            new Messenger(binder).send(message);
        } catch (final RemoteException e) {
            this.end(false);
        }
    }

    /** Only ever because the process died: this service never stops itself. */
    @Override
    public void onServiceDisconnected(final ComponentName name) {
        this.end(false);
    }

    @Override
    public void onBindingDied(final ComponentName name) {
        this.end(false);
    }

    /** The first outcome counts. Letting go ends the other process, and that is not a crash. */
    private void end(final Boolean works) {
        if (this.over) {
            return;
        }
        this.over = true;
        this.main.removeCallbacksAndMessages(null);
        this.context.unbindService(this);
        if (works == null) {
            Log.w(TAG, "No answer about Vulkan; asking again at the next launch");
            return;
        }
        Log.i(TAG, works ? "Vulkan works here; the map uses it from the next launch"
                : "Vulkan does not work here; the map stays with OpenGL");
        this.onResult.accept(works);
    }
}
