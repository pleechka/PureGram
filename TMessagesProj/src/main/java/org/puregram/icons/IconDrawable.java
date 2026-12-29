package org.puregram.icons;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

final class IconDrawable extends BitmapDrawable {

    private final Resources resources;
    private final IconPacks.Picture picture;

    IconDrawable(Resources resources, IconPacks.Picture picture) {
        super(resources, picture.bitmap);
        this.resources = resources;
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

    @Override
    public ConstantState getConstantState() {
        return new ConstantState() {
            @NonNull
            @Override
            public Drawable newDrawable() {
                return new IconDrawable(resources, picture);
            }

            @Override
            public int getChangingConfigurations() {
                return 0;
            }
        };
    }
}
