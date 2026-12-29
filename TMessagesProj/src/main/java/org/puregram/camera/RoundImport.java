package org.puregram.camera;

import org.telegram.messenger.MediaController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

public final class RoundImport {

    private static final long LIMIT = 60_000_000L;
    private static final Set<String> marks = new HashSet<>();

    private RoundImport() {
    }

    public static void mark(String path) {
        synchronized (marks) {
            marks.add(path);
        }
    }

    public static void keep(String path) {
        mark("-" + path);
    }

    public static ArrayList<SendMessagesHelper.SendingMediaInfo> extract(ArrayList<SendMessagesHelper.SendingMediaInfo> media) {
        final ArrayList<SendMessagesHelper.SendingMediaInfo> result = new ArrayList<>();
        final boolean all = CameraSettings.galleryAsRound.get();
        synchronized (marks) {
            if (!all && marks.isEmpty()) {
                return result;
            }
            for (Iterator<SendMessagesHelper.SendingMediaInfo> iterator = media.iterator(); iterator.hasNext(); ) {
                final SendMessagesHelper.SendingMediaInfo info = iterator.next();
                final boolean video = info.path != null && info.isVideo && !info.isLivePhoto && info.stars == 0 && info.searchImage == null && info.inlineResult == null && (info.videoEditedInfo == null || !info.videoEditedInfo.muted);
                if (video && (all || marks.contains(info.path))) {
                    result.add(info);
                    iterator.remove();
                }
            }
        }
        return result;
    }

    public static VideoEditedInfo apply(String path, VideoEditedInfo info, boolean allowed, Utilities.Callback0Return<VideoEditedInfo> source) {
        final boolean marked;
        synchronized (marks) {
            marked = marks.remove(path);
            allowed &= !marks.remove("-" + path);
        }
        if (!allowed || !marked && !CameraSettings.galleryAsRound.get() || info != null && (info.roundVideo || info.muted || info.isStory || info.notReadyYet)) {
            return info;
        }
        final VideoEditedInfo fresh = source.run();
        if (fresh == null || fresh.originalWidth <= 0 || fresh.originalHeight <= 0 || fresh.originalDuration <= 0) {
            return info;
        }
        final int side = RoundConfig.resolution(org.telegram.utils.settings.SharedSettings.roundVideoOutputResolution.get()).getSize();
        final long start = info == null ? 0 : Math.max(0, info.startTime);
        long end = info == null || info.endTime <= 0 ? fresh.originalDuration : Math.min(fresh.originalDuration, info.endTime);
        end = Math.min(end, start + LIMIT);
        final float scale = side / (float) Math.min(fresh.originalWidth, fresh.originalHeight);
        fresh.resultWidth = Math.max(side, Math.round(fresh.originalWidth * scale / 2) * 2);
        fresh.resultHeight = Math.max(side, Math.round(fresh.originalHeight * scale / 2) * 2);
        final boolean turned = fresh.rotationValue == 90 || fresh.rotationValue == 270;
        final MediaController.CropState crop = new MediaController.CropState();
        crop.cropPw = side / (float) (turned ? fresh.resultHeight : fresh.resultWidth);
        crop.cropPh = side / (float) (turned ? fresh.resultWidth : fresh.resultHeight);
        crop.transformWidth = side;
        crop.transformHeight = side;
        fresh.cropState = crop;
        fresh.startTime = start > 0 ? start : -1;
        fresh.endTime = end < fresh.originalDuration ? end : -1;
        fresh.estimatedDuration = Math.max(100, (end - start) / 1000);
        fresh.framerate = Math.min(30, Math.max(1, fresh.framerate));
        fresh.bitrate = RoundConfig.bitrate(1_200_000);
        fresh.estimatedSize = fresh.estimatedDuration * (fresh.bitrate + 64_000) / 8000;
        fresh.roundVideo = true;
        if (info != null) {
            fresh.filterState = info.filterState;
        }
        return fresh;
    }
}
