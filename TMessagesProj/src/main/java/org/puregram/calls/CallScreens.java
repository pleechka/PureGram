package org.puregram.calls;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.net.Uri;

import org.puregram.core.Files;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;

import java.util.ArrayList;

public final class CallScreens {

    private CallScreens() {
    }

    public static class Main extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.media.calls");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("calls.menu.recordingHeader"));
            rows.choice(CallSettings.record, get("calls.menu.record"), get("calls.menu.recordInfo"), CallSettings.RECORD, new String[]{get("calls.menu.recordOff"), get("calls.menu.recordAudioOnly"), get("calls.menu.recordAudioAndVideo")}).keywords(get("calls.menu.keywordRecording"));
            rows.toggle(CallSettings.recordOwnVoice, get("calls.menu.recordOwnVoice"), null);
            final int recordings = Recordings.all(rows.account).size();
            rows.link(get("calls.recordings.title"), get("calls.menu.recordingsInfo"), RecordingsScreen::new).value(recordings == 0 ? null : plural("calls.menu.recordingsCount", recordings));
            rows.footer(get("calls.menu.recordingFooter"));

            rows.header(get("calls.menu.microphoneHeader"));
            rows.toggle(CallSettings.silentMute, get("calls.menu.silentMute"), get("calls.menu.silentMuteInfo"));
            rows.footer(get("calls.menu.silentMuteFooter"));

            rows.header(get("calls.menu.screenHeader"));
            rows.toggle(CallSettings.statsOverlay, get("calls.menu.statsOverlay"), get("calls.menu.statsOverlayInfo"));
            rows.toggle(CallSettings.disableRating, get("calls.menu.disableRating"), null);
            rows.footer(get("calls.menu.screenFooter"));

            org.puregram.camera.CameraScreens.buildCalls(this, rows);

            rows.header(get("calls.menu.soundboardHeader"));
            rows.toggle(CallSettings.soundboard, get("calls.menu.soundboard"), null).keywords(get("calls.menu.keywordSounds"));
            final int sounds = Sounds.all().size();
            rows.link(get("calls.sounds.title"), get("calls.menu.soundsInfo"), SoundsScreen::new).value(sounds == 0 ? null : plural("calls.menu.soundsCount", sounds));
            rows.slider(CallSettings.soundboardVolume, get("calls.menu.soundboardVolume"), 0.1, 1, 0.05, value -> get("voice.unit.percent", "value", Math.round(value * 100)));
            rows.toggle(CallSettings.soundboardDuck, get("calls.menu.soundboardDuck"), get("calls.menu.soundboardDuckInfo"));
            rows.footer(get("calls.menu.soundboardFooter"));

