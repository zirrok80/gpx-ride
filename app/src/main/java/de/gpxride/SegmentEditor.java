package de.gpxride;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import de.gpxride.Segments.Section;
import de.gpxride.Segments.Type;

final class SegmentEditor {
    static List<Section> load(SharedPreferences prefs, String key, Route route) {
        String saved = prefs.getString(key, null);
        if (saved == null) return Segments.suggest(route);
        List<Section> items = new ArrayList<>();
        try {
            var list = new JSONArray(saved);
            for (int i = 0; i < list.length(); i++) {
                var item = list.getJSONArray(i);
                Section s = new Section(Type.valueOf(item.getString(0)), item.getString(1), item.getInt(2), item.getInt(3));
                if (s.error(route, items) == null) items.add(s);
            }
            return List.copyOf(items);
        } catch (JSONException | IllegalArgumentException e) {
            android.util.Log.w("GPXRide", "Invalid segments", e);
            return Segments.suggest(route);
        }
    }

    static String encode(List<Section> items) {
        JSONArray array = new JSONArray();
        for (Section s : items) array.put(new JSONArray().put(s.type().name()).put(s.name()).put(s.start()).put(s.end()));
        return array.toString();
    }

    private final MainActivity context;
    private final Route route;
    private final List<Section> items;
    private final Segments.History history;
    private final Consumer<List<Section>> changed;
    private final int pad;

    SegmentEditor(MainActivity context, Route route, List<Section> items, Segments.History history,
                  Consumer<List<Section>> changed) {
        this.context = context;
        this.route = route;
        this.items = new ArrayList<>(items);
        this.history = history;
        this.changed = changed;
        pad = Math.round(16 * context.getResources().getDisplayMetrics().density);
    }

