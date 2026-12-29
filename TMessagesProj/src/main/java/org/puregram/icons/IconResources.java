package org.puregram.icons;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;

final class IconResources extends Resources {

    final Resources base;

    @SuppressWarnings("deprecation")
    IconResources(Resources base) {
        super(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration());
        this.base = base;
    }

    @Override
    public Drawable getDrawable(int id) throws NotFoundException {
        return getDrawable(id, null);
    }

    @Override
    public Drawable getDrawable(int id, Theme theme) throws NotFoundException {
        final Drawable original = base.getDrawable(id, theme);
        final Drawable own = IconPacks.replace(base, id, original);
        return own != null ? own : original;
    }
}
