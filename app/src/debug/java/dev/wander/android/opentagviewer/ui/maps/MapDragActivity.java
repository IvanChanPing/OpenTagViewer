// SCRIPTLOOKUP_OK: throwaway screen, same provider calls as AppleWebMapProviderLiveTest read this session
package dev.wander.android.opentagviewer.ui.maps;

import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Arrays;

import dev.wander.android.opentagviewer.R;

/** Throwaway, only on the ci-maps-drag branch: any of the maps with the same line and a pin at each end. */
public class MapDragActivity extends AppCompatActivity {
    @Override
    protected void onCreate(final Bundle state) {
        super.onCreate(state);
        final FrameLayout container = new FrameLayout(this);
        container.setId(View.generateViewId());
        this.setContentView(container);
        final String name = String.valueOf(this.getIntent().getStringExtra("map"));
        final IMapProvider provider = "maplibre".equals(name) ? new MapLibreMapProvider() : MapProviderFactory.create(name);
        provider.initialize(this, container.getId(), map -> {
            map.setMapStyle(IMapProvider.MapStyle.LIGHT);
            map.moveCamera(40.7499, -73.9847, 16f);
            // OpenStreetMap lands elsewhere when the first move also changes the zoom.
            container.postDelayed(() -> map.moveCamera(40.7499, -73.9847, 16f), 1500);
            // As HistoryViewActivity draws a day, and as MapsActivity draws a tag.
            map.addPolyline(line("outline", this.getColor(R.color.maps_line_outline), 22f));
            map.addPolyline(line("primary", this.getColor(R.color.maps_line_primary), 16f));
            map.addMarker(MapMarker.builder().id("start").position(40.7484, -73.9857)
                    .icon(VectorImageGeneratorUtil.makeMarker(this.getResources(), "\uD83D\uDD11", MarkerPalette.fill(this))).build());
            map.addMarker(MapMarker.builder().id("end").position(40.7514, -73.9837)
                    .icon(VectorImageGeneratorUtil.makeMarker(this.getResources(), R.drawable.apple,
                            MarkerPalette.fill(this), MarkerPalette.icon(this))).build());
        });
    }

    private static MapPolyline line(final String id, final int color, final float width) {
        return MapPolyline.builder().id(id).color(color).width(width).points(Arrays.asList(
                new MapPolyline.LatLng(40.7484, -73.9857),
                new MapPolyline.LatLng(40.7494, -73.9837),
                new MapPolyline.LatLng(40.7514, -73.9837))).build();
    }
}
