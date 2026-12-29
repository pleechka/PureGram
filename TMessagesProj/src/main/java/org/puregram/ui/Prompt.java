package org.puregram.ui;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

public final class Prompt {

    private Prompt() {
    }

    public static void show(BaseFragment fragment, CharSequence title, CharSequence text, String hint, String value, int maxLength, boolean multiline, Utilities.Callback<String> done) {
        final Context context = fragment.getParentActivity();
        if (context == null) {
            return;
        }
        final Theme.ResourcesProvider resources = fragment.getResourceProvider();
        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        if (text != null) {
            final TextView info = new TextView(context);
            info.setText(text);
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            info.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
            layout.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 5, 24, 12));
        }
        final EditTextBoldCursor field = new EditTextBoldCursor(context);
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
        field.setHintColor(Theme.getColor(Theme.key_groupcreate_hintText, resources));
        field.setHintText(hint);
        field.setBackground(null);
        field.setLineColors(Theme.getColor(Theme.key_windowBackgroundWhiteInputField, resources), Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resources), Theme.getColor(Theme.key_text_RedRegular, resources));
        field.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resources));
        field.setCursorSize(AndroidUtilities.dp(20));
        field.setCursorWidth(1.5f);
        field.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(6));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        field.setMaxLines(multiline ? 8 : 1);
        field.setGravity(Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT));
        if (!multiline) {
            field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        }
        if (maxLength > 0) {
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLength)});
        }
        field.setText(value);
        if (value != null) {
            field.setSelection(field.length());
        }
        layout.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 0, 24, 10));

        final AlertDialog dialog = new AlertDialog.Builder(context, resources)
            .setTitle(title)
            .setView(layout)
            .setPositiveButton(LocaleController.getString(R.string.OK), (d, which) -> done.run(field.getText().toString()))
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .create();
        dialog.setOnShowListener(d -> AndroidUtilities.runOnUIThread(() -> {
            field.requestFocus();
            AndroidUtilities.showKeyboard(field);
        }));
        dialog.setOnDismissListener(d -> AndroidUtilities.hideKeyboard(field));
        if (!multiline) {
            field.setOnEditorActionListener((view, action, event) -> {
                done.run(field.getText().toString());
                dialog.dismiss();
                return true;
            });
        }
        fragment.showDialog(dialog);
    }
}
