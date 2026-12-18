package org.schabi.newpipe.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.BuildConfig;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Enumeration;
import java.util.Locale;

/*
 * McpControl.java is part of FlipPipe, a fork of NewPipe.
 *
 * FlipPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

/**
 * FlipPipe MCP controls (Joe's Dec 18, 2026 request): an opt-in
 * diagnostics and remote-control bridge so Pyn can check what the
 * app is doing on Joe's phone instead of guessing.
 *
 * Safety shape, deliberately narrow:
 * - Off by default. Nothing runs until Joe turns it on in
 *   Settings -> MCP controls, and the settings screen always shows
 *   whether it is on, the address, and the pairing code.
 * - The event log records app-internal state only (screen changes,
 *   search lifecycle, key handling in search, errors, crashes).
 *   No credentials, no session data, no message content.
 * - The local HTTP server only listens while the toggle is on,
 *   requires the pairing code shown on Joe's screen for every
 *   request, and only accepts FlipPipe-internal actions
 *   (open search, run a search, Back, play/pause). It cannot
 *   control the device outside FlipPipe.
 */
public final class McpControl {
    public static final String PREF_ENABLED = "mcp_controls_enabled";
    public static final int PORT = 18784;
    private static final String PREF_EVENTS = "mcp_control_events";
    private static final int MAX_EVENTS = 200;
    private static final int MAX_FAILED_CODES = 5;
    private static final long LOCKOUT_MS = 60_000;
    private static final int MAX_BODY_CHARS = 65_536;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();

    private static Context appContext;
    private static CommandHandler commandHandler;
    private static ServerSocket serverSocket;
    private static Thread serverThread;
    private static String pairingCode = "";
    private static String currentScreen = "unknown";
    private static String lastError = "";
    private static int failedCodes;
    private static long lockedUntilMs;

    private McpControl() {
    }

    /**
     * Receives remote actions on the main thread. Implemented by
     * MainActivity, the only surface commands may drive.
     */
    public interface CommandHandler {
        /**
         * Runs one command.
         *
         * @param action open_search, search, back or play_pause
         * @param query  search text for the search action, else empty
         * @return short human-readable result
         */
        String onMcpCommand(String action, String query);
    }

    /**
     * Wires the bridge up. Safe to call repeatedly.
     *
     * @param context any context; the application context is kept
     */
    public static synchronized void init(final Context context) {
        if (appContext == null) {
            appContext = context.getApplicationContext();
            loadEvents();
            installCrashRecorder();
        }
        if (isEnabled()) {
            startServer();
        }
    }

    /**
     * @return true when Joe has turned MCP controls on in settings
     */
    public static boolean isEnabled() {
        return appContext != null && PreferenceManager
                .getDefaultSharedPreferences(appContext)
                .getBoolean(PREF_ENABLED, false);
    }

    /**
     * Turns the bridge on or off, starting or stopping the server.
     * A fresh pairing code is minted on every enable, so an old
     * code stops working as soon as the toggle cycles.
     *
     * @param enabled the new toggle state
     */
    public static synchronized void setEnabled(final boolean enabled) {
        if (appContext == null) {
            return;
        }
        PreferenceManager.getDefaultSharedPreferences(appContext)
                .edit().putBoolean(PREF_ENABLED, enabled).apply();
        if (enabled) {
            pairingCode = newPairingCode();
            failedCodes = 0;
            lockedUntilMs = 0;
            startServer();
            log("mcp", "controls enabled, pairing code issued");
        } else {
            stopServer();
            pairingCode = "";
            log("mcp", "controls disabled");
        }
    }

    /**
     * @return the current pairing code, empty while disabled
     */
    public static String getPairingCode() {
        return pairingCode;
    }

    /**
     * Registers the activity that executes remote actions.
     *
     * @param handler the handler, or null when it goes away
     */
    public static synchronized void setCommandHandler(final CommandHandler handler) {
        commandHandler = handler;
    }

    /**
     * Records the visible screen for status readouts.
     *
     * @param screen short screen name, e.g. the fragment class
     */
    public static void setCurrentScreen(final String screen) {
        if (!screen.equals(currentScreen)) {
            currentScreen = screen;
            log("screen", screen);
        }
    }

    /**
     * Records one diagnostics event. Kept in memory and persisted
     * (capped) so the log survives the crash-restart cycle it is
     * meant to diagnose.
     *
     * @param area short area tag, e.g. search, screen, crash
     * @param detail what happened, no user content beyond queries
     *               Joe himself typed into FlipPipe search
     */
    public static synchronized void log(final String area, final String detail) {
        final String stamp = new SimpleDateFormat("HH:mm:ss", Locale.US)
                .format(new Date());
        EVENTS.addLast(stamp + " " + area + ": " + detail);
        while (EVENTS.size() > MAX_EVENTS) {
            EVENTS.removeFirst();
        }
        if ("error".equals(area) || "crash".equals(area)) {
            lastError = stamp + " " + detail;
        }
        persistEvents();
    }

