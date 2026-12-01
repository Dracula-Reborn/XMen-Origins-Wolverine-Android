package com.x360android.port;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;

public final class ControlsEditorHelper {
    public interface OnEditorDoneListener {
        void onEditorClosed(boolean saved);
    }

    private static class Preset {
        final String label;
        final String sub;
        final int mask;
        final boolean trigL;
        final boolean trigR;
        final boolean isPill;
        final int color;
        final String icon;

        Preset(String label, String sub, int mask, boolean trigL, boolean trigR,
               boolean isPill, int color, String icon) {
            this.label = label;
            this.sub = sub;
            this.mask = mask;
            this.trigL = trigL;
            this.trigR = trigR;
            this.isPill = isPill;
            this.color = color;
            this.icon = icon;
        }
    }

    private static final Preset[] PRESETS = {
            new Preset("L3", "Feral Sense / L-Stick Click", TouchControllerView.L3, false, false, false, WolverineTheme.AMBER_CLAW, WolverineIcons.ICON_FERAL_EYE),
            new Preset("R3", "Lock / R-Stick Click", TouchControllerView.R3, false, false, false, WolverineTheme.AMBER_CLAW, WolverineIcons.ICON_TARGET),
            new Preset("LB+X", "Claw Spin", TouchControllerView.LB | TouchControllerView.X, false, false, true, Color.parseColor("#38BDF8"), WolverineIcons.ICON_CYCLONE),
            new Preset("LB+Y", "Claw Drill", TouchControllerView.LB | TouchControllerView.Y, false, false, true, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_CLAW_CROSS),
            new Preset("LB+B", "Claw Cyclone", TouchControllerView.LB | TouchControllerView.B, false, false, true, WolverineTheme.AMBER_CLAW, WolverineIcons.ICON_CYCLONE),
            new Preset("LB+A", "Berserker", TouchControllerView.LB | TouchControllerView.A, false, false, true, Color.parseColor("#EAB308"), WolverineIcons.ICON_SKULL),
            new Preset("LT+RB", "Lunge Attack", TouchControllerView.RB, true, false, true, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_LUNGE),
            new Preset("RT+A", "Quick Evade", TouchControllerView.A, false, true, true, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_DASH),
            new Preset("A", "Extra A Button", TouchControllerView.A, false, false, false, Color.parseColor("#EAB308"), WolverineIcons.ICON_JUMP),
            new Preset("B", "Extra B Button", TouchControllerView.B, false, false, false, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_GRAB),
            new Preset("X", "Extra X Button", TouchControllerView.X, false, false, false, Color.parseColor("#38BDF8"), WolverineIcons.ICON_CLAW_SLASH),
            new Preset("Y", "Extra Y Button", TouchControllerView.Y, false, false, false, WolverineTheme.AMBER_CLAW, WolverineIcons.ICON_CLAW_CROSS),
            new Preset("LB", "Extra LB Button", TouchControllerView.LB, false, false, true, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_RAGE),
            new Preset("RB", "Extra RB Button", TouchControllerView.RB, false, false, true, WolverineTheme.ADAMANTIUM, WolverineIcons.ICON_LUNGE),
            new Preset("LT", "Extra LT Trigger", 0, true, false, true, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_TARGET),
            new Preset("RT", "Extra RT Trigger", 0, false, true, true, WolverineTheme.CRIMSON_BRIGHT, WolverineIcons.ICON_SHIELD),
    };

    private static final int[] COLOR_SWATCHES = {
            WolverineTheme.AMBER_CLAW,
            WolverineTheme.CRIMSON_BRIGHT,
            Color.parseColor("#38BDF8"),
            Color.parseColor("#EAB308"),
            WolverineTheme.ADAMANTIUM,
            WolverineTheme.EMERALD_READY
    };
    private static final String[] COLOR_NAMES = {"Amber", "Crimson", "Steel Blue", "Gold", "Silver", "Green"};

