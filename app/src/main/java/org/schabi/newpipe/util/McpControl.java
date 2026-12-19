package org.schabi.newpipe.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.PreferenceManager;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.BuildConfig;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Enumeration;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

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
 * - Internet relay (Joe, Dec 18, 2026: phone-only, reachable from
 *   anywhere, no PC): while the toggle is on, FlipPipe dials OUT
 *   over wss to the relay room minted for this enable. One press
 *   on the connection-block setting copies the block (relay
 *   address + token) Joe pastes to any agent. Fresh room and
 *   tokens per enable; toggling off revokes the block. The room
 *   and tokens persist in app-private preferences while the
 *   toggle stays on, so the copied block survives an app restart
 *   (including the crash-restart cycle this bridge exists to
 *   diagnose); toggling off clears them.
 */
public final class McpControl {
    public static final String PREF_ENABLED = "mcp_controls_enabled";
    public static final int PORT = 18784;
    private static final String PREF_EVENTS = "mcp_control_events";
    private static final String PREF_RELAY_ROOM = "mcp_relay_room";
    private static final String PREF_RELAY_APP_TOKEN = "mcp_relay_app_token";
    private static final String PREF_RELAY_CLIENT_TOKEN =
            "mcp_relay_client_token";
    private static final int MAX_EVENTS = 200;
    private static final int MAX_EVENT_DETAIL_CHARS = 300;
    private static final int MAX_FAILED_CODES = 5;
    private static final long LOCKOUT_MS = 60_000;
    private static final int MAX_BODY_CHARS = 65_536;
    private static final int MAX_LINE_CHARS = 8_192;
    private static final int MAX_HEADER_LINES = 64;
    private static final int MAX_LAN_CLIENTS = 4;
    private static final long REQUEST_READ_DEADLINE_MS = 15_000;
    private static final long SERVER_RESTART_MS = 15_000;
    private static final long SERVER_RESTART_MAX_MS = 120_000;
    private static final Semaphore LAN_CLIENT_SLOTS =
            new Semaphore(MAX_LAN_CLIENTS);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String RELAY_BASE =
            "wss://linkpoint-mcp-relay.kalaeon.workers.dev/relay/";
    private static final long RELAY_RECONNECT_MS = 15_000;
    private static final long RELAY_RECONNECT_MAX_MS = 120_000;
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();