    private TextView label(String name, int size, int color) {
        TextView v = new TextView(context);
        v.setText(name);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private LinearLayout content(ScrollView scroll) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, pad);
        scroll.addView(box);
        return box;
    }

    void show() {
        show(false);
    }

    void showDetails() {
        show(true);
    }

    private void show(boolean details) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout box = content(scroll);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(details ? "Segmentdetails" : "Segmente").setView(scroll)
            .setPositiveButton("Fertig", null).create();
        if (!details) box.addView(label("Alle Profile teilen diese Segmente. Deine Zeiten bleiben persönlich.", 14, RideColors.INK));
        if (!details && (changed != null || items.isEmpty())) box.addView(label(items.isEmpty() ? "Keine Wertungen auf dieser Strecke." :
            "Zum Bearbeiten eine Wertung antippen.", 14, RideColors.DIM));
        for (Section s : items) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(pad, pad, pad, pad);
            row.setBackgroundColor(RideColors.INSET);
            var params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = pad / 2;
            box.addView(row, params);
            row.addView(label(s.title(), 17, s.type().color));
            row.addView(label(String.format(Locale.GERMANY, "Start %,d m   →   Ziel %,d m\n%,d m", s.start(), s.end(), s.length())
                + (route.hasElevation ? String.format(Locale.GERMANY, "   ·   Ø %+.1f %%", route.gradeBetween(s.start(), s.end())) : ""),
                14, RideColors.INK));
            var best = history.best.get(s);
            if (best != null) row.addView(label("Bestzeit " + Segments.clock(best.duration()) +
                "   ·   Zuletzt " + Segments.clock(history.last.get(s).duration()), 14, RideColors.GHOST));
            if (changed != null) row.setOnClickListener(v -> { dialog.dismiss(); edit(s); });
        }
        if (changed != null) {
            dialog.setButton(AlertDialog.BUTTON_NEGATIVE, "+ Neu", (d, w) -> edit(null));
            dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "Automatik", (d, w) ->
                context.showSheet(new AlertDialog.Builder(context).setTitle("Wertungen neu erzeugen?")
                    .setMessage("Die Vorschläge ersetzen alle Segmente dieser Strecke für alle Profile.")
                    .setNegativeButton("Abbrechen", null)
                    .setPositiveButton("Ersetzen", (a, b) -> changed.accept(Segments.suggest(route))).create()));
        } else if (!details) box.addView(label("Änderungen sind nach Fahrtende möglich.", 14, RideColors.DIM));
        context.showSheet(dialog);
    }

    private EditText input(LinearLayout box, String title, String value, boolean number) {
        box.addView(label(title, 14, RideColors.DIM));
        EditText field = new EditText(context);
        field.setSingleLine();
        field.setInputType(number ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(number ? 10 : 32)});
        field.setText(value);
        box.addView(field);
        return field;
    }

    private void edit(Section original) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout box = content(scroll);
        RadioGroup types = new RadioGroup(context);
        types.setOrientation(LinearLayout.HORIZONTAL);
        for (Type type : Type.values()) {
            RadioButton radio = new RadioButton(context);
            radio.setText(type.label);
            radio.setId(type.ordinal() + 1);
            radio.setTextColor(type.color);
            types.addView(radio);
        }
        types.check(original == null ? 1 : original.type().ordinal() + 1);
        box.addView(types);
        EditText name = input(box, "Name", original == null ? "" : original.name(), false);
        var preview = new ElevationView(context);
        preview.route(route);
        box.addView(preview, new LinearLayout.LayoutParams(-1, pad * 5));
        box.addView(label("Im Profil Start und Ziel antippen oder Meter ab Streckenstart eingeben (bis " + (int) route.length + " m).", 13, RideColors.DIM));
        EditText start = input(box, "Start in Metern", original == null ? "" : "" + original.start(), true);
        EditText end = input(box, "Ziel in Metern", original == null ? "" : "" + original.end(), true);
        preview.setContentDescription("Segmentgrenzen im Höhenprofil wählen");
        preview.setOnTouchListener(new android.view.View.OnTouchListener() {
            boolean selectingEnd;
            float downX;

            @Override public boolean onTouch(android.view.View view, android.view.MotionEvent event) {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) downX = event.getX();
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP && Math.abs(event.getX() - downX) < pad) {
                    float margin = pad / 4f;
                    double part = (event.getX() - margin) / Math.max(1, view.getWidth() - 2 * margin);
                    int meters = (int) Math.min(route.length, Math.max(0, Math.round(route.length * part)));
                    (selectingEnd ? end : start).setText(Integer.toString(meters));
                    if (!selectingEnd) {
                        preview.progress(meters);
                        end.setText("");
                    }
                    selectingEnd = !selectingEnd;
                    view.performClick();
                }
                return true;
            }
        });
        TextView info = label("", 15, RideColors.INK);
        box.addView(info);
        List<Section> others = new ArrayList<>(items);
        others.remove(original);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(original == null ? "Neues Segment" : "Segment bearbeiten")
            .setView(scroll).setPositiveButton("Speichern", null).setNegativeButton("Abbrechen", null).create();
        if (original != null) dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "Löschen", (d, w) ->
            context.showSheet(new AlertDialog.Builder(context).setTitle("„" + original.name() + "“ für alle Profile löschen?")
                .setNegativeButton("Abbrechen", null).setPositiveButton("Löschen", (a, b) -> changed.accept(List.copyOf(others))).create()));
        context.showSheet(dialog);
        var save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable update = () -> {
            save.setEnabled(false);
            preview.segments(List.of());
            Type type = Type.values()[types.getCheckedRadioButtonId() - 1];
            String title = name.getText().toString().trim();
            Section s;
            try {
                s = new Section(type, title.isEmpty() ? type.label : title,
                    Integer.parseInt(start.getText().toString()), Integer.parseInt(end.getText().toString()));
            } catch (NumberFormatException e) {
                info.setText("Start und Ziel eingeben.");
                return;
            }
            String error = s.error(route, others);
            if (error != null) { info.setText(error); return; }
            preview.progress(s.start());
            preview.segments(List.of(s));
            info.setText("Länge " + s.length() + " m" + (route.hasElevation ?
                String.format(Locale.GERMANY, "   ·   Ø %+.1f %%", route.gradeBetween(s.start(), s.end())) : ""));
            save.setEnabled(true);
            save.setOnClickListener(v -> {
                others.add(s);
                others.sort(Comparator.comparingInt(Section::start));
                dialog.dismiss();
                changed.accept(List.copyOf(others));
            });
        };
        var watcher = new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(android.text.Editable s) { update.run(); }
        };
        for (var field : List.of(name, start, end)) field.addTextChangedListener(watcher);
        types.setOnCheckedChangeListener((group, id) -> update.run());
        update.run();
    }
}
