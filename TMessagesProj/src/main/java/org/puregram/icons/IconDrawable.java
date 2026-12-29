package org.puregram.icons;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.drawable.BitmapDrawable;

final class IconDrawable extends BitmapDrawable {

    private final IconPacks.Picture picture;

    IconDrawable(Resources resources, IconPacks.Picture picture) {
        super(resources, picture.bitmap);
        this.picture = picture;
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        if (picture == null || !picture.colored) {
            super.setColorFilter(filter);
        }
    }

    @Override
    public void setTintList(ColorStateList tint) {
        if (picture == null || !picture.colored) {
            super.setTintList(tint);
        }
    }

    @Override
    public void setTintMode(PorterDuff.Mode mode) {
        if (picture == null || !picture.colored) {
            super.setTintMode(mode);
        }
    }
}