    /**
     * @return the recorded events, oldest first, one per line
     */
    public static synchronized String eventsText() {
        return String.join("\n", EVENTS);
    }

    /**
     * Clears the recorded events.
     */
    public static synchronized void clearEvents() {
        EVENTS.clear();
        lastError = "";
        persistEvents();
    }

    /**
     * @return one-line status for the settings screen
     */
    public static String statusLine() {
        if (!isEnabled()) {
            return "Off. FlipPipe records diagnostics locally; "
                    + "nothing listens and nothing is sent anywhere.";
        }
        return "On. Address http://" + localAddress() + ":" + PORT
                + "  Pairing code " + pairingCode
                + "  Screen " + currentScreen
                + "  Version " + BuildConfig.VERSION_NAME;
    }

    private static void loadEvents() {
        final String saved = PreferenceManager
                .getDefaultSharedPreferences(appContext)
                .getString(PREF_EVENTS, "");
        if (saved != null && !saved.isEmpty()) {
            for (final String line : saved.split("\n")) {
                EVENTS.addLast(line);
            }
        }
    }

    private static void persistEvents() {
        if (appContext == null) {
            return;
        }
        final SharedPreferences prefs = PreferenceManager
                .getDefaultSharedPreferences(appContext);
        prefs.edit().putString(PREF_EVENTS, String.join("\n", EVENTS)).apply();
    }

