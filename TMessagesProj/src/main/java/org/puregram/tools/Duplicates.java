package org.puregram.tools;

import org.puregram.history.Kind;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

final class Duplicates {

    static final class Item {
        int mid;
        int date;
        long mediaId;
        boolean video;
        boolean canDelete;
        boolean out;
        long bytes;
        byte[] preview;
        String fingerprint;
    }

    static final class Group {
        final ArrayList<Item> items;

        Group(ArrayList<Item> items) {
            this.items = items;
        }

        Item original() {
            return items.get(0);
        }

        ArrayList<Item> removable() {
            final ArrayList<Item> result = new ArrayList<>();
            for (int i = 1; i < items.size(); i++) {
                if (items.get(i).canDelete) {
                    result.add(items.get(i));
                }
            }
            return result;
        }
    }

    private final ArrayList<ArrayList<Item>> groups = new ArrayList<>();
    private final HashMap<Long, Integer> byMedia = new HashMap<>();
    private final HashMap<String, Integer> byFingerprint = new HashMap<>();
    private final HashSet<Integer> known = new HashSet<>();
    int scanned;

    static Item item(int account, TLRPC.Message message, TLRPC.Chat chat) {
        final TLRPC.MessageMedia media = MessageObject.getMedia(message);
        if (media == null || media.ttl_seconds != 0) {
            return null;
        }
        final Item item = new Item();
        item.mid = message.id;
        item.date = message.date;
        item.out = message.out;
        item.canDelete = MessageObject.canDeleteMessage(account, false, message, chat);
        int width = 0;
        int height = 0;
        long duration = 0;
        final ArrayList<TLRPC.PhotoSize> thumbs;
        if (media.photo != null && media instanceof TLRPC.TL_messageMediaPhoto) {
            final TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(media.photo.sizes, 2560);
            if (size == null) {
                return null;
            }
            item.mediaId = media.photo.id;
            item.bytes = size.size;
            width = size.w;
            height = size.h;
            thumbs = media.photo.sizes;
        } else if (media.document != null && Kind.of(message) == Kind.VIDEO) {
            item.video = true;
            item.mediaId = media.document.id;
            item.bytes = media.document.size;
            duration = Math.round(MessageObject.getDocumentDuration(media.document));
            for (TLRPC.DocumentAttribute attribute : media.document.attributes) {
                if (attribute instanceof TLRPC.TL_documentAttributeVideo) {
                    width = attribute.w;
                    height = attribute.h;
                }
            }
            thumbs = media.document.thumbs;
        } else {
            return null;
        }
        for (TLRPC.PhotoSize size : thumbs) {
            if (size instanceof TLRPC.TL_photoStrippedSize) {
                item.preview = size.bytes;
            }
        }
        if (item.bytes > 0 && (item.preview != null || item.video)) {
            item.fingerprint = item.video + ":" + width + ":" + height + ":" + item.bytes + ":" + duration + ":" + Arrays.hashCode(item.preview);
        }
        return item;
    }

    void add(Item item) {
        if (item == null || !known.add(item.mid)) {
            return;
        }
        scanned++;
        Integer index = byMedia.get(item.mediaId);
        if (index == null && item.fingerprint != null) {
            index = byFingerprint.get(item.fingerprint);
        }
        if (index == null) {
            index = groups.size();
            groups.add(new ArrayList<>());
        }
        groups.get(index).add(item);
        byMedia.put(item.mediaId, index);
        if (item.fingerprint != null) {
            byFingerprint.put(item.fingerprint, index);
        }
    }

    void remove(Set<Integer> mids) {
        for (ArrayList<Item> group : groups) {
            for (int i = group.size() - 1; i >= 0; i--) {
                if (mids.contains(group.get(i).mid)) {
                    group.remove(i);
                }
            }
        }
    }

    ArrayList<Group> find() {
        final ArrayList<Group> result = new ArrayList<>();
        for (ArrayList<Item> group : groups) {
            if (group.size() > 1) {
                final ArrayList<Item> items = new ArrayList<>(group);
                Collections.sort(items, (a, b) -> a.date == b.date ? Integer.compare(a.mid, b.mid) : Integer.compare(a.date, b.date));
                result.add(new Group(items));
            }
        }
        Collections.sort(result, (a, b) -> Integer.compare(b.items.get(b.items.size() - 1).mid, a.items.get(a.items.size() - 1).mid));
        return result;
    }
}