    private static class IconTileView extends View {
        final String iconId;
        final int accentColor;
        boolean selected;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconTileView(Context ctx, String iconId, int accentColor, boolean selected) {
            super(ctx);
            this.iconId = iconId;
            this.accentColor = accentColor;
            this.selected = selected;
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(widthMeasureSpec);
            int size = MeasureSpec.getSize(widthMeasureSpec);
            int w = (mode == MeasureSpec.UNSPECIFIED || size <= 0)
                    ? WolverineTheme.dp(getContext(), 64)
                    : size;
            int h = WolverineTheme.dp(getContext(), 58);
            setMeasuredDimension(resolveSize(w, widthMeasureSpec), h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selected ? Color.parseColor("#3B1016") : Color.parseColor("#161B26"));
            canvas.drawRoundRect(2f, 2f, w - 2f, h - 2f, 12f, 12f, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(selected ? 3f : 1.5f);
            paint.setColor(selected ? WolverineTheme.AMBER_CLAW : WolverineTheme.STEEL_BORDER);
            canvas.drawRoundRect(2f, 2f, w - 2f, h - 2f, 12f, 12f, paint);

            float cy = h * 0.40f;
            float ir = Math.min(w, h) * 0.27f;
            if (!WolverineIcons.ICON_NONE.equals(iconId)) {
                WolverineIcons.drawIcon(canvas, iconId, w * 0.5f, cy, ir,
                        WolverineTheme.TEXT_PRIMARY, accentColor, 245, selected);
            } else {
                txt.setTextSize(WolverineTheme.dpf(getContext(), 11f));
                txt.setColor(WolverineTheme.TEXT_MUTED);
                canvas.drawText("ABC", w * 0.5f, cy + txt.getTextSize() * 0.35f, txt);
            }

            txt.setTextSize(WolverineTheme.dpf(getContext(), 9.5f));
            txt.setColor(selected ? WolverineTheme.AMBER_CLAW : WolverineTheme.ADAMANTIUM_DIM);
            canvas.drawText(WolverineIcons.getDisplayName(iconId), w * 0.5f, h * 0.87f, txt);
        }
    }

    private final Context ctx;
    private final TouchControllerView controller;
    private final File layoutFile;
    private final OnEditorDoneListener doneListener;

    private final HorizontalScrollView toolbarScroll;
    private final LinearLayout toolbar;
    private final TextView selLabel;
    private final Button editBtn;
    private final Button actionBtn;

