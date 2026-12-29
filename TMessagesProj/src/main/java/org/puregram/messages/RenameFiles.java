package org.puregram.messages;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.puregram.core.PureStrings;
import org.puregram.ui.Prompt;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

public final class RenameFiles {

    private static final ConcurrentHashMap<String, String> names = new ConcurrentHashMap<>();
    private static boolean confirmed;

    private RenameFiles() {
    }

    public static String take(String path) {
        return path == null || names.isEmpty() ? null : names.remove(path);
    }

    private static String clean(String name) {
        return name.replaceAll("[\\\\/\\p{Cntrl}]", "_").trim();
    }

    public static boolean ask(BaseFragment fragment, ArrayList<String> files, Runnable send) {
        if (confirmed || !MessagesSettings.renameFiles.get() || files == null || files.isEmpty() || fragment.getParentActivity() == null) {
            return false;
        }
        final Context context = fragment.getParentActivity();
        final Theme.ResourcesProvider resources = fragment.getResourceProvider();
        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        for (String path : files) {
            names.remove(path);
            final TextView row = new TextView(context);
            row.setText(new File(path).getName());
            row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            row.setMaxLines(2);
            row.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resources));
            row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resources), Theme.RIPPLE_MASK_ALL));
            row.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(12), AndroidUtilities.dp(24), AndroidUtilities.dp(12));
            row.setOnClickListener(v -> Prompt.show(fragment, PureStrings.get("sending.files.prompt"), null, PureStrings.get("sending.files.prompt"), row.getText().toString(), 200, false, value -> {
                final String name = clean(value);
                if (!name.isEmpty()) {
                    names.put(path, name);
                    row.setText(name);
                }
            }));
            layout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        final ScrollView scroll = new ScrollView(context);
        scroll.addView(layout);
        new AlertDialog.Builder(context, resources)
            .setTitle(PureStrings.get("sending.files.hint"))
            .setView(scroll)
            .setPositiveButton(PureStrings.plural("sending.files.send", files.size()), (d, which) -> {
                confirmed = true;
                try {
                    send.run();
                } finally {
                    confirmed = false;
                }
            })
            .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, which) -> {
                for (String path : files) {
                    names.remove(path);
                }
            })
            .show();
        return true;
    }
}
