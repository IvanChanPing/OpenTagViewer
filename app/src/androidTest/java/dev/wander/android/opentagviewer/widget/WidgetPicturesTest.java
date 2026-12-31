package dev.wander.android.opentagviewer.widget;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.SizeF;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Set;

import dev.wander.android.opentagviewer.widget.MapWidgetSettings.MapStyle;

/** CI only, never part of a pull request: the widget over the real map, invented tags in Paris. */
@RunWith(AndroidJUnit4.class)
public class WidgetPicturesTest {
    private static final double[][][] PATHS = {
            {{48.8622, 2.3375}, {48.8612, 2.3402}, {48.8603, 2.3428}, {48.8587, 2.3475}, {48.8566, 2.3530}},
            {{48.8505, 2.3300}, {48.8545, 2.3245}, {48.8553, 2.3205}, {48.8562, 2.3170}, {48.8600, 2.3115}, {48.8620, 2.3065}, {48.8637, 2.3012}},
            {{48.8432, 2.3540}, {48.8444, 2.3508}, {48.8450, 2.3478}, {48.8462, 2.3440}},
            {{48.8690, 2.3245}, {48.8704, 2.3262}, {48.8716, 2.3292}, {48.8733, 2.3345}}};

    private final Context context = getInstrumentation().getTargetContext();
    private final SeededTags tags = new SeededTags();
    private final SomebodySignedIn login = new SomebodySignedIn();

    @Before
    public void seed() {
        this.login.signIn();
        this.tags.remove();
        this.tags.add("Keys|🔑", "Bike|🚲", "Backpack|🎒", "Umbrella|☂️");
        final long now = System.currentTimeMillis();
        for (int tag = 0; tag < PATHS.length; tag++) {
            final double[][] path = PATHS[tag];
            for (int i = 0; i < path.length; i++) {
                this.tags.report(this.tags.ids().get(tag),
                        now - (3 + tag * 7 + (path.length - 1 - i) * 20) * 60_000L, path[i][0], path[i][1]);
            }
        }
    }

    @After
    public void putItBack() {
        this.tags.remove();
        this.login.putItBack();
    }

    @Test
    public void pictures() throws Exception {
        final List<String> ids = this.tags.ids();
        this.answered();
        for (final int[] size : new int[][]{{364, 382}, {364, 170}, {170, 170}, {320, 230}}) {
            for (final boolean night : new boolean[]{false, true}) {
                final String end = size[0] + "x" + size[1] + (night ? "-dark" : "-light");
                this.picture(MapStyle.SYSTEM, Set.copyOf(ids), size, night, "all-" + end);
                this.picture(MapStyle.SYSTEM, Set.of(ids.get(1)), size, night, "one-" + end);
            }
            this.picture(MapStyle.MUTED, Set.copyOf(ids), size, false, "all-muted-" + size[0] + "x" + size[1]);
            this.picture(MapStyle.GREY, Set.of(ids.get(1)), size, false, "one-grey-" + size[0] + "x" + size[1]);
        }
    }

    private void answered() {
        new MapWidgetStore(this.context).answeredAbout(this.tags.ids(), System.currentTimeMillis());
    }

    private void picture(final MapStyle style, final Set<String> shown, final int[] dp,
                         final boolean night, final String name) throws Exception {
        final SizeF size = new SizeF(dp[0], dp[1]);
        final MapWidgetDrawing drawing = new MapWidgetDrawing(this.context, 1,
                MapWidgetSettings.builder().mapStyle(style).onlyTags(shown).build());
        drawing.bringInTheMap(List.of(size), Tiles.Use.COMPLETE, () -> false);
        final MapWidgetDrawing.Drawn drawn = drawing.draw(List.of(size), 0L, 1);
        final Bitmap[] out = {null};
        getInstrumentation().runOnMainSync(() -> {
            final Configuration configuration = new Configuration(this.context.getResources().getConfiguration());
            configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                    | (night ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
            final Context home = this.context.createConfigurationContext(configuration);
            home.setTheme(android.R.style.Theme_DeviceDefault);
            final FrameLayout cell = new FrameLayout(home);
            final View widget = drawn.getViews().apply(home, cell);
            cell.addView(widget);
            final float density = home.getResources().getDisplayMetrics().density;
            cell.measure(View.MeasureSpec.makeMeasureSpec(Math.round(dp[0] * density), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(Math.round(dp[1] * density), View.MeasureSpec.EXACTLY));
            cell.layout(0, 0, cell.getMeasuredWidth(), cell.getMeasuredHeight());
            out[0] = Bitmap.createBitmap(cell.getWidth(), cell.getHeight(), Bitmap.Config.ARGB_8888);
            // A canvas in memory skips the rounding a screen does, so it is done here with the widget's own.
            // Its background has no corners until it is drawn for the first time.
            cell.draw(new Canvas(out[0]));
            out[0].eraseColor(0);
            final android.graphics.Outline outline = new android.graphics.Outline();
            widget.getOutlineProvider().getOutline(widget, outline);
            final Canvas canvas = new Canvas(out[0]);
            if (widget.getClipToOutline()) {
                final android.graphics.Path shape = new android.graphics.Path();
                shape.addRoundRect(0, 0, cell.getWidth(), cell.getHeight(), outline.getRadius(), outline.getRadius(), android.graphics.Path.Direction.CW);
                canvas.clipPath(shape);
            }
            android.util.Log.i("WidgetPictures", "corner dp " + outline.getRadius() / density + " cut " + widget.getClipToOutline());
            cell.draw(canvas);
        });
        final String dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir");
        try (FileOutputStream file = new FileOutputStream(new File(dir, "widget-" + name + ".png"))) {
            out[0].compress(Bitmap.CompressFormat.PNG, 100, file);
        }
    }
}
