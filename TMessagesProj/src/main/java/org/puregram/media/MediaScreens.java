package org.puregram.media;

import static org.puregram.core.PureStrings.get;

import org.puregram.extras.Extras;
import org.puregram.tiktok.TikTok;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.puregram.voice.VoiceScreens;
import org.telegram.ui.Components.VideoPlayerCaptions;

import java.util.Arrays;

public final class MediaScreens {

    private MediaScreens() {
    }

    public static class Downloads extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.media.downloads");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("downloads.menu.statusHeader"));
            rows.toggle(MediaSettings.statusInChatList, get("downloads.menu.statusInChatList"), null);
            rows.toggle(MediaSettings.statusInChat, get("downloads.menu.statusInChat"), null);
            rows.footer(get("downloads.menu.statusFooter"));

            rows.header(get("downloads.menu.boostHeader"));
            rows.choice(MediaSettings.weakNetwork, get("downloads.menu.weakNetwork"), get("downloads.menu.weakNetworkInfo"), MediaSettings.WEAK, new String[]{get("downloads.menu.weakNetworkOff"), get("downloads.menu.weakNetworkAuto"), get("downloads.menu.weakNetworkAlways")}).keywords(get("downloads.menu.weakNetworkKeywords"));
            rows.toggle(MediaSettings.uploadBoost.get(), get("downloads.menu.uploadBoost"), null, value -> {
                if (value) {
                    warn(() -> MediaSettings.uploadBoost.set(true));
                } else {
                    MediaSettings.uploadBoost.set(false);
                    update();
                }
            }).keywords(get("downloads.menu.keywordSpeed"));
            rows.choice(get("downloads.menu.downloadBoost"), null, new String[]{get("downloads.boost.off"), get("downloads.boost.medium"), get("downloads.boost.maximum")}, Math.max(0, Arrays.asList(MediaSettings.BOOST).indexOf(MediaSettings.downloadBoost.get())), index -> {
                if (index == 0 || !"off".equals(MediaSettings.downloadBoost.get())) {
                    MediaSettings.downloadBoost.set(MediaSettings.BOOST[index]);
                    update();
                } else {
                    warn(() -> MediaSettings.downloadBoost.set(MediaSettings.BOOST[index]));
                }
            }).keywords(get("downloads.menu.keywordSpeed"));
            rows.footer(get("downloads.menu.boostFooter"));

            rows.header(get("downloads.menu.photosHeader"));
            final String[] qualities = new String[MediaSettings.QUALITY.length];
            qualities[0] = get("downloads.menu.photoQualityDefault");
            for (int i = 1; i < qualities.length; i++) {
                qualities[i] = get("voice.unit.percent", "value", MediaSettings.QUALITY[i]);
            }
            rows.choice(MediaSettings.photoQuality, get("downloads.menu.photoQuality"), null, MediaSettings.QUALITY, qualities);
            rows.toggle(MediaSettings.largePhotos, get("downloads.menu.largePhotos"), get("downloads.menu.largePhotosInfo"));
            rows.footer(get("downloads.menu.photosFooter"));

            rows.header(get("downloads.menu.galleryHeader"));
            rows.toggle(MediaSettings.copyPhoto, get("gallery.menu.copyPhoto"), null);
            rows.footer(get("downloads.menu.galleryFooter"));

            TikTok.build(rows, this::update);

            rows.header(get("subtitles.menu.header"));
            rows.toggle(VideoPlayerCaptions.isWanted(), get("subtitles.menu.enabled"), get("subtitles.menu.enabledInfo"), value -> {
                VideoPlayerCaptions.setWanted(value);
                update();
            }).keywords(get("subtitles.menu.keyword"));
            rows.toggle(MediaSettings.translateSubtitles, get("subtitles.menu.translate"), null);
            if (MediaSettings.translateSubtitles.get()) {
                VoiceScreens.languages(rows, MediaSettings.subtitlesLanguage, get("subtitles.menu.language"), get("subtitles.menu.languageAuto"), VoiceScreens.LANGUAGES);
            }
            rows.footer(get("subtitles.menu.footer"));

            rows.header(get("extras.menu.videoHeader"));
            rows.toggle(Extras.youTubePictureInPicture, get("extras.menu.youTubePictureInPicture"), get("extras.menu.youTubePictureInPictureInfo"));
            rows.gap();
            rows.header(get("extras.menu.cacheHeader"));
            rows.toggle(Extras.extraCacheOptions, get("extras.menu.extraCacheOptions"), get("extras.menu.extraCacheOptionsInfo"));
            rows.footer(get("extras.menu.cacheFooter"));
        }

        private void warn(Runnable enable) {
            confirm(get("downloads.boost.warningTitle"), get("downloads.boost.warningText"), get("downloads.boost.warningConfirm"), false, () -> {
                enable.run();
                update();
            });
        }
    }
}
