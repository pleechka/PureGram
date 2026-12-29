package org.puregram.media;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.SystemClock;
import android.telephony.TelephonyManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

public final class Transfers {

    private static final long BOOSTED_FROM = 1024 * 1024;
    private static final long CHECK_EVERY = 3000;

    private static volatile long checkedAt = -CHECK_EVERY;
    private static volatile boolean weak;

    private Transfers() {
    }

    public static boolean isWeak() {
        switch (MediaSettings.weakNetwork.get()) {
            case "off":
                return false;
            case "always":
                return true;
        }
        final long now = SystemClock.elapsedRealtime();
        if (now - checkedAt > CHECK_EVERY) {
            checkedAt = now;
            weak = measure();
        }
        return weak;
    }

    private static boolean measure() {
        try {
            final ConnectivityManager manager = (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (Build.VERSION.SDK_INT >= 24 && manager.isActiveNetworkMetered() && manager.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) {
                return true;
            }
            final NetworkInfo info = manager.getActiveNetworkInfo();
            if (info == null || info.getType() != ConnectivityManager.TYPE_MOBILE) {
                return false;
            }
            switch (info.getSubtype()) {
                case TelephonyManager.NETWORK_TYPE_GPRS:
                case TelephonyManager.NETWORK_TYPE_EDGE:
                case TelephonyManager.NETWORK_TYPE_GSM:
                case TelephonyManager.NETWORK_TYPE_CDMA:
                case TelephonyManager.NETWORK_TYPE_1xRTT:
                case TelephonyManager.NETWORK_TYPE_IDEN:
                case TelephonyManager.NETWORK_TYPE_UMTS:
                case TelephonyManager.NETWORK_TYPE_EVDO_0:
                case TelephonyManager.NETWORK_TYPE_EVDO_A:
                case TelephonyManager.NETWORK_TYPE_EVDO_B:
                case TelephonyManager.NETWORK_TYPE_EHRPD:
                case TelephonyManager.NETWORK_TYPE_HSDPA:
                case TelephonyManager.NETWORK_TYPE_HSUPA:
                case TelephonyManager.NETWORK_TYPE_HSPA:
                case TelephonyManager.NETWORK_TYPE_HSPAP:
                case TelephonyManager.NETWORK_TYPE_TD_SCDMA:
                    return true;
            }
        } catch (Exception ignore) {
        }
        return false;
    }

    public static boolean boostsUpload(long size) {
        return size > BOOSTED_FROM && MediaSettings.uploadBoost.get() && !isWeak();
    }

    public static int uploadWindow(long size, int normal) {
        if (isWeak()) {
            return Math.min(normal, 512);
        }
        return boostsUpload(size) ? normal * 2 : normal;
    }

    public static int uploadConnections(long size, int normal) {
        if (isWeak()) {
            return Math.min(normal, 2);
        }
        return boostsUpload(size) ? 8 : normal;
    }

    private static int boost(long size) {
        if (size <= BOOSTED_FROM) {
            return 0;
        }
        switch (MediaSettings.downloadBoost.get()) {
            case "medium":
                return 1;
            case "maximum":
                return 2;
            default:
                return 0;
        }
    }

    public static int downloadPart(long size, int normal) {
        if (isWeak()) {
            return Math.min(normal, 128 * 1024);
        }
        final int boost = boost(size);
        return boost == 0 ? normal : Math.max(normal, boost == 1 ? 512 * 1024 : 1024 * 1024);
    }

    public static int downloadRequests(long size, int normal) {
        if (isWeak()) {
            return Math.min(normal, 2);
        }
        final int boost = boost(size);
        return boost == 0 ? normal : Math.max(normal, boost == 1 ? 8 : 12);
    }

    public static int downloadConnections(long size, int normal) {
        if (isWeak()) {
            return normal;
        }
        final int boost = boost(size);
        return boost == 0 ? normal : Math.max(normal, boost == 1 ? 4 : 8);
    }

    public static boolean byTap(TLRPC.Message message) {
        if (message == null || message.media == null || !isWeak()) {
            return false;
        }
        return !MessageObject.isVoiceMessage(message) && !MessageObject.isStickerMessage(message) && !MessageObject.isAnimatedStickerMessage(message);
    }

    public static int photoSize(boolean highQuality) {
        final int normal = AndroidUtilities.getPhotoSize(highQuality);
        if (highQuality) {
            return normal;
        }
        if (isWeak()) {
            return Math.min(normal, 960);
        }
        return MediaSettings.largePhotos.get() ? Math.max(normal, AndroidUtilities.getPhotoSize(true)) : normal;
    }

    public static int photoQuality(int normal) {
        final String chosen = MediaSettings.photoQuality.get();
        int result = normal;
        if (!chosen.isEmpty()) {
            try {
                result = Math.max(50, Math.min(100, Integer.parseInt(chosen)));
            } catch (NumberFormatException ignore) {
            }
        }
        return isWeak() ? Math.min(result, 45) : result;
    }
}