    private static Context appContext;
    // Written on the main thread (activity resume/pause), read on
    // the LAN and relay threads in runCommand: volatile so a
    // pause that unregisters the handler is actually seen there.
    private static volatile CommandHandler commandHandler;
    private static ServerSocket serverSocket;
    private static Thread serverThread;
    // Bumped on every server stop. The bind happens on the server
    // thread, so a quick off (or off/on) can land before that
    // thread runs; the generation tells a stale thread its socket
    // must never go live.
    private static int serverGeneration;
    private static long serverRestartMs = SERVER_RESTART_MS;
    private static String pairingCode = "";
    private static volatile String currentScreen = "unknown";
    private static volatile String lastError = "";
    private static int failedCodes;
    private static long lockedUntilMs;
    private static String relayRoom = "";
    private static String relayAppToken = "";
    private static String relayClientToken = "";
    private static WebSocket relaySocket;
    private static volatile boolean relayConnected;
    private static long relayReconnectMs = RELAY_RECONNECT_MS;
    private static final Handler MAIN_HANDLER =
            new Handler(Looper.getMainLooper());
    private static final Runnable RELAY_RECONNECT = McpControl::startRelay;
    // One client for every relay (re)connect: a fresh OkHttpClient
    // per attempt leaks its dispatcher threads for the life of the
    // process, which adds up fast on Go hardware with backoff
    // reconnects running for hours.
    private static final OkHttpClient RELAY_CLIENT =
            new OkHttpClient.Builder()
                    .pingInterval(25, TimeUnit.SECONDS)
                    .build();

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
            if (relayRoom.isEmpty()) {
                // Reuse the room/tokens minted for this enable so a
                // connection block Joe already copied keeps working
                // across an app restart; mint only when none saved.
                final SharedPreferences prefs = PreferenceManager
                        .getDefaultSharedPreferences(appContext);
                relayRoom = prefs.getString(PREF_RELAY_ROOM, "");
                relayAppToken = prefs.getString(PREF_RELAY_APP_TOKEN, "");
                relayClientToken =
                        prefs.getString(PREF_RELAY_CLIENT_TOKEN, "");
                if (relayRoom.isEmpty() || relayAppToken.isEmpty()
                        || relayClientToken.isEmpty()) {
                    mintRelayTokens();
                }
            }
            startServer();
            startRelay();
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
        // Commit, never apply: these writes decide whether a
        // copied connection block is live. An async write lost to
        // a crash could resurrect a revoked block on restart
        // (toggle-off) or strand a copied block whose room/tokens
        // never reached disk (toggle-on, via mintRelayTokens).
        if (enabled) {
            PreferenceManager.getDefaultSharedPreferences(appContext)
                    .edit().putBoolean(PREF_ENABLED, true).commit();
            // Stop any socket from a previous enable first, so the
            // fresh room below is the one actually connected.
            stopRelay();
            pairingCode = newPairingCode();
            failedCodes = 0;
            lockedUntilMs = 0;
            relayReconnectMs = RELAY_RECONNECT_MS;
            serverRestartMs = SERVER_RESTART_MS;
            mintRelayTokens();
            startServer();
            startRelay();
            log("mcp", "controls enabled, pairing code issued");
        } else {
            // Revoke on disk first, in one commit, before stopping
            // anything: a crash mid-teardown must not leave the
            // toggle on with the old tokens saved for restart.
            PreferenceManager.getDefaultSharedPreferences(appContext)
                    .edit()
                    .putBoolean(PREF_ENABLED, false)
                    .remove(PREF_RELAY_ROOM)
                    .remove(PREF_RELAY_APP_TOKEN)
                    .remove(PREF_RELAY_CLIENT_TOKEN)
                    .commit();
            stopRelay();
            stopServer();
            pairingCode = "";
            relayRoom = "";
            relayAppToken = "";
            relayClientToken = "";
            log("mcp", "controls disabled, connection block revoked");
        }
    }

    /**
     * @return the current pairing code, empty while disabled
     */
    public static synchronized String getPairingCode() {
        return pairingCode;
    }

    /**
     * The one copyable block Joe pastes to any agent. Carries the
     * internet relay address and the token for this enable only;
     * toggling MCP controls off revokes it.
     *
     * @return the block, or an explanation while disabled
     */
    // Synchronized with setEnabled/mintRelayTokens: the room and
    // token in one copied block must come from the same enable,
    // never an old room paired with a fresh token (or the reverse)
    // when Joe copies while the toggle is cycling.
    public static synchronized String connectionBlock() {
        if (!isEnabled() || relayRoom.isEmpty()) {
            return "MCP controls are off. Turn them on above, then "
                    + "press here to copy the connection block.";
        }
        return "MCP connection \u2014 FlipPipe " + BuildConfig.VERSION_NAME
                + "\nRelay: " + RELAY_BASE + relayRoom
                + "\nToken: " + relayClientToken
                + "\nProtocol: MCP JSON-RPC 2.0 over WebSocket. Connect "
                + "with ?role=client and Authorization: Bearer <Token>. "
                + "Valid only while MCP controls are switched on in "
                + "FlipPipe on Joe's phone; switching off revokes it.";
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
     * Unregisters the activity that executes remote actions, but
     * only if it is still the registered one: a recreated activity
     * resumes (and registers) before the old instance pauses, and
     * the old instance must not unregister its replacement.
     *
     * @param handler the handler going away
     */
    public static synchronized void clearCommandHandler(
            final CommandHandler handler) {
        if (commandHandler == handler) {
            commandHandler = null;
        }
    }

    /**
     * Records the visible screen for status readouts.
     *
     * @param screen short screen name, e.g. the fragment class
     */
    public static synchronized void setCurrentScreen(final String screen) {
        if (screen != null && !screen.equals(currentScreen)) {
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
        // Events persist one per line; a newline inside a detail
        // (an error message, a typed query) would reload as extra
        // phantom events and push real ones out of the cap.
        // Cap the length too: a command query or error message can
        // run to tens of kilobytes, and every log call rewrites
        // the whole joined log to preferences - one huge entry
        // would bloat that write (and every events readout) for
        // the life of the log on Go hardware.
        String clean = detail == null ? ""
                : detail.replace('\n', ' ').replace('\r', ' ');
        if (clean.length() > MAX_EVENT_DETAIL_CHARS) {
            clean = clean.substring(0, MAX_EVENT_DETAIL_CHARS)
                    + "\u2026";
        }
        EVENTS.addLast(stamp + " " + area + ": " + clean);
        while (EVENTS.size() > MAX_EVENTS) {
            EVENTS.removeFirst();
        }
        if ("error".equals(area) || "crash".equals(area)) {
            lastError = stamp + " " + clean;
        }
        // A crash event must reach disk before the process dies:
        // apply() writes asynchronously and the entry this log
        // exists to keep is the one most likely to be lost.
        persistEvents("crash".equals(area));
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
        persistEvents(false);
    }

    /**
     * @return one-line status for the settings screen
     */
    // Synchronized so the relay state, screen and pairing code in
    // one status line are a single snapshot, not fields read
    // either side of a toggle.
    public static synchronized String statusLine() {
        if (!isEnabled()) {
            return "Off. FlipPipe records diagnostics locally; "
                    + "nothing listens and nothing is sent anywhere.";
        }
        return "On. Internet relay "
                + (relayConnected ? "connected" : "connecting\u2026")
                + "  Screen " + currentScreen
                + "  Version " + BuildConfig.VERSION_NAME
                + "  (Local fallback http://" + localAddress() + ":" + PORT
                + " pairing code " + pairingCode + ")";
    }


    private static void mintRelayTokens() {
        relayRoom = newToken(18);
        relayAppToken = newToken(32);
        relayClientToken = newToken(32);
        // Synchronous for the same reason as setEnabled: the
        // block Joe copies must be the block that survives a
        // restart, even one seconds after enabling.
        PreferenceManager.getDefaultSharedPreferences(appContext)
                .edit()
                .putString(PREF_RELAY_ROOM, relayRoom)
                .putString(PREF_RELAY_APP_TOKEN, relayAppToken)
                .putString(PREF_RELAY_CLIENT_TOKEN, relayClientToken)
                .commit();
    }

    private static String newToken(final int bytes) {
        final byte[] raw = new byte[bytes];
        SECURE_RANDOM.nextBytes(raw);
        return android.util.Base64.encodeToString(raw,
                android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP
                        | android.util.Base64.NO_PADDING);
    }

    private static String sha256Hex(final String text) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            final StringBuilder hex = new StringBuilder();
            for (final byte b : digest) {
                hex.append(String.format(Locale.US, "%02x", b));
            }
            return hex.toString();
        } catch (final Exception e) {
            return "";
        }
    }

    private static synchronized void startRelay() {
        if (!isEnabled() || relayRoom.isEmpty() || relaySocket != null) {
            return;
        }
        final Request request = new Request.Builder()
                .url(RELAY_BASE + relayRoom + "?role=app")
                .header("Authorization", "Bearer " + relayAppToken)
                .header("X-MCP-Client-Token-Hash",
                        sha256Hex(relayClientToken))
                .build();
        relaySocket = RELAY_CLIENT.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(final WebSocket webSocket,
                               final Response response) {
                synchronized (McpControl.class) {
                    // A socket replaced by a re-enable must not
                    // report the new connection as live.
                    if (relaySocket != webSocket) {
                        return;
                    }
                    relayConnected = true;
                    relayReconnectMs = RELAY_RECONNECT_MS;
                }
                log("mcp", "internet relay connected");
            }

            @Override
            public void onMessage(final WebSocket webSocket,
                                  final String text) {
                synchronized (McpControl.class) {
                    if (relaySocket != webSocket) {
                        return;
                    }
                }
                handleRelayFrame(webSocket, text);
            }

            @Override
            public void onClosing(final WebSocket webSocket, final int code,
                                  final String reason) {
                // The relay asked to close (worker restart, room
                // expiry): echo the close frame to complete the
                // handshake. Without this, onClosed never fires,
                // the dead socket stays in relaySocket marked
                // connected, and no reconnect is ever scheduled -
                // the bridge would look live while reaching nobody.
                webSocket.close(code, reason);
                relayGone(webSocket, "closed by relay " + code);
            }

            @Override
            public void onClosed(final WebSocket webSocket, final int code,
                                 final String reason) {
                relayGone(webSocket, "closed " + code);
            }

            @Override
            public void onFailure(final WebSocket webSocket,
                                  final Throwable error,
                                  final Response response) {
                relayGone(webSocket, "failed: " + describe(error));
            }
        });
    }

    private static synchronized void relayGone(final WebSocket webSocket,
                                               final String why) {
        if (relaySocket != webSocket) {
            return;
        }
        relaySocket = null;
        relayConnected = false;
        if (isEnabled()) {
            // Back off on repeated failures (15s doubling to a
            // 2-minute cap, reset on connect) so a dead network
            // does not drain the battery or flood the event log.
            final long delayMs = relayReconnectMs;
            relayReconnectMs = Math.min(relayReconnectMs * 2,
                    RELAY_RECONNECT_MAX_MS);
            log("mcp", "internet relay " + why + ", retrying in "
                    + (delayMs / 1000) + "s");
            MAIN_HANDLER.removeCallbacks(RELAY_RECONNECT);
            MAIN_HANDLER.postDelayed(RELAY_RECONNECT, delayMs);
        }
    }

    private static synchronized void stopRelay() {
        MAIN_HANDLER.removeCallbacks(RELAY_RECONNECT);
        if (relaySocket != null) {
            try {
                relaySocket.send("{\"type\":\"mcp_revoke\"}");
            } catch (final Exception ignored) {
                // socket already gone; fresh room next enable anyway
            }
            relaySocket.close(1000, "mcp controls off");
            relaySocket = null;
        }
        relayConnected = false;
    }

    private static void handleRelayFrame(final WebSocket webSocket,
                                         final String text) {
        if (text.length() > MAX_BODY_CHARS) {
            log("mcp", "relay frame too large, dropped");
            return;
        }
        try {
            final JSONObject frame = new JSONObject(text);
            if (!"2.0".equals(frame.optString("jsonrpc"))) {
                return;
            }
            final Object id = frame.opt("id");
            if (id == null) {
                return;
            }
            final String method = frame.optString("method", "");
            final JSONObject params = frame.optJSONObject("params");
            final JSONObject reply = new JSONObject()
                    .put("jsonrpc", "2.0").put("id", id);
            try {
                reply.put("result", relayResult(method, params, webSocket));
            } catch (final Exception e) {
                reply.put("error", new JSONObject()
                        .put("code", -32602)
                        .put("message", String.valueOf(e.getMessage())));
            }
            synchronized (McpControl.class) {
                if (relaySocket != webSocket || !isEnabled()) {
                    // Joe switched controls off (or cycled them, so
                    // this socket is a revoked enable's) while the
                    // frame was being answered: the reply carries
                    // status/events, so revocation must cover a
                    // frame already in flight, not just new ones.
                    log("mcp", "relay reply dropped, controls are off ("
                            + method + ")");
                    return;
                }
            }
            if (!webSocket.send(reply.toString())) {
                // send() returns false when the socket is already
                // closing; without this the caller just times out
                // and the log shows a clean frame, hiding why.
                log("mcp", "relay reply could not be sent ("
                        + method + ")");
            }
        } catch (final Exception e) {
            log("mcp", "relay frame failed: " + describe(e));
        }
    }

    private static JSONObject relayResult(final String method,
                                          final JSONObject params,
                                          final WebSocket webSocket)
            throws Exception {
        switch (method) {
            case "initialize":
                return new JSONObject()
                        .put("protocolVersion", "2024-11-05")
                        .put("capabilities", new JSONObject()
                                .put("tools", new JSONObject()))
                        .put("serverInfo", new JSONObject()
                                .put("name", "FlipPipe")
                                .put("version", BuildConfig.VERSION_NAME));
            case "ping":
                return new JSONObject();
            case "tools/list":
                return new JSONObject().put("tools", relayTools());
            case "tools/call":
                return relayToolCall(params, webSocket);
            default:
                throw new IllegalArgumentException(
                        "unknown method " + method);
        }
    }

    private static JSONArray relayTools() throws Exception {
        final JSONArray tools = new JSONArray();
        tools.put(tool("flippipe_status",
                "FlipPipe version, current screen, last error, "
                        + "event count", new JSONObject()));
        tools.put(tool("flippipe_events",
                "Recent FlipPipe diagnostics events (screen, search, "
                        + "error, crash)", new JSONObject()));
        final JSONObject commandProps = new JSONObject()
                .put("action", new JSONObject().put("type", "string")
                        .put("enum", new JSONArray()
                                .put("open_search").put("search")
                                .put("back").put("play_pause")))
                .put("query", new JSONObject().put("type", "string"));
        tools.put(tool("flippipe_command",
                "Drive FlipPipe itself: open_search, search (with "
                        + "query), back, or play_pause",
                new JSONObject().put("type", "object")
                        .put("properties", commandProps)
                        .put("required", new JSONArray().put("action"))));
        return tools;
    }

    private static JSONObject tool(final String name,
                                   final String description,
                                   final JSONObject schema)
            throws Exception {
        return new JSONObject().put("name", name)
                .put("description", description)
                .put("inputSchema", schema.length() == 0
                        ? new JSONObject().put("type", "object")
                                .put("properties", new JSONObject())
                        : schema);
    }

    private static JSONObject relayToolCall(final JSONObject params,
                                            final WebSocket webSocket)
            throws Exception {
        final String name = params == null ? "" : params.optString("name");
        final JSONObject args = params == null
                ? null : params.optJSONObject("arguments");
        final String text;
        switch (name) {
            case "flippipe_status":
                text = statusJson();
                break;
            case "flippipe_events":
                text = eventsJson();
                break;
            case "flippipe_command":
                text = runCommand(
                        args == null ? "" : args.optString("action"),
                        args == null ? "" : args.optString("query"),
                        null, webSocket);
                break;
            default:
                throw new IllegalArgumentException("unknown tool " + name);
        }
        return new JSONObject().put("content", new JSONArray()
                .put(new JSONObject().put("type", "text")
                        .put("text", text)));
    }

    // Many network/IO exceptions carry a null message; logging
    // "failed: null" tells Joe (and Pyn reading the log) nothing.
    // Always name the exception type, plus its message when it
    // has one.
    private static String describe(final Throwable error) {
        final String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isEmpty()
                        ? "" : ": " + message);
    }

    private static void loadEvents() {
        final String saved = PreferenceManager
                .getDefaultSharedPreferences(appContext)
                .getString(PREF_EVENTS, "");
        if (saved != null && !saved.isEmpty()) {
            for (final String line : saved.split("\n")) {
                // Logs saved before the detail cap can hold huge
                // lines; trim on load so they stop bloating every
                // persist/readout from the first new event on.
                EVENTS.addLast(line.length() > MAX_EVENT_DETAIL_CHARS + 32
                        ? line.substring(0, MAX_EVENT_DETAIL_CHARS + 32)
                                + "\u2026"
                        : line);
                while (EVENTS.size() > MAX_EVENTS) {
                    EVENTS.removeFirst();
                }
            }
        }
    }

    private static void persistEvents(final boolean sync) {
        if (appContext == null) {
            return;
        }
        final SharedPreferences.Editor editor = PreferenceManager
                .getDefaultSharedPreferences(appContext)
                .edit().putString(PREF_EVENTS, String.join("\n", EVENTS));
        if (sync) {
            editor.commit();
        } else {
            editor.apply();
        }
    }

    private static void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                log("crash", error.getClass().getSimpleName()
                        + ": " + String.valueOf(error.getMessage()));
            } catch (final Exception ignored) {
                // Recording must never replace crash handling: if
                // the log write itself fails (preferences broken,
                // disk full - the states a crash may come from),
                // the previous handler below still has to run so
                // the system reports and restarts as usual.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }

    private static String localAddress() {
        // The first non-loopback IPv4 is not necessarily one a
        // LAN caller can reach: enumeration order can put a VPN
        // tunnel, the cellular interface, or a link-local address
        // ahead of Wi-Fi, and the status line would then hand out
        // a fallback address that reaches nobody. Score every
        // candidate and keep the most LAN-like one instead.
        String best = null;
        int bestScore = Integer.MIN_VALUE;
        try {
            final Enumeration<NetworkInterface> interfaces =
                    NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                final NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                final String name = iface.getName() == null ? ""
                        : iface.getName().toLowerCase(Locale.US);
                final Enumeration<InetAddress> addresses =
                        iface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    final InetAddress address = addresses.nextElement();
                    if (!(address instanceof Inet4Address)
                            || address.isLoopbackAddress()
                            || address.isAnyLocalAddress()) {
                        continue;
                    }
                    int score = 0;
                    if (name.startsWith("wlan") || name.startsWith("ap")
                            || name.startsWith("eth")) {
                        score += 40;
                    }
                    if (address.isSiteLocalAddress()) {
                        score += 20;
                    }
                    if (iface.isVirtual() || name.startsWith("tun")
                            || name.startsWith("ppp")
                            || name.startsWith("rmnet")
                            || name.startsWith("ccmni")) {
                        score -= 40;
                    }
                    if (address.isLinkLocalAddress()) {
                        score -= 20;
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        best = address.getHostAddress();
                    }
                }
            }
        } catch (final Exception ignored) {
            // fall through to the placeholder below
        }
        return best == null ? "<phone-ip>" : best;
    }

    private static synchronized void startServer() {
        if (serverThread != null && serverThread.isAlive()) {
            return;
        }
        if (pairingCode.isEmpty()) {
            pairingCode = newPairingCode();
        }
        final int generation = serverGeneration;
        serverThread = new Thread(() -> {
            try {
                // Reuse-address plus a local reference: toggling off
                // and back on quickly must not fail the bind on the
                // old socket's TIME_WAIT, and the old thread must
                // not read the new socket through the shared field.
                final ServerSocket socket = new ServerSocket();
                socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress(PORT));
                synchronized (McpControl.class) {
                    if (generation != serverGeneration || !isEnabled()) {
                        // Turned off (or cycled) before this thread
                        // got to bind: close instead of listening
                        // while the toggle says off, and never
                        // claim the shared field from a newer
                        // server.
                        socket.close();
                        return;
                    }
                    serverSocket = socket;
                    serverRestartMs = SERVER_RESTART_MS;
                }
                while (!socket.isClosed()) {
                    final Socket client = socket.accept();
                    // Clients are unauthenticated until the pairing
                    // code is read, so cap how many handler threads
                    // a LAN sender can pin on Go hardware; excess
                    // connections are closed at once.
                    if (!LAN_CLIENT_SLOTS.tryAcquire()) {
                        try {
                            client.close();
                        } catch (final Exception ignored) {
                            // already gone
                        }
                        continue;
                    }
                    final Thread clientThread = new Thread(() -> {
                        try {
                            handleClient(client);
                        } finally {
                            LAN_CLIENT_SLOTS.release();
                        }
                    }, "flippipe-mcp-client");
                    clientThread.setDaemon(true);
                    clientThread.start();
                }
            } catch (final Exception e) {
                // An intentional stop closes the socket under
                // accept(); that is the toggle working, not a
                // failure worth an event-log entry.
                synchronized (McpControl.class) {
                    if (generation == serverGeneration && isEnabled()) {
                        // Back off like the relay reconnect (15s
                        // doubling to 2 minutes, reset on a
                        // successful bind) so a port held by
                        // something else does not flood the capped
                        // event log with a failure every 15s.
                        final long delayMs = serverRestartMs;
                        serverRestartMs = Math.min(serverRestartMs * 2,
                                SERVER_RESTART_MAX_MS);
                        log("mcp", "server stopped: " + describe(e)
                                + ", restarting in "
                                + (delayMs / 1000) + "s");
                        // A bind failure (port still held by the
                        // previous enable) or a transient accept
                        // error must not kill the local fallback
                        // for the rest of the enable while the
                        // status line still says On. Retry after
                        // a delay, never in a tight loop; the
                        // generation check at fire time keeps a
                        // retry queued by a revoked enable from
                        // resurrecting a server after Joe cycled
                        // the toggle (the fresh enable starts its
                        // own).
                        MAIN_HANDLER.postDelayed(() -> {
                            synchronized (McpControl.class) {
                                if (generation == serverGeneration
                                        && isEnabled()) {
                                    startServer();
                                }
                            }
                        }, delayMs);
                    }
                }
            }
        }, "flippipe-mcp");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    private static synchronized void stopServer() {
        serverGeneration++;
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
     * @return the pairing code this request was accepted under,
     *         or null when it may not proceed; the caller compares
     *         it again before replying, so a reply built while Joe
     *         switched controls off (or cycled them, minting a
     *         fresh code) is dropped instead of sent
     */
    private static synchronized String codeAccepted(final String code) {
        if (!isEnabled() || pairingCode.isEmpty()) {
            return null;
        }
        if (System.currentTimeMillis() < lockedUntilMs) {
            return null;
        }
        if (code.isEmpty()) {
            // No code presented at all is not a wrong guess: a
            // port scan or a browser wandering onto this port
            // sends headerless requests, and counting those
            // toward the lockout would let any LAN device lock
            // the real caller out for a minute, over and over,
            // without ever guessing. Only a presented code
            // that fails the check spends an attempt.
            return null;
        }
        final boolean matches = MessageDigest.isEqual(
                pairingCode.getBytes(StandardCharsets.UTF_8),
                code.getBytes(StandardCharsets.UTF_8));
        if (matches) {
            failedCodes = 0;
            return pairingCode;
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
        return null;
    }

    private static void handleClient(final Socket client) {
        try (Socket socket = client;
             BufferedInputStream in = new BufferedInputStream(
                     socket.getInputStream());
             OutputStream out = socket.getOutputStream()) {
            socket.setSoTimeout(10_000);
            // The socket timeout is per read, so a sender dripping
            // one byte every few seconds could pin one of the few
            // LAN client slots indefinitely before ever presenting
            // a pairing code. The whole request (headers + body)
            // gets one overall deadline instead; command execution
            // after the body is read is not on this clock.
            final long readDeadlineMs = System.currentTimeMillis()
                    + REQUEST_READ_DEADLINE_MS;
            final String requestLine = readLine(socket, in, readDeadlineMs);
            if (requestLine == null) {
                return;
            }
            final String[] parts = requestLine.split(" ");
            final boolean badMethod = parts.length == 3 && parts[0]
                    .chars().anyMatch(c -> !(
                            (c >= 'a' && c <= 'z')
                                    || (c >= 'A' && c <= 'Z')
                                    || (c >= '0' && c <= '9')
                                    || "!#$%&'*+-.^_`|~"
                                            .indexOf(c) >= 0));
            if (parts.length != 3 || parts[0].isEmpty() || badMethod
                    || hasControlChars(requestLine, false)
                    || !parts[1].startsWith("/")
                    || !parts[2].startsWith("HTTP/")) {
                // Not an HTTP request line at all (a port scan's
                // probe, a stray TLS ClientHello, a doubled space
                // shifting every field, a method that is not
                // an HTTP token - "G@T /status" - or a control
                // character such as a NUL or a bare CR inside
                // the line): previously this
                // still read headers, reached the pairing check -
                // a wrong code in it spent a lockout attempt -
                // and finally answered 404 or 405 for a verb no
                // route could ever serve. Reject it as malformed
                // before any of that. A token method this server
                // does not serve ("get", "DELETE") still reaches
                // routing and gets its 405 with Allow.
                respond(out, 400,
                        "{\"error\":\"bad request line\"}");
                return;
            }
            if (!"HTTP/1.0".equals(parts[2])
                    && !"HTTP/1.1".equals(parts[2])) {
                // A version this server does not speak (an
                // HTTP/2 prior-knowledge probe, HTTP/0.9, a
                // made-up HTTP/9.9) was previously served as if
                // it were 1.1 - headers read, pairing attempt
                // spent, a 1.1 response the caller may not even
                // parse. 505 names the real problem before any
                // of that, the way 405 names a wrong method.
                respond(out, 505,
                        "{\"error\":\"http version not supported\"}");
                return;
            }
            final String method = parts[0];
            final String path = parts[1];
            int contentLength = 0;
            boolean seenContentLength = false;
            boolean expectContinue = false;
            boolean seenCode = false;
            boolean seenHost = false;
            boolean seenContentType = false;
            boolean seenContentEncoding = false;
            String code = "";
            String line = readLine(socket, in, readDeadlineMs);
            int headerLines = 0;
            while (line != null && !line.isEmpty()) {
                if (++headerLines > MAX_HEADER_LINES) {
                    // Headers arrive before the pairing code is
                    // checked; cap their count as well as each
                    // line's length.
                    respond(out, 413, "{\"error\":\"too many headers\"}");
                    return;
                }
                final int colon = line.indexOf(':');
                final boolean badName = colon > 0 && line
                        .substring(0, colon).chars().anyMatch(c -> !(
                                (c >= 'a' && c <= 'z')
                                        || (c >= 'A' && c <= 'Z')
                                        || (c >= '0' && c <= '9')
                                        || "!#$%&'*+-.^_`|~"
                                                .indexOf(c) >= 0));
                if (colon <= 0 || badName
                        || hasControlChars(line, true)) {
                    // Not a header line at all (no colon, a
                    // field name that is not an HTTP token -
                    // whitespace, a folded continuation, or a
                    // separator such as "@" - or a control
                    // character in the value, such as a NUL or
                    // a bare CR): previously a bad-name line
                    // was silently ignored, so
                    // "X-Pairing-Code 123456",
                    // "Content-Length 5", or
                    // "Content-Length@: 5" vanished and the
                    // request proceeded as if the sender never
                    // sent it, ending in a misleading 403 or an
                    // empty-body 400, while a control character
                    // was carried into the value (a bare CR
                    // even stripped, joining the halves).
                    // Reject it as malformed before the pairing
                    // check, like a bad request line.
                    respond(out, 400,
                            "{\"error\":\"bad header line\"}");
                    return;
                }
                final String lower = line.toLowerCase(Locale.US);
                if (lower.startsWith("transfer-encoding:")) {
                    // Chunked bodies are not decoded here, so a
                    // request declaring one would be read as a
                    // zero-length (or Content-Length-sized) body
                    // and its chunk framing parsed as the command.
                    // Reject the ambiguity before the pairing
                    // check instead of guessing at the body.
                    respond(out, 400,
                            "{\"error\":\"transfer-encoding unsupported\"}");
                    return;
                } else if (lower.startsWith("content-length:")) {
                    if (seenContentLength) {
                        // Two lengths disagree about where the
                        // body ends; last-one-wins would let the
                        // sender pick which reading counts.
                        respond(out, 400,
                                "{\"error\":\"duplicate content-length\"}");
                        return;
                    }
                    seenContentLength = true;
                    final String lengthValue = line
                            .substring("content-length:".length()).trim();
                    if (lengthValue.isEmpty() || !lengthValue.chars()
                            .allMatch(c -> c >= '0' && c <= '9')) {
                        // Content-Length is digits only, but
                        // parseInt also took a sign: "+5" and
                        // "-0" were read as lengths no HTTP
                        // sender may declare, so two parsers
                        // could disagree about where this body
                        // ends. Reject a non-digit value as
                        // malformed before the pairing check.
                        respond(out, 400, "{\"error\":\"bad content-length\"}");
                        return;
                    }
                    // A digit string too long for an int is a
                    // body far over the cap, not a malformed
                    // header: parseInt overflow answered it
                    // 400, blaming the syntax of a value whose
                    // only fault is its size. Keep it over the
                    // cap so the size check below answers 413.
                    final String significant = lengthValue
                            .replaceFirst("^0+(?!$)", "");
                    contentLength = significant.length() > 5
                            ? MAX_BODY_CHARS + 1
                            : Integer.parseInt(significant);
                } else if (lower.startsWith("expect:")) {
                    final String expectation = line
                            .substring("expect:".length()).trim();
                    if (expectContinue) {
                        // Expect is a singleton like the other
                        // headers checked here, but a second one
                        // was silently folded into the first:
                        // "Expect: 100-continue" twice (or a
                        // second, different expectation after a
                        // met one) proceeded as if only one had
                        // been declared, so two parsers could
                        // disagree about what the sender asked
                        // this server to meet before the body.
                        // Reject the duplicate before the
                        // pairing check, like a duplicate
                        // Content-Length or Host.
                        respond(out, 400,
                                "{\"error\":\"duplicate expect\"}");
                        return;
                    }
                    if (!"100-continue".equalsIgnoreCase(expectation)) {
                        // The one expectation this server can meet
                        // is 100-continue (below); anything else
                        // must be refused by name, or the client
                        // waits for an interim answer that never
                        // comes while the body never gets sent.
                        respond(out, 417,
                                "{\"error\":\"expectation failed\"}");
                        return;
                    }
                    expectContinue = true;
                } else if (lower.startsWith("host:")) {
                    final String host = line
                            .substring("host:".length()).trim();
                    final boolean badHost = host.chars().anyMatch(c -> !(
                            (c >= 'a' && c <= 'z')
                                    || (c >= 'A' && c <= 'Z')
                                    || (c >= '0' && c <= '9')
                                    || "-._:[]%".indexOf(c) >= 0))
                            || !isAuthority(host)
                            || hasBadPercentEncoding(host);
                    if (seenHost || host.isEmpty() || badHost) {
                        // HTTP/1.1 names its target in Host, and
                        // exactly once: two Host lines (or an empty
                        // one) disagree about which server the
                        // caller thinks it reached, and ignoring
                        // both would let a request aimed elsewhere
                        // spend a pairing attempt here. The value
                        // itself is an authority (host, optional
                        // port, bracketed IPv6), so whitespace or
                        // a path/userinfo/fragment character in
                        // it - "Host: phone /command",
                        // "Host: user@phone" - is not a target
                        // this server can be, only a malformed
                        // line two parsers could read differently.
                        // The shape must hold too, not just the
                        // characters: a port that is not digits
                        // ("phone:abc", "phone:"), a second colon
                        // outside brackets ("a:b:c"), or brackets
                        // that do not wrap an address ("[::1",
                        // "]phone[") name no authority either.
                        // Nor does a digit port outside the range
                        // a TCP endpoint can have ("phone:0",
                        // "phone:99999"): it names a target no
                        // caller could have dialed to reach here.
                        // A percent sign is only there as
                        // pct-encoding (or the %25 zone separator
                        // in a bracketed IPv6 literal), so one
                        // not followed by two hex digits
                        // ("ph%zzone", a trailing "phone%")
                        // encodes nothing and names no host.
                        // Nor does an empty label in the name
                        // (".phone", "ph..one"): dots separate
                        // labels, they do not stand in for one.
                        respond(out, 400,
                                "{\"error\":\"bad host header\"}");
                        return;
                    }
                    seenHost = true;
                } else if (lower.startsWith("content-type:")) {
                    // The body is parsed as JSON and decoded as
                    // UTF-8, but the declared type was never
                    // looked at: a form-encoded or text body -
                    // the shape a web page can send without a
                    // preflight - was parsed as a command anyway,
                    // and "charset=utf-16" was silently read as
                    // UTF-8. A sender that declares a type must
                    // declare the one actually served; declaring
                    // none stays allowed, since simple clients
                    // omit it. 415 names the mismatch before the
                    // pairing check, so it spends no attempt.
                    final String type = line
                            .substring("content-type:".length())
                            .trim().toLowerCase(Locale.US)
                            .replace(" ", "").replace("\t", "");
                    final boolean json = type.equals("application/json")
                            || type.startsWith("application/json;");
                    final boolean badCharset = type.contains("charset=")
                            && !type.matches(
                                    ".*charset=\"?utf-?8\"?(;.*)?");
                    if (seenContentType || !json || badCharset) {
                        respond(out, 415,
                                "{\"error\":\"content-type must be"
                                        + " application/json\"}");
                        return;
                    }
                    seenContentType = true;
                } else if (lower.startsWith("content-encoding:")) {
                    // The body is read as plain JSON bytes; no
                    // content coding is ever decoded here, and
                    // none is advertised. A body declared gzip
                    // (or anything but identity) was fed to the
                    // JSON parser still compressed, failing only
                    // after the pairing check had spent an
                    // attempt on a command that could never run.
                    // 415 names the mismatch before that, the
                    // same as a wrong Content-Type; declaring no
                    // encoding stays allowed.
                    final String encoding = line
                            .substring("content-encoding:".length())
                            .trim().toLowerCase(Locale.US);
                    if (seenContentEncoding
                            || !"identity".equals(encoding)) {
                        respond(out, 415,
                                "{\"error\":\"content-encoding must"
                                        + " be identity\"}");
                        return;
                    }
                    seenContentEncoding = true;
                } else if (lower.startsWith("x-pairing-code:")) {
                    if (seenCode) {
                        // Same rule for the credential: a request
                        // presenting two codes must not get to
                        // choose which one is checked (or spend
                        // only one lockout attempt on two guesses).
                        respond(out, 400,
                                "{\"error\":\"duplicate pairing code\"}");
                        return;
                    }
                    seenCode = true;
                    code = line.substring("x-pairing-code:".length()).trim();
                }
                line = readLine(socket, in, readDeadlineMs);
            }
            if (line == null) {
                // The sender vanished before the blank line that
                // ends the headers. readLine returns a partial
                // final line at EOF, so without this a truncated
                // request would still reach the pairing check -
                // and a wrong code in it would count toward the
                // lockout - as if it had arrived whole.
                respond(out, 400, "{\"error\":\"incomplete request\"}");
                return;
            }
            if ("HTTP/1.1".equals(parts[2]) && !seenHost) {
                // Host is mandatory in HTTP/1.1, unlike 1.0: a
                // 1.1 request without one is malformed, not a
                // caller to check a pairing code for. Reject it
                // before the body is invited or read, so it
                // spends no pairing attempt.
                respond(out, 400,
                        "{\"error\":\"missing host header\"}");
                return;
            }
            if (contentLength < 0 || contentLength > MAX_BODY_CHARS) {
                respond(out, 413, "{\"error\":\"request too large\"}");
                return;
            }
            if (expectContinue) {
                // A client that sent Expect: 100-continue (curl
                // does for larger bodies) holds the body back
                // until this interim answer; without it both
                // sides wait - the client for permission, this
                // server for bytes - until the read deadline
                // drops the connection with no response at all.
                // The body is read before the pairing check
                // either way, so inviting it changes nothing
                // about who is trusted.
                out.write("HTTP/1.1 100 Continue\r\n\r\n"
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            // Content-Length counts bytes, not chars: read exactly
            // that many bytes and decode UTF-8, so a search query
            // with non-ASCII text does not hang waiting for chars
            // that will never arrive.
            final byte[] bodyBytes = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                armReadTimeout(socket, readDeadlineMs);
                final int n = in.read(bodyBytes, read, contentLength - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            if (read < contentLength) {
                // EOF before the promised body arrived: a partial
                // command must not be parsed or acted on, and a
                // truncated request must not consume a pairing
                // attempt either.
                respond(out, 400, "{\"error\":\"incomplete request\"}");
                return;
            }
            final String body;
            try {
                body = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bodyBytes, 0, read))
                        .toString();
            } catch (final CharacterCodingException e) {
                // The lenient String constructor replaced every
                // invalid UTF-8 sequence with U+FFFD, so a body
                // sent in some other encoding (or truncated
                // mid-character) still parsed as JSON and ran
                // a command whose query was silently mangled -
                // a search for text the caller never sent.
                // Reject it as malformed before the pairing
                // check, so it spends no pairing attempt either.
                respond(out, 400,
                        "{\"error\":\"body is not valid utf-8\"}");
                return;
            }
            final String acceptedCode = codeAccepted(code);
            if (acceptedCode == null) {
                respond(out, 403, "{\"error\":\"pairing code required\"}");
                return;
            }
            // Route on the exact path, not a prefix: startsWith
            // would also run a command for POST /commandXYZ (or
            // serve status for /status-anything), so a caller
            // probing lookalike paths gets behaviour no route
            // defines. A query string is still allowed.
            final int queryStart = path.indexOf('?');
            final String route = queryStart >= 0
                    ? path.substring(0, queryStart) : path;
            final int status;
            final String reply;
            String allow = null;
            if ("GET".equals(method) && "/status".equals(route)) {
                status = 200;
                reply = statusJson();
            } else if ("GET".equals(method) && "/events".equals(route)) {
                status = 200;
                reply = eventsJson();
            } else if ("POST".equals(method) && "/command".equals(route)) {
                JSONObject request = null;
                try {
                    request = new JSONObject(body);
                } catch (final Exception e) {
                    // A malformed (or empty, or non-object) body
                    // used to throw out of the handler, closing
                    // the connection with no HTTP response at
                    // all: the caller could not tell its own bad
                    // request from a dead server, and a retrying
                    // caller would resend the same broken body.
                    // Answer 400 so the failure is the caller's
                    // to fix, not a mystery drop.
                    log("mcp", "command body is not a JSON object");
                }
                if (request == null) {
                    status = 400;
                    reply = "{\"error\":\"body must be a JSON object\"}";
                } else {
                    final String action = request.optString("action", "");
                    final String query = request.optString("query", "");
                    status = 200;
                    reply = runCommand(action, query, acceptedCode, null);
                }
            } else if ("/status".equals(route) || "/events".equals(route)
                    || "/command".equals(route)) {
                // The path is a real route but the method is not
                // the one it serves (GET /command, POST /status):
                // answering "unknown path" sends the caller
                // hunting for a typo in a path that is correct.
                // 405 says the route exists and the verb is wrong,
                // and the Allow header names the verb it does
                // serve, so the caller need not guess that too.
                status = 405;
                allow = "/command".equals(route) ? "POST" : "GET";
                reply = "{\"error\":\"method not allowed\"}";
            } else {
                status = 404;
                reply = "{\"error\":\"unknown path\"}";
            }
            synchronized (McpControl.class) {
                if (!isEnabled() || !acceptedCode.equals(pairingCode)) {
                    // Joe switched controls off (or cycled them, so
                    // this request's pairing code is a revoked
                    // enable's) while the reply was being built -
                    // a command reply can take seconds. The reply
                    // carries status/events/results, so revocation
                    // must cover a request already in flight, not
                    // just new ones; same rule as relay replies.
                    log("mcp", "LAN reply dropped, controls are off ("
                            + method + " " + path + ")");
                    return;
                }
            }
            respond(out, status, reply, allow);
        } catch (final Exception e) {
            log("mcp", "request failed: " + describe(e));
        }
    }

    // A command is accepted under one enable: the LAN pairing
    // code it presented, or the relay socket it arrived on. The
    // toggle being on again is not enough - if Joe cycled the
    // controls, this caller holds a revoked enable's code/token
    // and its command must not execute under the fresh enable.
    private static synchronized boolean stillAccepted(
            final String acceptedCode, final WebSocket acceptedSocket) {
        return isEnabled()
                && (acceptedCode == null
                        || acceptedCode.equals(pairingCode))
                && (acceptedSocket == null
                        || relaySocket == acceptedSocket);
    }

    private static String runCommand(final String action, final String query,
                                     final String acceptedCode,
                                     final WebSocket acceptedSocket) {
        // The pairing/relay checks happened before this call, on
        // another thread: Joe may have switched controls off (the
        // revocation) in between. A queued command must never
        // drive the phone after that, so re-check here and again
        // on the main thread at the moment it would run.
        if (!stillAccepted(acceptedCode, acceptedSocket)) {
            log("mcp", "command " + action
                    + " dropped, controls are off");
            return "{\"error\":\"MCP controls are off\"}";
        }
        log("mcp", "command " + action
                + (query.isEmpty() ? "" : " \"" + query + "\""));
        final CommandHandler handler = commandHandler;
        if (handler == null) {
            return "{\"error\":\"FlipPipe main screen is not open\"}";
        }
        final String[] result = {"queued"};
        final boolean[] done = {false};
        // Set when the wait below gives up before the main thread
        // starts the command: a command the caller already timed
        // out on (and may retry) must not still fire late - a
        // late play_pause after a retry would toggle twice.
        final boolean[] cancelled = {false};
        final boolean[] started = {false};
        final Object lock = new Object();
        new Handler(Looper.getMainLooper()).post(() -> {
            synchronized (lock) {
                if (cancelled[0]) {
                    return;
                }
                // Claim the command before running it, so the
                // timeout path can tell "not started, safe to
                // cancel" from "already running, result stands".
                started[0] = true;
            }
            // A throwing handler must neither crash the app on the
            // main thread nor leave this caller waiting out the
            // full timeout: report the failure as the result.
            String outcome;
            try {
                if (!stillAccepted(acceptedCode, acceptedSocket)) {
                    outcome = "error: MCP controls are off";
                } else if (commandHandler != handler) {
                    // The activity paused (or was replaced) after
                    // this command queued: driving it now would
                    // commit fragments after state was saved or
                    // press Back on a backgrounded screen. The
                    // caller gets the same answer as no screen.
                    outcome = "error: FlipPipe main screen is not open";
                    log("mcp", "command " + action
                            + " dropped, main screen went away");
                } else {
                    outcome = handler.onMcpCommand(action, query);
                }
            } catch (final Exception e) {
                outcome = "error: " + e.getClass().getSimpleName()
                        + ": " + e.getMessage();
                log("error", "mcp command " + action + " failed: "
                        + describe(e));
            }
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
            if (!done[0] && !started[0]) {
                cancelled[0] = true;
                result[0] = "error: timed out before running, "
                        + "command cancelled";
                log("mcp", "command " + action
                        + " timed out queued, cancelled");
            } else if (!done[0]) {
                // Started but not finished inside the wait: the
                // command is taking effect on the main thread, so
                // reporting the initial "queued" would invite a
                // caller retry that double-fires it (a second
                // play_pause toggle). Say the outcome is unknown
                // and must not be retried blind.
                result[0] = "error: timed out while running, "
                        + "outcome unknown, do not retry";
                log("mcp", "command " + action
                        + " timed out while running");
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
        final int eventCount;
        final boolean pairingLocked;
        synchronized (McpControl.class) {
            eventCount = EVENTS.size();
            pairingLocked = System.currentTimeMillis() < lockedUntilMs;
        }
        return new JSONObject()
                .put("app", "FlipPipe")
                .put("version", BuildConfig.VERSION_NAME)
                .put("versionCode", BuildConfig.VERSION_CODE)
                .put("screen", currentScreen)
                .put("lastError", lastError)
                .put("events", eventCount)
                .put("pairingLocked", pairingLocked)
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

    // Bounds one blocking read by the request deadline, so a
    // stalled sender cannot overshoot it by a whole socket
    // timeout on top of the time already spent dripping.
    private static void armReadTimeout(final Socket socket,
                                       final long deadlineMs)
            throws Exception {
        final long remainingMs = deadlineMs - System.currentTimeMillis();
        if (remainingMs <= 0) {
            throw new SocketTimeoutException("request read deadline");
        }
        socket.setSoTimeout((int) Math.min(remainingMs, 10_000));
    }

    // The shape of an authority, beyond its characters: an
    // optional port is digits, non-empty, and inside the TCP
    // range 1-65535 when its colon is present, brackets wrap
    // an IPv6 literal (with an optional port after the closing
    // bracket) and appear nowhere else, and an unbracketed
    // host carries at most the one colon that introduces its
    // port. The address inside brackets must contain a colon,
    // as every IPv6 literal does; its groups are not parsed
    // further, since the value is only checked for shape,
    // never dialed or compared.
    private static boolean isAuthority(final String host) {
        final String port;
        if (host.startsWith("[")) {
            final int close = host.indexOf(']');
            if (close <= 1 || !host.substring(1, close).contains(":")
                    || host.indexOf('[', 1) >= 0) {
                return false;
            }
            final String rest = host.substring(close + 1);
            if (rest.isEmpty()) {
                return true;
            }
            if (!rest.startsWith(":")) {
                return false;
            }
            port = rest.substring(1);
        } else {
            if (host.indexOf('[') >= 0 || host.indexOf(']') >= 0) {
                return false;
            }
            final int colon = host.indexOf(':');
            // A reg-name is dot-separated labels, and a label
            // is never empty: a leading dot (".phone") or two
            // dots together ("ph..one") name no host, though
            // every character is allowed and the port shape
            // may hold. A single trailing dot stays allowed -
            // it is the fully-qualified root, not a gap.
            final String name = colon < 0 ? host
                    : host.substring(0, colon);
            if (name.startsWith(".") || name.contains("..")) {
                return false;
            }
            if (colon < 0) {
                return !host.isEmpty();
            }
            if (host.indexOf(':', colon + 1) >= 0) {
                return false;
            }
            port = host.substring(colon + 1);
            if (colon == 0) {
                return false;
            }
        }
        if (port.isEmpty()
                || !port.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return false;
        }
        // Leading zeros do not change the port named, but a
        // digit string too long for the range must not reach
        // parseInt: strip them first, then bound by length
        // before value, so "phone:99999999999" is a bad host
        // header rather than an overflow out of the handler.
        final String significant = port.replaceFirst("^0+(?!$)", "");
        return significant.length() <= 5
                && Integer.parseInt(significant) >= 1
                && Integer.parseInt(significant) <= 65535;
    }


    // Every percent sign in a Host value introduces
    // pct-encoding, which is exactly two hex digits; anything
    // else after it (or the end of the value) is not an
    // encoding a second parser could decode the same way.
    private static boolean hasBadPercentEncoding(final String host) {
        for (int i = 0; i < host.length(); i++) {
            if (host.charAt(i) == '%'
                    && (i + 2 >= host.length()
                            || Character.digit(host.charAt(i + 1), 16) < 0
                            || Character.digit(host.charAt(i + 2), 16) < 0)) {
                return true;
            }
        }
        return false;
    }

    // Control characters have no place in a request line or a
    // header line (HTAB is the one exception, as header
    // whitespace): a NUL or DEL is a probe or a smuggling
    // attempt, and a bare CR inside a line - which readLine
    // used to strip wherever it appeared, silently joining
    // what the sender split, so "X-Pairing-Code: 123<CR>456"
    // was checked as the code "123456" - must reach the caller
    // as malformed, not be repaired into a different request.
    // Non-ASCII is rejected too: every field this server reads
    // (method, path, host, pairing code, declared type) is
    // ASCII by definition, and readLine's lenient UTF-8 decode
    // turned invalid bytes into U+FFFD, so a line in another
    // encoding was silently repaired and could still reach
    // the pairing check.
    private static boolean hasControlChars(final String line,
                                           final boolean allowTab) {
        return line.chars().anyMatch(c -> c > 0x7e
                || (c < 0x20 && !(allowTab && c == '\t')));
    }

    private static String readLine(final Socket socket,
                                   final InputStream in,
                                   final long deadlineMs) throws Exception {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        armReadTimeout(socket, deadlineMs);
        int ch = in.read();
        if (ch < 0) {
            return null;
        }
        while (ch >= 0 && ch != '\n') {
            buffer.write(ch);
            if (buffer.size() > MAX_LINE_CHARS) {
                // Header lines are read before the pairing code
                // is checked; cap them so an unauthenticated
                // sender cannot balloon memory on Go hardware.
                throw new IllegalStateException("header line too long");
            }
            armReadTimeout(socket, deadlineMs);
            ch = in.read();
        }
        final String line = buffer.toString(StandardCharsets.UTF_8.name());
        // Only the CR of the closing CRLF is stripped; a CR
        // anywhere else stays in the line, where the control
        // check above rejects it.
        return line.endsWith("\r")
                ? line.substring(0, line.length() - 1) : line;
    }

    private static void respond(final OutputStream out, final int status,
                                final String json) throws Exception {
        respond(out, status, json, null);
    }

    private static void respond(final OutputStream out, final int status,
                                final String json, final String allow)
            throws Exception {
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
            case 405:
                reason = "Method Not Allowed";
                break;
            case 413:
                reason = "Payload Too Large";
                break;
            case 415:
                reason = "Unsupported Media Type";
                break;
            case 417:
                reason = "Expectation Failed";
                break;
            case 505:
                reason = "HTTP Version Not Supported";
                break;
            default:
                reason = "OK";
                break;
        }
        final String head = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + (allow == null ? "" : "Allow: " + allow + "\r\n")
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }
}