    private static void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            log("crash", error.getClass().getSimpleName()
                    + ": " + String.valueOf(error.getMessage()));
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }

    private static String localAddress() {
        try {
            final Enumeration<NetworkInterface> interfaces =
                    NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                final Enumeration<InetAddress> addresses =
                        interfaces.nextElement().getInetAddresses();
                while (addresses.hasMoreElements()) {
                    final InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address
                            && !address.isLoopbackAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (final Exception ignored) {
            // fall through to the placeholder below
        }
        return "<phone-ip>";
    }

    private static synchronized void startServer() {
        if (serverThread != null && serverThread.isAlive()) {
            return;
        }
        if (pairingCode.isEmpty()) {
            pairingCode = newPairingCode();
        }
        serverThread = new Thread(() -> {
            try {
                serverSocket = new ServerSocket(PORT);
                while (!serverSocket.isClosed()) {
                    final Socket client = serverSocket.accept();
                    new Thread(() -> handleClient(client)).start();
                }
            } catch (final Exception e) {
                log("mcp", "server stopped: " + e.getMessage());
            }
        }, "flippipe-mcp");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    private static synchronized void stopServer() {
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (final Exception ignored) {
            // already closed
        }
        serverSocket = null;
        serverThread = null;
    }

    private static String newPairingCode() {
        return String.format(Locale.US, "%06d",
                SECURE_RANDOM.nextInt(1000000));
    }

    /**
     * Checks a presented pairing code in constant time. Repeated
     * wrong codes lock the bridge out for a minute, so the 6-digit
     * code cannot be brute-forced over the LAN at request speed;
     * a correct code (or cycling the toggle) clears the count.
     *
     * @param code the code from the request header
     * @return true when the request may proceed
     */
    private static synchronized boolean codeAccepted(final String code) {
        if (!isEnabled() || pairingCode.isEmpty()) {
            return false;
        }
        if (System.currentTimeMillis() < lockedUntilMs) {
            return false;
        }
        final boolean matches = MessageDigest.isEqual(
                pairingCode.getBytes(StandardCharsets.UTF_8),
                code.getBytes(StandardCharsets.UTF_8));
        if (matches) {
            failedCodes = 0;
            return true;
        }
        failedCodes++;
        log("mcp", "rejected request with wrong pairing code ("
                + failedCodes + "/" + MAX_FAILED_CODES + ")");
        if (failedCodes >= MAX_FAILED_CODES) {
            lockedUntilMs = System.currentTimeMillis() + LOCKOUT_MS;
            failedCodes = 0;
            log("mcp", "pairing locked for 60s after repeated "
                    + "wrong codes");
        }
        return false;
    }

    private static void handleClient(final Socket client) {
        try (Socket socket = client;
             BufferedInputStream in = new BufferedInputStream(
                     socket.getInputStream());
             OutputStream out = socket.getOutputStream()) {
            socket.setSoTimeout(10_000);
            final String requestLine = readLine(in);
            if (requestLine == null) {
                return;
            }
            final String[] parts = requestLine.split(" ");
            final String method = parts.length > 0 ? parts[0] : "";
            final String path = parts.length > 1 ? parts[1] : "/";
            int contentLength = 0;
            String code = "";
            String line = readLine(in);
            while (line != null && !line.isEmpty()) {
                final String lower = line.toLowerCase(Locale.US);
                if (lower.startsWith("content-length:")) {
                    try {
                        contentLength = Integer.parseInt(line
                                .substring("content-length:".length()).trim());
                    } catch (final NumberFormatException e) {
                        respond(out, 400, "{\"error\":\"bad content-length\"}");
                        return;
                    }
                } else if (lower.startsWith("x-pairing-code:")) {
                    code = line.substring("x-pairing-code:".length()).trim();
                }
                line = readLine(in);
            }
            if (contentLength < 0 || contentLength > MAX_BODY_CHARS) {
                respond(out, 413, "{\"error\":\"request too large\"}");
                return;
            }
            // Content-Length counts bytes, not chars: read exactly
            // that many bytes and decode UTF-8, so a search query
            // with non-ASCII text does not hang waiting for chars
            // that will never arrive.
            final byte[] bodyBytes = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                final int n = in.read(bodyBytes, read, contentLength - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            final String body = new String(bodyBytes, 0, read,
                    StandardCharsets.UTF_8);
            if (!codeAccepted(code)) {
                respond(out, 403, "{\"error\":\"pairing code required\"}");
                return;
            }
            if ("GET".equals(method) && path.startsWith("/status")) {
                respond(out, 200, statusJson());
            } else if ("GET".equals(method) && path.startsWith("/events")) {
                respond(out, 200, eventsJson());
            } else if ("POST".equals(method) && path.startsWith("/command")) {
                final JSONObject request = new JSONObject(body);
                final String action = request.optString("action", "");
                final String query = request.optString("query", "");
                respond(out, 200, runCommand(action, query));
            } else {
                respond(out, 404, "{\"error\":\"unknown path\"}");
            }
        } catch (final Exception e) {
            log("mcp", "request failed: " + e.getMessage());
        }
    }

    private static String runCommand(final String action, final String query) {
        log("mcp", "command " + action
                + (query.isEmpty() ? "" : " \"" + query + "\""));
        final CommandHandler handler = commandHandler;
        if (handler == null) {
            return "{\"error\":\"FlipPipe main screen is not open\"}";
        }
        final String[] result = {"queued"};
        final boolean[] done = {false};
        final Object lock = new Object();
        new Handler(Looper.getMainLooper()).post(() -> {
            final String outcome = handler.onMcpCommand(action, query);
            synchronized (lock) {
                result[0] = outcome;
                done[0] = true;
                lock.notifyAll();
            }
        });
        synchronized (lock) {
            // The handler may finish before this wait starts; only
            // wait while it genuinely has not run yet, so a fast
            // command does not stall the full timeout.
            final long deadline = System.currentTimeMillis() + 5000;
            while (!done[0]) {
                final long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    break;
                }
                try {
                    lock.wait(remaining);
                } catch (final InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        try {
            return new JSONObject()
                    .put("action", action)
                    .put("result", result[0])
                    .toString();
        } catch (final Exception e) {
            return "{\"result\":\"done\"}";
        }
    }

    private static String statusJson() throws Exception {
        return new JSONObject()
                .put("app", "FlipPipe")
                .put("version", BuildConfig.VERSION_NAME)
                .put("versionCode", BuildConfig.VERSION_CODE)
                .put("screen", currentScreen)
                .put("lastError", lastError)
                .put("events", EVENTS.size())
                .put("pairingLocked",
                        System.currentTimeMillis() < lockedUntilMs)
                .toString();
    }

    private static String eventsJson() throws Exception {
        final JSONArray array = new JSONArray();
        synchronized (McpControl.class) {
            for (final String event : EVENTS) {
                array.put(event);
            }
        }
        return new JSONObject().put("events", array).toString();
    }

    private static String readLine(final InputStream in) throws Exception {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int ch = in.read();
        if (ch < 0) {
            return null;
        }
        while (ch >= 0 && ch != '\n') {
            if (ch != '\r') {
                buffer.write(ch);
            }
            ch = in.read();
        }
        return buffer.toString(StandardCharsets.UTF_8.name());
    }

    private static void respond(final OutputStream out, final int status,
                                final String json) throws Exception {
        final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        final String reason;
        switch (status) {
            case 400:
                reason = "Bad Request";
                break;
            case 403:
                reason = "Forbidden";
                break;
            case 404:
                reason = "Not Found";
                break;
            case 413:
                reason = "Payload Too Large";
                break;
            default:
                reason = "OK";
                break;
        }
        final String head = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }
}
