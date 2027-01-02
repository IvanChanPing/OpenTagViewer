package dev.wander.android.opentagviewer.ui.maps;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.hardware.HardwareBuffer;
import android.media.ImageReader;
import android.os.Build;
import android.util.Log;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.RequiresApi;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import dev.wander.android.opentagviewer.R;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.NonNull;

/**
 * Primary reference: https://developer.android.com/guide/topics/renderscript/migrate#intrinsics
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class VectorImageGeneratorUtil {
    private static final String TAG = VectorImageGeneratorUtil.class.getSimpleName();

    private static final Map<String, Bitmap> BITMAP_CACHE = new HashMap<>();

    @ColorInt private static final int COLOR_BLACK = 0xFF000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_100 = 0xD1000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_200 = 0xB3000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_300 = 0xA8000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_400 = 0x87000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_500 = 0x6E000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_600 = 0x4A000000;
    @ColorInt private static final int COLOR_BLACK_ALPHA_700 = 0x29000000;

    private static final float BLUR_RADIUS = 10.0f;

    public static Bitmap vectorToBitmap(@NonNull Resources resources, @DrawableRes int id) {
        Drawable vectorDrawable = Objects.requireNonNull(// TINTED_AFTERWARDS: setTint below replaces every fill, so no theme is needed here.
        ResourcesCompat.getDrawable(resources, id, null));
        Bitmap bitmap = Bitmap.createBitmap(vectorDrawable.getIntrinsicWidth(), vectorDrawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        vectorDrawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        vectorDrawable.draw(canvas);
        return bitmap;
    }

    /** A pin with nothing in it (cached) */
    public static Bitmap makeBlankMarker(@NonNull Resources resources, @ColorInt int markerColor) {
        final String key = String.valueOf(markerColor);
        if (BITMAP_CACHE.containsKey(key)) {
            return BITMAP_CACHE.get(key);
        }

        Drawable markerDrawable = Objects.requireNonNull(// TINTED_AFTERWARDS: setTint below replaces every fill, so no theme is needed here.
        ResourcesCompat.getDrawable(resources, R.drawable.location_on_56px, null));

        Bitmap bitmap = drawBackgroundForMarker(markerDrawable);
        drawMarker(new Canvas(bitmap), markerDrawable, markerColor);

        BITMAP_CACHE.put(key, bitmap);
        return bitmap;
    }

    private static void drawMarker(Canvas canvas, Drawable markerDrawable, @ColorInt int markerColor) {
        // draws the marker itself (in color), on top of the shadow
        markerDrawable.setBounds(1, 1, canvas.getWidth()-1, canvas.getHeight()-1);
        DrawableCompat.setTint(markerDrawable, markerColor);
        markerDrawable.draw(canvas);
    }

    private static Bitmap drawBackgroundForMarker(Drawable markerDrawable) {
        // no shadow when android version too low :(
        // (I am too lazy to try and implement it for these lower versions.
        // I think a viable way to make it work would be to use:
        // https://developer.android.com/guide/topics/renderscript/compute
        // however this was explicitly deprecated for Android 12 and up
        // so meh. No blur shadow, just an outline for older versions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return drawShadow(markerDrawable);
            } catch (final RuntimeException cannotBlur) {
                // **A missing shadow is not worth a missing pin.** The blur goes through
                // HardwareRenderer and an ImageReader, which needs a working GPU render path -
                // and where there is not one, acquireNextImage returns null and this used to
                // throw all the way out of showBeaconOnMap. The tag then simply did not appear
                // on the map, with an exception in the log about an image, which is a long way
                // from "this device cannot blur".
                //
                // Found on the headless emulator the instrumented tests run on, which has no
                // GPU. That is not a real user's phone - but "the device cannot do the fancy
                // version" is exactly the case the older-Android branch below already handles,
                // and losing the drop shadow is a far better outcome than losing the marker.
                Log.w(TAG, "Could not render the marker's blurred shadow on this device;"
                        + " drawing a plain outline instead", cannotBlur);
            }
        }

        return fromOutline(markerDrawable);
    }

    /**
     * Main reference for this here: https://developer.android.com/guide/topics/renderscript/migrate#image_blur_on_android_12_rendered_into_a_bitmap
     */
    @RequiresApi(api = Build.VERSION_CODES.S)
    private static Bitmap drawShadow(Drawable markerDrawable) {
        Bitmap bitmap = Bitmap.createBitmap(markerDrawable.getIntrinsicWidth(), markerDrawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas1 = new Canvas(bitmap);

        markerDrawable.setBounds(0, 0, canvas1.getWidth(), canvas1.getHeight());
        DrawableCompat.setTint(markerDrawable, COLOR_BLACK_ALPHA_600);
        markerDrawable.draw(canvas1);

        var imageReader = ImageReader.newInstance(bitmap.getWidth(), bitmap.getHeight(), PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
        var renderNode = new RenderNode("BlurEffect");
        var hardwareRenderer = new HardwareRenderer();

        hardwareRenderer.setSurface(imageReader.getSurface());
        hardwareRenderer.setContentRoot(renderNode);
        renderNode.setPosition(0, 0, imageReader.getWidth(), imageReader.getHeight());
        var blurRenderEffect = RenderEffect.createBlurEffect(BLUR_RADIUS, BLUR_RADIUS, Shader.TileMode.MIRROR);
        renderNode.setRenderEffect(blurRenderEffect);


        var renderCanvas = renderNode.beginRecording();
        renderCanvas.drawBitmap(bitmap, 0.0f, 0.0f, null);
        renderNode.endRecording();
        hardwareRenderer.createRenderRequest()
                .setWaitForPresent(true)
                .syncAndDraw();

        var image = Optional.ofNullable(imageReader.acquireNextImage()).orElseThrow(() -> new RuntimeException("No Image"));
        var hardwareBuffer = Optional.ofNullable(image.getHardwareBuffer()).orElseThrow(() -> new RuntimeException("No HardwareBuffer"));
        var blurredBitmap = Optional.ofNullable(Bitmap.wrapHardwareBuffer(hardwareBuffer, null)).orElseThrow(() -> new RuntimeException("Create Bitmap failed"));

        // 立即创建可变的 ARGB_8888 副本，避免 Hardware Bitmap 在跨线程使用时出现 BufferQueue 问题
        Bitmap softwareBitmap = blurredBitmap.copy(Bitmap.Config.ARGB_8888, true);
        
        // 清理 Hardware 资源
        hardwareBuffer.close();
        image.close();
        imageReader.close();
        renderNode.discardDisplayList();
        hardwareRenderer.destroy();

        return softwareBitmap;
    }

    /**
     * This will just draw an outline
     */
    private static Bitmap fromOutline(Drawable markerDrawable) {
        Bitmap bitmap = Bitmap.createBitmap(markerDrawable.getIntrinsicWidth(), markerDrawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        markerDrawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        DrawableCompat.setTint(markerDrawable, COLOR_BLACK_ALPHA_600);
        markerDrawable.draw(canvas);
        return bitmap;
    }
}
