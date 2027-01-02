package dev.wander.android.opentagviewer.ui.maps;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import dev.wander.android.opentagviewer.R;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The pin of a tag, in the look of the map it stands on.
 *
 * <p>All sizes are in units of {@link #SIZE} dp, measured from the tag's position: x to the right, y
 * downwards. The middle of the head is as far from the top of the picture as from its sides.
 */
@Getter
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class TagPin {

    public enum Look {
        /** A plain disc with a small tail, and a dot on the position itself, as in Find My. */
        IOS,
        /** A coloured disc in a wide white ring that runs to a rounded point, as Google marks places. */
        GOOGLE
    }

    /** Makes the head 60 dp wide or a little more, where a map's own places are about 24. */
    private static final float SIZE = 1.5f;

    private static final Map<String, TagPin> CACHE = new HashMap<>();

    /** From the middle of the head to the top and the sides: the head, and room for its shadow. */
    private static final float HALF_WIDTH = 27;
    /** Room under the position, for the dot and the shadow. */
    private static final float BELOW = 8;

    private static final float IOS_HEAD = 21;
    private static final float IOS_HEAD_Y = -31;
    private static final float IOS_DOT = 2.9f;

    private static final float GOOGLE_HEAD = 20;
    private static final float GOOGLE_HEAD_Y = -25.6f;
    private static final float GOOGLE_POINT = 5.5f;
    private static final float GOOGLE_DISC = 16.5f;
    private static final float OUTLINE = 1.1f;
    private static final int OUTLINE_STEPS = 16;

    /** For an emoji with next to no colour of its own, such as a ghost, and for the Apple logo. */
    @ColorInt private static final int GREY = 0xFF78828C;
    private static final float HARDLY_ANY_COLOUR = 0.08f;

    private final Bitmap picture;
    /** How far down the picture the tag's position is: 0 is the top edge, 1 the bottom edge. */
    private final float anchorY;

    /** @param emoji the tag's emoji, or null for the Apple logo. */
    public static TagPin of(@NonNull final Context context, @Nullable final String emoji,
                            @NonNull final Look look) {
        final int fill = MarkerPalette.fill(context);
        final int icon = MarkerPalette.icon(context);
        final float density = context.getResources().getDisplayMetrics().density;

        return CACHE.computeIfAbsent(emoji + "/" + look + "/" + fill + "/" + icon + "/" + density,
                key -> new Painter(context, look, fill, icon, density * SIZE).paint(emoji));
    }

    private static final class Painter {
        private final Context context;
        private final Look look;
        @ColorInt private final int fill;
        @ColorInt private final int icon;
        private final float unit;
        private final float headY;
        private final Bitmap picture;
        private final Canvas canvas;

        Painter(final Context context, final Look look, final int fill, final int icon,
                final float unit) {
            this.context = context;
            this.look = look;
            this.fill = fill;
            this.icon = icon;
            this.unit = unit;
            this.headY = look == Look.IOS ? IOS_HEAD_Y : GOOGLE_HEAD_Y;
            this.picture = Bitmap.createBitmap(Math.round(2 * HALF_WIDTH * unit),
                    Math.round((HALF_WIDTH - this.headY + BELOW) * unit), Bitmap.Config.ARGB_8888);
            this.canvas = new Canvas(this.picture);
            this.canvas.translate(this.picture.getWidth() / 2f, this.positionY());
        }

        private float positionY() {
            return (HALF_WIDTH - this.headY) * this.unit;
        }

        TagPin paint(@Nullable final String emoji) {
            if (this.look == Look.IOS) {
                this.drawWithShadow(iosHead(), this.headY, this.fill, 4, 1.6f, 0x52000000);
                // After the head, whose shadow would fall on it.
                final Path dot = new Path();
                dot.addCircle(0, 0, IOS_DOT, Path.Direction.CW);
                this.drawWithShadow(dot, 0, Color.WHITE, 2, 0.5f, 0x80000000);
            } else {
                this.drawWithShadow(googleHead(), this.headY, Color.WHITE, 3.2f, 1.2f, 0x5C000000);
            }

            if (emoji == null) {
                this.drawLogo();
            } else {
                this.drawEmoji(emoji);
            }
            return new TagPin(this.picture, this.positionY() / this.picture.getHeight());
        }

        private void drawWithShadow(final Path shape, final float y, @ColorInt final int color,
                                    final float blur, final float drop, @ColorInt final int shadow) {
            final Matrix toPixels = new Matrix();
            toPixels.setTranslate(0, y);
            toPixels.postScale(this.unit, this.unit);
            shape.transform(toPixels);

            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(color);
            paint.setShadowLayer(blur * this.unit, 0, drop * this.unit, shadow);
            this.canvas.drawPath(shape, paint);
        }

        private void drawDisc(@ColorInt final int color) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(color);
            this.canvas.drawCircle(
                    0, this.headY * this.unit, GOOGLE_DISC * this.unit, paint);
        }

        private void drawLogo() {
            final boolean google = this.look == Look.GOOGLE;
            if (google) {
                this.drawDisc(GREY);
            }
            final Drawable logo = Objects.requireNonNull(
                    AppCompatResources.getDrawable(this.context, R.drawable.apple)).mutate();
            final int half = Math.round((google ? 8.5f : 10.5f) * this.unit);
            final int middle = Math.round(this.headY * this.unit);
            logo.setBounds(-half, middle - half, half, middle + half);
            logo.setTint(google ? Color.WHITE : this.icon);
            logo.draw(this.canvas);
        }

        private void drawEmoji(final String emoji) {
            final boolean google = this.look == Look.GOOGLE;
            final Emoji drawn = Emoji.draw(emoji, (google ? 19 : 22.5f) * this.unit);
            final float x = -drawn.middleX;
            final float y = this.headY * this.unit - drawn.middleY;

            if (google) {
                this.drawDisc(drawn.color);
                // The disc has the emoji's own colour, so the emoji needs an edge to stand out.
                final Paint edge = new Paint(Paint.FILTER_BITMAP_FLAG);
                edge.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
                for (int step = 0; step < OUTLINE_STEPS; step++) {
                    final double angle = 2 * Math.PI * step / OUTLINE_STEPS;
                    this.canvas.drawBitmap(drawn.picture,
                            x + (float) Math.cos(angle) * OUTLINE * this.unit,
                            y + (float) Math.sin(angle) * OUTLINE * this.unit, edge);
                }
            }
            this.canvas.drawBitmap(drawn.picture, x, y, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
    }

    /** Around the middle of the head. */
    private static Path iosHead() {
        final float open = 23.2f;
        final float edgeX = IOS_HEAD * (float) Math.sin(Math.toRadians(open));
        final Path path = new Path();
        path.arcTo(around(0, IOS_HEAD), 90 + open, 360 - 2 * open, true);
        path.cubicTo(edgeX * 0.52f, 21.4f, 1.65f, 21.4f, 1.1f, 25.1f);
        path.quadTo(0.8f, 26.2f, 0, 26.2f);
        path.quadTo(-0.8f, 26.2f, -1.1f, 25.1f);
        path.cubicTo(-1.65f, 21.4f, -edgeX * 0.52f, 21.4f, -edgeX,
                IOS_HEAD * (float) Math.cos(Math.toRadians(open)));
        path.close();
        return path;
    }

    /** Around the middle of the head: a large and a small circle, and the lines touching both. */
    private static Path googleHead() {
        final float pointY = -GOOGLE_HEAD_Y - GOOGLE_POINT;
        final float touch = (float) Math.toDegrees(Math.acos((GOOGLE_HEAD - GOOGLE_POINT) / pointY));
        final Path path = new Path();
        path.arcTo(around(0, GOOGLE_HEAD), 90 + touch, 360 - 2 * touch, true);
        path.arcTo(around(pointY, GOOGLE_POINT), 90 - touch, 2 * touch);
        path.close();
        return path;
    }

    private static RectF around(final float y, final float radius) {
        return new RectF(-radius, y - radius, radius, y + radius);
    }

    /** An emoji, where its visible part is in the picture, and the colour it mostly has. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Emoji {
        private final Bitmap picture;
        private final float middleX;
        private final float middleY;
        @ColorInt private final int color;

        static Emoji draw(final String emoji, final float size) {
            final int side = Math.round(2 * size);
            final Bitmap picture = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(size);
            paint.setTextAlign(Paint.Align.CENTER);
            new Canvas(picture).drawText(emoji, side / 2f, side * 0.68f, paint);

            final int[] pixels = new int[side * side];
            picture.getPixels(pixels, 0, side, 0, 0, side, side);

            int left = side;
            int top = side;
            int right = 0;
            int bottom = 0;
            double visible = 0;
            double weights = 0;
            double red = 0;
            double green = 0;
            double blue = 0;
            for (int i = 0; i < pixels.length; i++) {
                final int pixel = pixels[i];
                final double alpha = Color.alpha(pixel) / 255d;
                if (alpha < 0.1) {
                    continue;
                }
                left = Math.min(left, i % side);
                right = Math.max(right, i % side + 1);
                top = Math.min(top, i / side);
                bottom = Math.max(bottom, i / side + 1);

                // By how colourful it is, or the grey wheels of a bike outweigh its frame.
                final int r = Color.red(pixel);
                final int g = Color.green(pixel);
                final int b = Color.blue(pixel);
                final double weight = alpha
                        * (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b))) / 255d;
                visible += alpha;
                weights += weight;
                red += r * weight;
                green += g * weight;
                blue += b * weight;
            }

            final int color = weights <= visible * HARDLY_ANY_COLOUR ? GREY : Color.rgb(
                    (int) Math.round(red / weights),
                    (int) Math.round(green / weights),
                    (int) Math.round(blue / weights));
            return right == 0
                    ? new Emoji(picture, side / 2f, side / 2f, color)
                    : new Emoji(picture, (left + right) / 2f, (top + bottom) / 2f, color);
        }
    }
}