    public ControlsEditorHelper(Context ctx, TouchControllerView controller,
                                File layoutFile, OnEditorDoneListener doneListener) {
        this.ctx = ctx;
        this.controller = controller;
        this.layoutFile = layoutFile;
        this.doneListener = doneListener;

        toolbarScroll = new HorizontalScrollView(ctx);
        toolbarScroll.setHorizontalScrollBarEnabled(false);
        toolbarScroll.setVisibility(View.GONE);

        toolbar = new LinearLayout(ctx);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(WolverineTheme.dp(ctx, 10), WolverineTheme.dp(ctx, 6),
                WolverineTheme.dp(ctx, 10), WolverineTheme.dp(ctx, 6));
        toolbar.setBackground(WolverineTheme.makeCardDrawable(
                ctx, Color.argb(235, 22, 27, 38), Color.argb(235, 11, 14, 21),
                WolverineTheme.CRIMSON, 14f));
        toolbarScroll.addView(toolbar);

        selLabel = new TextView(ctx);
        selLabel.setTextColor(WolverineTheme.AMBER_CLAW);
        selLabel.setTextSize(11f);
        selLabel.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        selLabel.setPadding(WolverineTheme.dp(ctx, 4), 0, WolverineTheme.dp(ctx, 8), 0);
        toolbar.addView(selLabel);

        Button addBtn = makeBarBtn("+ ADD BTN", Color.parseColor("#1D4ED8"), WolverineTheme.ADAMANTIUM);
        addBtn.setOnClickListener(v -> showAddButtonDialog());
        toolbar.addView(addBtn);

        editBtn = makeBarBtn("EDIT", Color.parseColor("#92400E"), WolverineTheme.AMBER_CLAW);
        editBtn.setOnClickListener(v -> {
            TouchControllerView.Control sel = controller.getSelectedControl();
            if (sel != null) showEditControlDialog(sel);
        });
        toolbar.addView(editBtn);

        Button smallerBtn = makeBarBtn("-", WolverineTheme.SURFACE_ELEVATED, WolverineTheme.STEEL_BORDER);
        smallerBtn.setOnClickListener(v -> controller.adjustSelectedScale(-0.10f));
        toolbar.addView(smallerBtn);

        Button biggerBtn = makeBarBtn("+", WolverineTheme.SURFACE_ELEVATED, WolverineTheme.STEEL_BORDER);
        biggerBtn.setOnClickListener(v -> controller.adjustSelectedScale(0.10f));
        toolbar.addView(biggerBtn);

        actionBtn = makeBarBtn("HIDE", WolverineTheme.SURFACE_ELEVATED, WolverineTheme.STEEL_BORDER);
        actionBtn.setOnClickListener(v -> {
            TouchControllerView.Control sel = controller.getSelectedControl();
            if (sel == null) return;
            if (sel.builtIn) {
                controller.toggleSelectedVisibility();
            } else {
                controller.removeSelectedExtraButton();
            }
            updateSelection(controller.getSelectedControl());
        });
        toolbar.addView(actionBtn);

        Button resetBtn = makeBarBtn("RESET", WolverineTheme.SURFACE_ELEVATED, WolverineTheme.CRIMSON_DARK);
        resetBtn.setOnClickListener(v -> new AlertDialog.Builder(ctx)
                .setTitle("Reset Controls Layout")
                .setMessage("Restore default Wolverine controls and remove custom extra buttons?")
                .setPositiveButton("Reset", (d, w) -> controller.resetToDefaults())
                .setNegativeButton("Cancel", null)
                .show());
        toolbar.addView(resetBtn);

        Button doneBtn = makeBarBtn("SAVE & DONE", WolverineTheme.CRIMSON, WolverineTheme.ADAMANTIUM);
        doneBtn.setOnClickListener(v -> closeEditor(true));
        toolbar.addView(doneBtn);

        controller.setEditListener(new TouchControllerView.EditListener() {
            @Override
            public void onSelectionChanged(TouchControllerView.Control selected) {
                updateSelection(selected);
            }

            @Override
            public void onLayoutModified() {
                if (layoutFile != null) {
                    controller.saveLayout(layoutFile);
                }
                updateSelection(controller.getSelectedControl());
            }
        });
    }

    public View getToolbarView() {
        return toolbarScroll;
    }

    public void openEditor() {
        controller.setEditMode(true);
        toolbarScroll.setVisibility(View.VISIBLE);
        updateSelection(controller.getSelectedControl());
    }

    public void closeEditor(boolean save) {
        if (save && layoutFile != null) {
            controller.saveLayout(layoutFile);
        }
        controller.setEditMode(false);
        toolbarScroll.setVisibility(View.GONE);
        if (doneListener != null) {
            doneListener.onEditorClosed(save);
        }
    }

    private void updateSelection(TouchControllerView.Control sel) {
        if (sel == null) {
            selLabel.setText("TAP ANY CONTROL");
            actionBtn.setEnabled(false);
            editBtn.setEnabled(false);
            return;
        }
        actionBtn.setEnabled(true);
        editBtn.setEnabled(sel.kind == TouchControllerView.KIND_BTN && !sel.id.startsWith("dpad_"));
        selLabel.setText(String.format("%s %.0f%%", sel.label, sel.scale * 100f));
        if (sel.builtIn) {
            actionBtn.setText(sel.visible ? "HIDE" : "SHOW");
            actionBtn.setBackground(WolverineTheme.makePillDrawable(
                    ctx, WolverineTheme.SURFACE_ELEVATED, WolverineTheme.STEEL_BORDER));
        } else {
            actionBtn.setText("DELETE");
            actionBtn.setBackground(WolverineTheme.makePillDrawable(
                    ctx, WolverineTheme.CRIMSON_DARK, WolverineTheme.CRIMSON_BRIGHT));
        }
    }

    private Button makeBarBtn(String text, int bg, int border) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(10.5f);
        b.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        b.setTextColor(WolverineTheme.TEXT_PRIMARY);
        b.setAllCaps(true);
        b.setMinimumHeight(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        b.setPadding(WolverineTheme.dp(ctx, 10), WolverineTheme.dp(ctx, 6),
                WolverineTheme.dp(ctx, 10), WolverineTheme.dp(ctx, 6));
        b.setBackground(WolverineTheme.makePillDrawable(ctx, bg, border));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = WolverineTheme.dp(ctx, 5);
        b.setLayoutParams(lp);
        return b;
    }

