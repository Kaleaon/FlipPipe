package org.schabi.newpipe.player.datasource;

import static com.google.android.exoplayer2.upstream.DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS;
import static com.google.android.exoplayer2.upstream.DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.net.Uri;

import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.HttpDataSource;
import com.google.common.net.HttpHeaders;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.schabi.newpipe.DownloaderImpl;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public class YoutubeHttpDataSourceTest {

    private static final byte[] EXPECTED_POST_BODY = new byte[] {0x78, 0};
    private static final byte[] RESPONSE_PAYLOAD = "ok-payload".getBytes(StandardCharsets.UTF_8);

    private ServerSocket serverSocket;
    private Thread serverThread;
    private String baseUrl;
    private final List<CapturedRequest> capturedRequests = new CopyOnWriteArrayList<>();

    private static final class CapturedRequest {
        final String method;
        final String requestUri;
        final Map<String, String> headers;
        final byte[] body;

        CapturedRequest(final String method,
                        final String requestUri,
                        final Map<String, String> headers,
                        final byte[] body) {
            this.method = method;
            this.requestUri = requestUri;
            this.headers = headers;
            this.body = body;
        }

        String header(final String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }

    @Before
    public void setUp() throws IOException {
        capturedRequests.clear();
        serverSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort();
        serverThread = new Thread(this::serveLoop, "YoutubeHttpDataSourceTest-Server");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    @After
    public void tearDown() throws IOException {
        if (serverSocket != null) {
            serverSocket.close();
        }
    }

    private void serveLoop() {
        while (!serverSocket.isClosed()) {
            try (Socket socket = serverSocket.accept()) {
                handleClient(socket);
            } catch (final IOException ignored) {
                // Socket closed during tearDown
            }
        }
    }

    private void handleClient(final Socket socket) throws IOException {
        final InputStream in = socket.getInputStream();
        final String requestLine = readLine(in);
        if (requestLine == null || requestLine.isEmpty()) {
            return;
        }
        final String[] parts = requestLine.split(" ");
        final String method = parts[0];
        final String requestUri = parts[1];

        final Map<String, String> headers = new HashMap<>();
        int contentLength = 0;
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            final int colon = line.indexOf(':');
            if (colon > 0) {
                final String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                final String value = line.substring(colon + 1).trim();
                headers.put(name, value);
                if ("content-length".equals(name)) {
                    contentLength = Integer.parseInt(value);
                }
            }
        }

        final byte[] body = new byte[contentLength];
        int totalRead = 0;
        while (totalRead < contentLength) {
            final int read = in.read(body, totalRead, contentLength - totalRead);
            if (read == -1) {
                break;
            }
            totalRead += read;
        }

        capturedRequests.add(new CapturedRequest(method, requestUri, headers, body));

        final OutputStream out = socket.getOutputStream();
        if (requestUri.startsWith("/not-found")) {
            final String response = "HTTP/1.1 404 Not Found\r\n"
                    + "Content-Length: 0\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(response.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            return;
        }

        final String responseHeaders = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: application/octet-stream\r\n"
                + "Content-Length: " + RESPONSE_PAYLOAD.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(responseHeaders.getBytes(StandardCharsets.US_ASCII));
        out.write(RESPONSE_PAYLOAD);
        out.flush();
    }

    private static String readLine(final InputStream in) throws IOException {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                buffer.write(b);
            }
        }
        if (b == -1 && buffer.size() == 0) {
            return null;
        }
        return buffer.toString(StandardCharsets.US_ASCII.name());
    }

    private static DataSpec createDataSpec(final String url,
                                           final long position,
                                           final long length,
                                           final Map<String, String> headers,
                                           final int flags) {
        final Uri uri = mock(Uri.class);
        when(uri.toString()).thenReturn(url);
        return new DataSpec.Builder()
                .setUri(uri)
                .setPosition(position)
                .setLength(length)
                .setHttpRequestHeaders(headers)
                .setFlags(flags)
                .build();
    }

    private static HttpURLConnection getConnection(final YoutubeHttpDataSource dataSource)
            throws Exception {
        final Field connectionField = YoutubeHttpDataSource.class.getDeclaredField("connection");
        connectionField.setAccessible(true);
        return (HttpURLConnection) connectionField.get(dataSource);
    }

    private static String readAll(final YoutubeHttpDataSource dataSource) throws IOException {
        final byte[] buffer = new byte[64];
        final int read = dataSource.read(buffer, 0, buffer.length);
        return new String(buffer, 0, read, StandardCharsets.UTF_8);
    }

    @Test
    public void testPostHeadersTimeoutsAndFollowRedirects() throws Exception {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .setDefaultRequestProperties(Map.of(
                        "X-Default", "default-val",
                        "X-Override", "from-default"))
                .createDataSource();
        dataSource.setRequestProperty("X-Instance", "instance-val");
        dataSource.setRequestProperty("X-Override", "from-instance");

        final DataSpec dataSpec = createDataSpec(
                baseUrl + "/videoplayback?id=123",
                0,
                RESPONSE_PAYLOAD.length,
                Map.of("X-Spec", "spec-val"),
                0);

        try {
            dataSource.open(dataSpec);

            final HttpURLConnection connection = getConnection(dataSource);
            assertEquals(DEFAULT_CONNECT_TIMEOUT_MILLIS, connection.getConnectTimeout());
            assertEquals(DEFAULT_READ_TIMEOUT_MILLIS, connection.getReadTimeout());
            assertTrue(connection.getInstanceFollowRedirects());
            assertEquals(HttpURLConnection.HTTP_OK, dataSource.getResponseCode());
            assertEquals("ok-payload", readAll(dataSource));
        } finally {
            dataSource.close();
        }

        assertEquals(1, capturedRequests.size());
        final CapturedRequest request = capturedRequests.get(0);
        assertEquals("POST", request.method);
        assertArrayEquals(EXPECTED_POST_BODY, request.body);
        assertEquals("trailers", request.header(HttpHeaders.TE));
        assertEquals(DownloaderImpl.USER_AGENT, request.header(HttpHeaders.USER_AGENT));
        assertEquals("identity", request.header(HttpHeaders.ACCEPT_ENCODING));
        assertEquals("default-val", request.header("X-Default"));
        assertEquals("instance-val", request.header("X-Instance"));
        assertEquals("from-instance", request.header("X-Override"));
        assertEquals("spec-val", request.header("X-Spec"));
    }

    @Test
    public void testRnParameterAppendedAndIncremented() throws IOException {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .setRnParameterEnabled(true)
                .createDataSource();

        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=1", 0, RESPONSE_PAYLOAD.length,
                Collections.emptyMap(), 0));
        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=2", 0, RESPONSE_PAYLOAD.length,
                Collections.emptyMap(), 0));
        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=3&rn=42", 0, RESPONSE_PAYLOAD.length,
                Collections.emptyMap(), 0));
        openAndClose(dataSource, createDataSpec(
                baseUrl + "/other?id=4", 0, RESPONSE_PAYLOAD.length,
                Collections.emptyMap(), 0));

        assertEquals(4, capturedRequests.size());
        assertEquals("/videoplayback?id=1&rn=0", capturedRequests.get(0).requestUri);
        assertEquals("/videoplayback?id=2&rn=1", capturedRequests.get(1).requestUri);
        assertEquals("/videoplayback?id=3&rn=42", capturedRequests.get(2).requestUri);
        assertEquals("/other?id=4", capturedRequests.get(3).requestUri);
    }

    @Test
    public void testRangeParameterEnabledReplacesRangeHeader() throws IOException {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .setRangeParameterEnabled(true)
                .createDataSource();

        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=1", 10, 20, Collections.emptyMap(), 0));

        assertEquals(1, capturedRequests.size());
        final CapturedRequest request = capturedRequests.get(0);
        assertEquals("/videoplayback?id=1&range=10-29", request.requestUri);
        assertNull(request.header(HttpHeaders.RANGE));
    }

    @Test
    public void testRangeHeaderSentWhenRangeParameterDisabled() throws IOException {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .setRangeParameterEnabled(false)
                .createDataSource();

        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=1", 10, 20, Collections.emptyMap(), 0));

        assertEquals(1, capturedRequests.size());
        final CapturedRequest request = capturedRequests.get(0);
        assertFalse(request.requestUri.contains("&range="));
        assertEquals("bytes=10-29", request.header(HttpHeaders.RANGE));
    }

    @Test
    public void testWebStreamingHeadersApplied() throws IOException {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .createDataSource();

        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=1&c=WEB&foo=bar", 0, RESPONSE_PAYLOAD.length,
                Collections.emptyMap(), DataSpec.FLAG_ALLOW_GZIP));

        assertEquals(1, capturedRequests.size());
        final CapturedRequest request = capturedRequests.get(0);
        // OpenJDK's HttpURLConnection strips Origin and Sec-Fetch-* unless
        // sun.net.http.allowRestrictedHeaders is enabled; Referer confirms the
        // isWebStreamingUrl branch ran.
        assertEquals("https://www.youtube.com", request.header(HttpHeaders.REFERER));
        assertEquals("gzip", request.header(HttpHeaders.ACCEPT_ENCODING));
    }

    @Test
    public void testVisionOsUserAgentApplied() throws IOException {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .createDataSource();

        openAndClose(dataSource, createDataSpec(
                baseUrl + "/videoplayback?id=1&c=VISIONOS", 0, RESPONSE_PAYLOAD.length,
                Collections.emptyMap(), 0));

        assertEquals(1, capturedRequests.size());
        final CapturedRequest request = capturedRequests.get(0);
        assertEquals(YoutubeParsingHelper.getVisionOsUserAgent(null),
                request.header(HttpHeaders.USER_AGENT));
    }

    @Test
    public void testNon2xxResponseThrowsInvalidResponseCodeException() throws IOException {
        final YoutubeHttpDataSource dataSource = new YoutubeHttpDataSource.Factory()
                .createDataSource();

        final DataSpec dataSpec = createDataSpec(
                baseUrl + "/not-found", 0, RESPONSE_PAYLOAD.length, Collections.emptyMap(), 0);

        try {
            dataSource.open(dataSpec);
            throw new AssertionError("Expected InvalidResponseCodeException");
        } catch (final HttpDataSource.InvalidResponseCodeException e) {
            assertEquals(HttpURLConnection.HTTP_NOT_FOUND, e.responseCode);
        } finally {
            dataSource.close();
        }
    }

    private static void openAndClose(final YoutubeHttpDataSource dataSource,
                                     final DataSpec dataSpec) throws IOException {
        try {
            dataSource.open(dataSpec);
        } finally {
            dataSource.close();
        }
    }
}
