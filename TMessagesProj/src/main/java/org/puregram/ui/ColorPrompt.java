package org.puregram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import org.puregram.look.LookSettings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

public final class ColorPrompt {

    private static final int[] COLORS = {
        0xFFFFFFFF, 0xFFB0B8C1, 0xFF6C7782, 0xFF000000, 0xFFE53935, 0xFFF4511E, 0xFFFB8C00, 0xFFFDD835,
        0xFF7CB342, 0xFF34C759, 0xFF00ACC1, 0xFF2AABEE, 0xFF3478F6, 0xFF5E35B1, 0xFFAF52DE, 0xFFFF2D55
    };

    private ColorPrompt() {
    }

    private static final class Dot extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;
        private boolean selected;

        Dot(Context context, int color) {
            super(context);
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float x = getWidth() / 2f;
            final float y = getHeight() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawCircle(x, y, AndroidUtilities.dp(12), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(selected ? 2 : 1));
            paint.setColor(selected ? Theme.getColor(Theme.key_featuredStickers_addButton) : 0x40808080);
            canvas.drawCircle(x, y, AndroidUtilities.dp(selected ? 15 : 12), paint);
        }
    }

    public static void show(BaseFragment fragment, CharSequence title, int current, Utilities.Callback<Integer> done) {
        final Context context = fragment.getParentActivity();
        if (context == null) {
            return;
        }
        final Theme.ResourcesProvider resources = fragment.getResourceProvider();
        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        final EditTextBoldCursor field = new EditTextBoldCursor(context);
        final Dot[] dots = new Dot[COLORS.length];
        LinearLayout row = null;
        for (int i = 0; i < COLORS.length; i++) {
            if (i % 8 == 0) {
                row = new LinearLayout(context);
                layout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 16, 0, 16, 0));
            }
            final Dot dot = dots[i] = new Dot(context, COLORS[i]);
            dot.selected = current == COLORS[i];
            dot.setOnClickListener(v -> field.setText(LookSettings.format(dot.color)));
            row.addView(dot, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f));
        }
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
        field.setHintColor(Theme.getColor(Theme.key_groupcreate_hintText, resources));
        field.setHintText("RRGGBB");
        field.setBackground(null);
        field.setLineColors(Theme.getColor(Theme.key_windowBackgroundWhiteInputField, resources), Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resources), Theme.getColor(Theme.key_text_RedRegular, resources));
        field.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resources));
        field.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        field.setGravity(Gravity.CENTER);
        if (current != 0) {
            field.setText(LookSettings.format(current));
        }
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                final int color = LookSettings.parse(s.toString());
                for (Dot dot : dots) {
                    dot.selected = s.length() >= 6 && dot.color == color;
                    dot.invalidate();
                }
            }
        });
        layout.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 8, 24, 8));
        final AlertDialog dialog = new AlertDialog.Builder(context, resources)
            .setTitle(title)
            .setView(layout)
            .setPositiveButton(LocaleController.getString(R.string.OK), null)
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .create();
        fragment.showDialog(dialog);
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String text = field.getText().toString().trim();
            final int color = text.replace("#", "").length() == 6 ? LookSettings.parse(text) : 0;
            if (color == 0) {
                AndroidUtilities.shakeView(field);
                return;
            }
            AndroidUtilities.hideKeyboard(field);
            dialog.dismiss();
            done.run(color);
        });
    }
}
