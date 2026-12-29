package org.puregram.net;

import org.puregram.proxy.Connections;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.net.ssl.HttpsURLConnection;

public final class Http {

    public static final class Response {
        public int code;
        public byte[] body = new byte[0];
        public String etag;
    }

    private final String url;
    private String etag;
    private String authorization;
    private String certificate;
    private byte[] body;
    private int limit = 1 << 20;

    public Http(String url) {
        this.url = url;
    }

    public Http etag(String value) {
        etag = value;
        return this;
    }

    public Http authorization(String value) {
        authorization = value;
        return this;
    }

    public Http certificate(String sha256) {
        certificate = sha256;
        return this;
    }

    public Http limit(int bytes) {
        limit = bytes;
        return this;
    }

    public Response get() throws IOException {
        return run();
    }

    public Response post(byte[] json) throws IOException {
        body = json;
        return run();
    }

    private Response run() throws IOException {
        final HttpURLConnection connection = Connections.open(new URL(url));
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(certificate == null);
            connection.setRequestProperty("User-Agent", "PureGram");
            if (certificate != null) {
                Pinned.apply((HttpsURLConnection) connection, certificate);
            }
            if (etag != null && !etag.isEmpty()) {
                connection.setRequestProperty("If-None-Match", etag);
            }
            if (authorization != null) {
                connection.setRequestProperty("Authorization", authorization);
            }
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(body);
                }
            }
            final Response response = new Response();
            response.code = connection.getResponseCode();
            response.etag = connection.getHeaderField("ETag");
            if (response.code == 200) {
                try (InputStream input = connection.getInputStream()) {
                    response.body = read(input);
                }
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private byte[] read(InputStream input) throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final byte[] buffer = new byte[1 << 14];
        int count;
        while ((count = input.read(buffer)) > 0) {
            output.write(buffer, 0, count);
            if (output.size() > limit) {
                throw new IOException("too large");
            }
        }
        return output.toByteArray();
    }
}
