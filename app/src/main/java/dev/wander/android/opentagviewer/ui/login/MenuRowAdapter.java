package dev.wander.android.opentagviewer.ui.login;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import dev.wander.android.opentagviewer.R;

/**
 * The choices in a {@link FieldDropDown}: a tick on the current one, and a line between them. One
 * that cannot be chosen is greyed out, with the reason under its name.
 */
public class MenuRowAdapter extends BaseAdapter implements Filterable {
    private final FieldDropDown field;

    private static final float GREYED_OUT = 0.38f; // as Material does it

    private final List<String> all;

    /** What to call a choice, for the ones better known by something other than their value. */
    private final Map<String, String> names;

    /** Why a choice cannot be made, for the ones that cannot. */
    private final Map<String, String> missing;

    private List<String> shown;

    /** The list the rows were last built for, which is the only handle on the open menu. */
    private ViewGroup list = null;

    public MenuRowAdapter(@NonNull final FieldDropDown field, @NonNull final List<String> choices,
                          @NonNull final Map<String, String> names) {
        this(field, choices, names, Map.of());
    }

    public MenuRowAdapter(@NonNull final FieldDropDown field, @NonNull final List<String> choices,
                          @NonNull final Map<String, String> names,
                          @NonNull final Map<String, String> missing) {
        this.field = field;
        this.all = new ArrayList<>(choices);
        this.names = new HashMap<>(names);
        this.missing = new HashMap<>(missing);
        this.shown = this.all;
    }

    @Nullable
    ViewGroup getList() {
        return this.list;
    }

    @Override
    public int getCount() {
        return this.shown.size();
    }

    @Override
    public String getItem(final int position) {
        return this.shown.get(position);
    }

    @Override
    public long getItemId(final int position) {
        return position;
    }

    @Override
    public boolean areAllItemsEnabled() {
        return this.missing.isEmpty();
    }

    @Override
    public boolean isEnabled(final int position) {
        return !this.missing.containsKey(this.getItem(position));
    }

    @Override
    public View getView(final int position, final View recycled, final ViewGroup parent) {
        // The field also asks for rows only to measure them, with a parent on the screen itself.
        // Taking that for the menu would clip and animate the whole screen.
        if (parent instanceof AbsListView) {
            this.list = parent;
        }
        final Context context = parent.getContext();
        final View row = recycled != null ? recycled
                : LayoutInflater.from(context).inflate(R.layout.login_menu_row, parent, false);

        final ViewGroup.LayoutParams size = row.getLayoutParams();
        size.height = this.field.getMenuRowHeight();
        row.setLayoutParams(size);

        final String value = this.getItem(position);
        final String name = this.names.get(value);
        final String reason = this.missing.get(value);
        final TextView title = row.findViewById(R.id.menu_row_title);
        title.setText(name == null ? value : name);
        // Only the name is greyed out: the reason has to stay readable.
        title.setAlpha(reason == null ? 1f : GREYED_OUT);
        row.setEnabled(reason == null);

        final String under = reason != null ? reason : name == null ? null : value;
        final TextView detail = row.findViewById(R.id.menu_row_detail);
        detail.setText(under);
        detail.setVisibility(under == null ? View.GONE : View.VISIBLE);

        final boolean selected = value.contentEquals(this.field.getText());
        row.findViewById(R.id.menu_row_tick).setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        row.setSelected(selected);
        row.findViewById(R.id.menu_row_line).setVisibility(position == 0 ? View.GONE : View.VISIBLE);
        return row;
    }

    /**
     * Everything, until somebody types something that is not already one of the choices.
     *
     * <p>The field starts out holding a choice, and matching on that would open a menu with
     * nothing in it but the choice already made.
     */
    static List<String> matching(final List<String> choices, final Map<String, String> names,
                                 final CharSequence typed) {
        final String wanted = typed == null ? "" : typed.toString().trim().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty() || choices.stream().anyMatch(c -> c.equalsIgnoreCase(wanted))) {
            return choices;
        }
        return choices.stream()
                .filter(c -> c.toLowerCase(Locale.ROOT).contains(wanted)
                        || names.getOrDefault(c, "").toLowerCase(Locale.ROOT).contains(wanted))
                .collect(Collectors.toList());
    }

    @Override
    public Filter getFilter() {
        return new Filter() {
            @Override
            protected FilterResults performFiltering(final CharSequence typed) {
                final List<String> matches = matching(all, names, typed);
                final FilterResults results = new FilterResults();
                results.values = matches;
                results.count = matches.size();
                return results;
            }

            @Override
            @SuppressWarnings("unchecked")
            protected void publishResults(final CharSequence typed, final FilterResults results) {
                shown = results.values == null ? all : (List<String>) results.values;
                notifyDataSetChanged();
            }
        };
    }
}
