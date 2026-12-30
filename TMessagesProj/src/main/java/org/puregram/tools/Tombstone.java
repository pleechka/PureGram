package org.puregram.tools;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Android's record of a native crash: tombstone.proto in system/core/debuggerd. */
final class Tombstone {

    private static final class Reader {
        final byte[] data;
        final int end;
        int at;
        int field;
        long number;
        int from;
        int to;

        Reader(byte[] data, int from, int to) {
            this.data = data;
            at = from;
            end = to;
        }

        private long varint() {
            long result = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                final byte value = data[at++];
                result |= (long) (value & 0x7f) << shift;
                if (value >= 0) {
                    break;
                }
            }
            return result;
        }

        boolean next() {
            if (at >= end) {
                return false;
            }
            final long tag = varint();
            field = (int) (tag >>> 3);
            number = 0;
            from = to = at;
            switch ((int) (tag & 7)) {
                case 0:
                    number = varint();
                    break;
                case 1:
                    at += 8;
                    break;
                case 2:
                    final long size = varint();
                    if (size < 0 || size > end - at) {
                        throw new IllegalArgumentException("size");
                    }
                    from = at;
                    to = at += (int) size;
                    break;
                case 5:
                    at += 4;
                    break;
                default:
                    throw new IllegalArgumentException("type");
            }
            return true;
        }

        String text() {
            return new String(data, from, to - from, StandardCharsets.UTF_8);
        }

        Reader inside() {
            return new Reader(data, from, to);
        }
    }

    private Tombstone() {
    }

    static String describe(byte[] data, int mostFrames) {
        final StringBuilder head = new StringBuilder();
        final StringBuilder stack = new StringBuilder();
        long crashed = -1;
        final Reader first = new Reader(data, 0, data.length);
        while (first.next()) {
            if (first.field == 6) {
                crashed = first.number;
            } else if (first.field == 10) {
                signal(first.inside(), head);
            } else if (first.field == 14) {
                head.append("abort: ").append(first.text()).append('\n');
            } else if (first.field == 15) {
                final Reader cause = first.inside();
                while (cause.next()) {
                    if (cause.field == 1) {
                        head.append("cause: ").append(cause.text()).append('\n');
                    }
                }
            } else if (first.field == 20) {
                head.append("uptime: ").append(first.number).append(" s\n");
            }
        }
        final Reader second = new Reader(data, 0, data.length);
        while (second.next()) {
            if (second.field != 16) {
                continue;
            }
            final Reader entry = second.inside();
            long id = 0;
            while (entry.next()) {
                if (entry.field == 1) {
                    id = entry.number;
                } else if (entry.field == 2 && id == crashed) {
                    thread(entry.inside(), stack, mostFrames);
                }
            }
        }
        return head.append(stack).toString();
    }

    private static void signal(Reader signal, StringBuilder text) {
        String name = "";
        String code = "";
        String address = "";
        while (signal.next()) {
            if (signal.field == 2) {
                name = signal.text();
            } else if (signal.field == 4) {
                code = signal.text();
            } else if (signal.field == 9) {
                address = String.format(Locale.US, ", address 0x%x", signal.number);
            }
        }
        text.append("signal: ").append(name).append(' ').append(code).append(address).append('\n');
    }

    private static void thread(Reader thread, StringBuilder text, int mostFrames) {
        int count = 0;
        while (thread.next()) {
            if (thread.field == 2) {
                text.append("thread: ").append(thread.text()).append('\n');
            } else if (thread.field == 4 && count < mostFrames) {
                final Reader frame = thread.inside();
                long pc = 0;
                long offset = 0;
                String function = "";
                String file = "";
                String build = "";
                while (frame.next()) {
                    switch (frame.field) {
                        case 1:
                            pc = frame.number;
                            break;
                        case 4:
                            function = frame.text();
                            break;
                        case 5:
                            offset = frame.number;
                            break;
                        case 6:
                            file = frame.text();
                            break;
                        case 8:
                            build = frame.text();
                            break;
                    }
                }
                text.append(String.format(Locale.US, "  #%02d %08x %s", count++, pc, file.substring(file.lastIndexOf('/') + 1)));
                if (!function.isEmpty()) {
                    text.append(" (").append(function).append('+').append(offset).append(')');
                }
                if (!build.isEmpty()) {
                    text.append(' ').append(build);
                }
                text.append('\n');
            }
        }
    }
}