    private View buildIconPickerGrid(String initialIcon, int accentColor, final String[] selectedHolder) {
        selectedHolder[0] = initialIcon;
        LinearLayout rowsContainer = new LinearLayout(ctx);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);

        final int cols = 5;
        final IconTileView[] tiles = new IconTileView[WolverineIcons.ALL_ICONS.length];
        LinearLayout currentRow = null;
        int tileH = WolverineTheme.dp(ctx, 58);
        int gap = WolverineTheme.dp(ctx, 4);

        for (int i = 0; i < WolverineIcons.ALL_ICONS.length; i++) {
            if (i % cols == 0) {
                currentRow = new LinearLayout(ctx);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = gap;
                currentRow.setLayoutParams(rlp);
                rowsContainer.addView(currentRow);
            }
            String ic = WolverineIcons.ALL_ICONS[i];
            IconTileView tile = new IconTileView(ctx, ic, accentColor, ic.equals(initialIcon));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, tileH, 1f);
            if (i % cols > 0) tlp.leftMargin = gap;
            tile.setLayoutParams(tlp);
            tiles[i] = tile;
            tile.setOnClickListener(v -> {
                selectedHolder[0] = tile.iconId;
                for (IconTileView other : tiles) {
                    other.selected = (other == tile);
                    other.invalidate();
                }
            });
            currentRow.addView(tile);
        }
        return rowsContainer;
    }

    public void showEditControlDialog(final TouchControllerView.Control ctrl) {
        if (ctrl == null) return;
        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(WolverineTheme.SURFACE_DARK);

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(WolverineTheme.dp(ctx, 16), WolverineTheme.dp(ctx, 14),
                WolverineTheme.dp(ctx, 16), WolverineTheme.dp(ctx, 14));
        scroll.addView(container);

        TextView header = new TextView(ctx);
        header.setText("EDIT BUTTON: " + ctrl.label);
        header.setTextSize(16f);
        header.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        header.setTextColor(WolverineTheme.TEXT_PRIMARY);
        container.addView(header);

        EditText labelInput = new EditText(ctx);
        labelInput.setText(ctrl.label);
        labelInput.setHint("Button Label");
        labelInput.setTextColor(WolverineTheme.TEXT_PRIMARY);
        labelInput.setHintTextColor(WolverineTheme.TEXT_MUTED);
        labelInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        container.addView(labelInput);

        final int[] flags = {
                TouchControllerView.A, TouchControllerView.B, TouchControllerView.X, TouchControllerView.Y,
                TouchControllerView.LB, TouchControllerView.RB, TouchControllerView.L3, TouchControllerView.R3,
                TouchControllerView.UP, TouchControllerView.DOWN, TouchControllerView.LEFT, TouchControllerView.RIGHT,
                TouchControllerView.START, TouchControllerView.BACK
        };
        final String[] names = {
                "A", "B", "X", "Y", "LB", "RB", "L3", "R3", "D-UP", "D-DN", "D-LT", "D-RT", "START", "BACK"
        };
        final CheckBox[] checks = new CheckBox[flags.length];
        GridLayout checkGrid = new GridLayout(ctx);
        checkGrid.setColumnCount(5);
        for (int i = 0; i < names.length; i++) {
            CheckBox cb = new CheckBox(ctx);
            cb.setText(names[i]);
            cb.setTextSize(11.5f);
            cb.setTextColor(WolverineTheme.ADAMANTIUM);
            cb.setChecked((ctrl.mask & flags[i]) != 0);
            checks[i] = cb;
            checkGrid.addView(cb);
        }
        CheckBox cbLt = new CheckBox(ctx);
        cbLt.setText("LT");
        cbLt.setTextSize(11.5f);
        cbLt.setTextColor(WolverineTheme.CRIMSON_BRIGHT);
        cbLt.setChecked(ctrl.trigL);
        checkGrid.addView(cbLt);

        CheckBox cbRt = new CheckBox(ctx);
        cbRt.setText("RT");
        cbRt.setTextSize(11.5f);
        cbRt.setTextColor(WolverineTheme.CRIMSON_BRIGHT);
        cbRt.setChecked(ctrl.trigR);
        checkGrid.addView(cbRt);
        container.addView(checkGrid);

        CheckBox cbPlate = new CheckBox(ctx);
        cbPlate.setText("Wide Plate Shape (unchecked = Round Circle)");
        cbPlate.setTextColor(WolverineTheme.TEXT_MUTED);
        cbPlate.setTextSize(12f);
        cbPlate.setChecked(ctrl.isPill);
        container.addView(cbPlate);

        TextView iconHdr = new TextView(ctx);
        iconHdr.setText("CUSTOM BUTTON ICON");
        iconHdr.setTextSize(11f);
        iconHdr.setTextColor(WolverineTheme.AMBER_CLAW);
        iconHdr.setPadding(0, WolverineTheme.dp(ctx, 10), 0, WolverineTheme.dp(ctx, 6));
        container.addView(iconHdr);

        String resolved = WolverineIcons.resolveIcon(ctrl.icon, ctrl.id, ctrl.mask, ctrl.trigL, ctrl.trigR);
        final String[] selectedIcon = {resolved};
        container.addView(buildIconPickerGrid(resolved, ctrl.accentColor, selectedIcon));

        TextView colorHdr = new TextView(ctx);
        colorHdr.setText("ACCENT COLOR");
        colorHdr.setTextSize(11f);
        colorHdr.setTextColor(WolverineTheme.ADAMANTIUM);
        colorHdr.setPadding(0, WolverineTheme.dp(ctx, 10), 0, WolverineTheme.dp(ctx, 6));
        container.addView(colorHdr);

        final int[] selectedColor = {ctrl.accentColor};
        LinearLayout colorRow = new LinearLayout(ctx);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button[] colorBtns = new Button[COLOR_SWATCHES.length];
        for (int i = 0; i < COLOR_SWATCHES.length; i++) {
            final int sw = COLOR_SWATCHES[i];
            Button cb = new Button(ctx);
            cb.setText(COLOR_NAMES[i]);
            cb.setTextSize(10f);
            cb.setTextColor(Color.WHITE);
            cb.setMinimumHeight(0);
            cb.setMinHeight(0);
            cb.setPadding(WolverineTheme.dp(ctx, 8), WolverineTheme.dp(ctx, 5),
                    WolverineTheme.dp(ctx, 8), WolverineTheme.dp(ctx, 5));
            cb.setBackground(WolverineTheme.makePillDrawable(
                    ctx, Color.parseColor("#1B2230"), sw));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = WolverineTheme.dp(ctx, 4);
            cb.setLayoutParams(lp);
            colorBtns[i] = cb;
            if (sw == selectedColor[0]) {
                cb.setBackground(WolverineTheme.makePillDrawable(ctx, sw, Color.WHITE));
            }
            cb.setOnClickListener(v -> {
                selectedColor[0] = sw;
                for (int j = 0; j < COLOR_SWATCHES.length; j++) {
                    boolean match = (COLOR_SWATCHES[j] == sw);
                    colorBtns[j].setBackground(WolverineTheme.makePillDrawable(
                            ctx, match ? sw : Color.parseColor("#1B2230"),
                            match ? Color.WHITE : COLOR_SWATCHES[j]));
                }
            });
            colorRow.addView(cb);
        }
        container.addView(colorRow);

        final AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setView(scroll)
                .setPositiveButton("APPLY", (d, w) -> {
                    int mask = 0;
                    StringBuilder autoLabel = new StringBuilder();
                    for (int i = 0; i < checks.length; i++) {
                        if (checks[i].isChecked()) {
                            mask |= flags[i];
                            if (autoLabel.length() > 0) autoLabel.append('+');
                            autoLabel.append(names[i]);
                        }
                    }
                    boolean tL = cbLt.isChecked();
                    boolean tR = cbRt.isChecked();
                    if (tL) {
                        if (autoLabel.length() > 0) autoLabel.append('+');
                        autoLabel.append("LT");
                    }
                    if (tR) {
                        if (autoLabel.length() > 0) autoLabel.append('+');
                        autoLabel.append("RT");
                    }
                    if (mask == 0 && !tL && !tR) {
                        mask = ctrl.mask;
                        tL = ctrl.trigL;
                        tR = ctrl.trigR;
                    }
                    String lbl = labelInput.getText().toString().trim();
                    if (lbl.isEmpty()) lbl = autoLabel.length() > 0 ? autoLabel.toString() : ctrl.label;
                    controller.updateControlMapping(ctrl, lbl, mask, tL, tR,
                            cbPlate.isChecked(), selectedColor[0], selectedIcon[0]);
                })
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
    }

    public void showAddButtonDialog() {
        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(WolverineTheme.SURFACE_DARK);

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(WolverineTheme.dp(ctx, 16), WolverineTheme.dp(ctx, 14),
                WolverineTheme.dp(ctx, 16), WolverineTheme.dp(ctx, 14));
        scroll.addView(container);

        TextView header = new TextView(ctx);
        header.setText("ADD EXTRA BUTTON / COMBO");
        header.setTextSize(16f);
        header.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        header.setTextColor(WolverineTheme.TEXT_PRIMARY);
        container.addView(header);

        TextView presetHdr = new TextView(ctx);
        presetHdr.setText("QUICK WOLVERINE PRESETS (TAP TO ADD)");
        presetHdr.setTextSize(11f);
        presetHdr.setTextColor(WolverineTheme.AMBER_CLAW);
        presetHdr.setPadding(0, WolverineTheme.dp(ctx, 10), 0, WolverineTheme.dp(ctx, 6));
        container.addView(presetHdr);

        GridLayout grid = new GridLayout(ctx);
        grid.setColumnCount(4);
        grid.setUseDefaultMargins(true);
        container.addView(grid);

        final AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();

        for (final Preset p : PRESETS) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setBackground(WolverineTheme.makeSecondaryButtonDrawable(ctx, p.color));
            card.setPadding(WolverineTheme.dp(ctx, 6), WolverineTheme.dp(ctx, 6),
                    WolverineTheme.dp(ctx, 6), WolverineTheme.dp(ctx, 6));

            IconTileView iconPreview = new IconTileView(ctx, p.icon, p.color, false);
            iconPreview.setClickable(false);
            LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(
                    WolverineTheme.dp(ctx, 56), WolverineTheme.dp(ctx, 42));
            iconPreview.setLayoutParams(ipLp);
            card.addView(iconPreview);

            TextView pbTxt = new TextView(ctx);
            pbTxt.setText(p.label + "\n" + shortDesc(p.sub));
            pbTxt.setGravity(Gravity.CENTER);
            pbTxt.setTextSize(10f);
            pbTxt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            pbTxt.setTextColor(WolverineTheme.TEXT_PRIMARY);
            card.addView(pbTxt);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            card.setLayoutParams(glp);
            card.setOnClickListener(v -> {
                controller.addExtraButton(p.label, p.mask, p.trigL, p.trigR, p.isPill, p.color, p.icon);
                dlg.dismiss();
            });
            grid.addView(card);
        }

        // Custom Button Builder
        TextView customHdr = new TextView(ctx);
        customHdr.setText("OR BUILD CUSTOM BUTTON / MULTI-KEY COMBO");
        customHdr.setTextSize(11f);
        customHdr.setTextColor(WolverineTheme.CRIMSON_BRIGHT);
        customHdr.setPadding(0, WolverineTheme.dp(ctx, 16), 0, WolverineTheme.dp(ctx, 6));
        container.addView(customHdr);

        EditText labelInput = new EditText(ctx);
        labelInput.setHint("Button Label (e.g. RAGE, L3, RB+Y)");
        labelInput.setTextColor(WolverineTheme.TEXT_PRIMARY);
        labelInput.setHintTextColor(WolverineTheme.TEXT_MUTED);
        labelInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        container.addView(labelInput);

        final int[] flags = {
                TouchControllerView.A, TouchControllerView.B, TouchControllerView.X, TouchControllerView.Y,
                TouchControllerView.LB, TouchControllerView.RB, TouchControllerView.L3, TouchControllerView.R3,
                TouchControllerView.UP, TouchControllerView.DOWN, TouchControllerView.LEFT, TouchControllerView.RIGHT,
                TouchControllerView.START, TouchControllerView.BACK
        };
        final String[] names = {
                "A", "B", "X", "Y", "LB", "RB", "L3", "R3", "D-UP", "D-DN", "D-LT", "D-RT", "START", "BACK"
        };
        final CheckBox[] checks = new CheckBox[flags.length];
        GridLayout checkGrid = new GridLayout(ctx);
        checkGrid.setColumnCount(5);
        for (int i = 0; i < names.length; i++) {
            CheckBox cb = new CheckBox(ctx);
            cb.setText(names[i]);
            cb.setTextSize(11.5f);
            cb.setTextColor(WolverineTheme.ADAMANTIUM);
            checks[i] = cb;
            checkGrid.addView(cb);
        }
        CheckBox cbLt = new CheckBox(ctx);
        cbLt.setText("LT");
        cbLt.setTextSize(11.5f);
        cbLt.setTextColor(WolverineTheme.CRIMSON_BRIGHT);
        checkGrid.addView(cbLt);

        CheckBox cbRt = new CheckBox(ctx);
        cbRt.setText("RT");
        cbRt.setTextSize(11.5f);
        cbRt.setTextColor(WolverineTheme.CRIMSON_BRIGHT);
        checkGrid.addView(cbRt);
        container.addView(checkGrid);

        CheckBox cbPlate = new CheckBox(ctx);
        cbPlate.setText("Wide Plate Shape (unchecked = Round Circle)");
        cbPlate.setTextColor(WolverineTheme.TEXT_MUTED);
        cbPlate.setTextSize(12f);
        container.addView(cbPlate);

        TextView iconHdr = new TextView(ctx);
        iconHdr.setText("CHOOSE CUSTOM ICON");
        iconHdr.setTextSize(11f);
        iconHdr.setTextColor(WolverineTheme.AMBER_CLAW);
        iconHdr.setPadding(0, WolverineTheme.dp(ctx, 10), 0, WolverineTheme.dp(ctx, 6));
        container.addView(iconHdr);

        final String[] customIcon = {WolverineIcons.ICON_CLAW_SLASH};
        container.addView(buildIconPickerGrid(WolverineIcons.ICON_CLAW_SLASH, WolverineTheme.AMBER_CLAW, customIcon));

        Button createBtn = new Button(ctx);
        createBtn.setText("ADD CUSTOM BUTTON");
        createBtn.setTextColor(Color.WHITE);
        createBtn.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        createBtn.setBackground(WolverineTheme.makePrimaryButtonDrawable(ctx));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.topMargin = WolverineTheme.dp(ctx, 10);
        createBtn.setLayoutParams(clp);
        createBtn.setOnClickListener(v -> {
            int mask = 0;
            StringBuilder autoLabel = new StringBuilder();
            for (int i = 0; i < checks.length; i++) {
                if (checks[i].isChecked()) {
                    mask |= flags[i];
                    if (autoLabel.length() > 0) autoLabel.append('+');
                    autoLabel.append(names[i]);
                }
            }
            boolean tL = cbLt.isChecked();
            boolean tR = cbRt.isChecked();
            if (tL) {
                if (autoLabel.length() > 0) autoLabel.append('+');
                autoLabel.append("LT");
            }
            if (tR) {
                if (autoLabel.length() > 0) autoLabel.append('+');
                autoLabel.append("RT");
            }
            if (mask == 0 && !tL && !tR) {
                mask = TouchControllerView.L3;
                autoLabel.append("L3");
            }
            String lbl = labelInput.getText().toString().trim();
            if (lbl.isEmpty()) lbl = autoLabel.toString();
            controller.addExtraButton(lbl, mask, tL, tR, cbPlate.isChecked(),
                    WolverineTheme.AMBER_CLAW, customIcon[0]);
            dlg.dismiss();
        });
        container.addView(createBtn);

        dlg.show();
    }

    private static String shortDesc(String s) {
        int sp = s.indexOf('/');
        if (sp > 0) return s.substring(0, sp).trim();
        return s.length() > 14 ? s.substring(0, 14) : s;
    }
}