            rows.header(get("calls.menu.networkHeader"));
            rows.toggle(CallSettings.forceTcp, get("calls.menu.forceTcp"), null);
            rows.footer(get("calls.menu.forceTcpFooter"));
        }
    }

    public static class RecordingsScreen extends PureScreen {

        private MediaPlayer player;
        private String playing;

        @Override
        public CharSequence getTitle() {
            return get("calls.recordings.title");
        }

        @Override
        public void build(Rows rows) {
            final ArrayList<Recordings.Item> items = Recordings.all(rows.account);
            if (items.isEmpty()) {
                rows.footer(get("calls.recordings.empty"));
                return;
            }
            for (Recordings.Item item : items) {
                final String title = item.title == null || item.title.isEmpty() ? get("calls.recordings.unknownPeer") : item.title;
                final String info = get("calls.recordings.itemLabel",
                    "kind", get(item.video ? "calls.recordings.video" : "calls.recordings.audio"),
                    "date", LocaleController.formatDateAudio(item.date / 1000, false),
                    "duration", AndroidUtilities.formatShortDuration((int) (item.duration / 1000)),
                    "size", AndroidUtilities.formatFileSize(item.file.length()));
                rows.action(title, info, () -> choose(item)).value(item.name.equals(playing) ? "▶" : null);
            }
            rows.footer(get("calls.recordings.footer"));
        }

        private void choose(Recordings.Item item) {
            if (getParentActivity() == null) {
                return;
            }
            if (!item.file.exists()) {
                toast(get("calls.recordings.missing"));
                Recordings.delete(currentAccount, item);
                update();
                return;
            }
            final boolean stop = item.name.equals(playing);
            final CharSequence[] options = {get(stop ? "voice.preview.stop" : "calls.recordings.play"), get("calls.recordings.share"), get("calls.recordings.sendToSaved"), get("calls.recordings.delete")};
            final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
            builder.setTitle(item.title);
            builder.setItems(options, (dialog, which) -> {
                final String mime = item.video ? "video/mp4" : "audio/mp4";
                switch (which) {
                    case 0:
                        if (stop) {
                            stop();
                        } else if (item.video) {
                            AndroidUtilities.openForView(item.file, item.name, mime, getParentActivity(), getResourceProvider(), false);
                        } else {
                            play(item);
                        }
                        break;
                    case 1:
                        Files.share(this, item.file, mime);
                        break;
                    case 2:
                        send(item, mime);
                        break;
                    default:
                        if (stop) {
                            stop();
                        }
                        Recordings.delete(currentAccount, item);
                        break;
                }
                update();
            });
            showDialog(builder.create());
        }

        private void send(Recordings.Item item, String mime) {
            final String path = item.file.getAbsolutePath();
            SendMessagesHelper.prepareSendingDocument(AccountInstance.getInstance(currentAccount), path, path, null, null, mime, UserConfig.getInstance(currentAccount).getClientUserId(), null, null, null, null, null, true, 0, null, null, false);
            toast(get("calls.recordings.sent"));
        }

        private void play(Recordings.Item item) {
            stop();
            final MediaController controller = MediaController.getInstance();
            if (controller.getPlayingMessageObject() != null && !controller.isMessagePaused()) {
                controller.pauseMessage(controller.getPlayingMessageObject());
            }
            try {
                player = new MediaPlayer();
                player.setDataSource(item.file.getAbsolutePath());
                player.setOnCompletionListener(p -> stop());
                player.prepare();
                player.start();
                playing = item.name;
            } catch (Exception e) {
                FileLog.e(e);
                stop();
            }
        }

        private void stop() {
            if (player != null) {
                player.release();
                player = null;
            }
            playing = null;
            update();
        }

        @Override
        public void onFragmentDestroy() {
            stop();
            super.onFragmentDestroy();
        }
    }

    public static class SoundsScreen extends PureScreen {

        private static final int PICK_AUDIO = 7301;
        private static final int PICK_VIDEO = 7302;

        private AudioTrack track;
        private boolean busy;

        @Override
        public CharSequence getTitle() {
            return get("calls.sounds.title");
        }

        @Override
        public void build(Rows rows) {
            rows.action(get("calls.sounds.addFromFiles"), null, () -> pick("audio/*", PICK_AUDIO)).enabled(!busy);
            rows.action(get("calls.sounds.addFromVideo"), null, () -> pick("video/*", PICK_VIDEO)).enabled(!busy);
            rows.footer(get("calls.sounds.footer"));
            final ArrayList<Sounds.Item> items = Sounds.all();
            if (items.isEmpty()) {
                rows.footer(get("calls.sounds.empty"));
                return;
            }
            for (Sounds.Item item : items) {
                rows.action(item.title, null, () -> choose(item)).value(AndroidUtilities.formatShortDuration((int) Math.max(1, item.duration() / 1000)));
            }
        }

        private void pick(String type, int code) {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type), code);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            if (requestCode != PICK_AUDIO && requestCode != PICK_VIDEO || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            final Uri uri = data.getData();
            String name = MediaController.getFileName(uri);
            if (name == null || name.isEmpty()) {
                name = get("calls.menu.soundboardHeader");
            }
            final int dot = name.lastIndexOf('.');
            final String title = dot > 0 ? name.substring(0, dot) : name;
            busy = true;
            update();
            Utilities.globalQueue.postRunnable(() -> {
                final boolean added = Sounds.add(uri, title);
                AndroidUtilities.runOnUIThread(() -> {
                    busy = false;
                    toast(get(added ? "calls.sounds.imported" : "calls.sounds.importFailed"));
                    update();
                });
            });
        }

        private void choose(Sounds.Item item) {
            if (getParentActivity() == null) {
                return;
            }
            final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
            builder.setTitle(item.title);
            builder.setItems(new CharSequence[]{get("calls.sounds.listen"), get("calls.sounds.rename"), get("calls.sounds.delete")}, (dialog, which) -> {
                if (which == 0) {
                    listen(item);
                } else if (which == 1) {
                    Prompt.show(this, get("calls.sounds.rename"), null, get("calls.sounds.renamePrompt"), item.title, 64, false, value -> {
                        if (!value.trim().isEmpty()) {
                            Sounds.rename(item, value.trim());
                            update();
                        }
                    });
                } else {
                    stop();
                    Sounds.delete(item);
                    update();
                }
            });
            showDialog(builder.create());
        }

        private void listen(Sounds.Item item) {
            stop();
            final short[] samples = Sounds.load(item);
            if (samples == null) {
                toast(get("calls.soundboard.cannotPlay"));
                return;
            }
            try {
                track = new AudioTrack(
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    new AudioFormat.Builder().setSampleRate(Sounds.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                    samples.length * 2, AudioTrack.MODE_STATIC, 0);
                track.write(samples, 0, samples.length);
                track.setVolume(CallSettings.soundboardVolume.value());
                track.play();
            } catch (Exception e) {
                FileLog.e(e);
                toast(get("calls.soundboard.cannotPlay"));
            }
        }

        private void stop() {
            if (track != null) {
                track.release();
                track = null;
            }
        }

        @Override
        public void onFragmentDestroy() {
            stop();
            super.onFragmentDestroy();
        }
    }
}
