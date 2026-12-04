package com.example.remoteops.terminal;

import com.example.remoteops.common.BusinessException;
import com.example.remoteops.session.ActiveSession;
import com.example.remoteops.session.SessionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Bridges browser WebSocket text frames to the SSH shell channel.
 * Message format (client -> server): {"type":"input"|"resize"|"ping","data":"...","cols":n,"rows":n}
 * Message format (server -> client): {"type":"output"|"status"|"error","data":"..."}
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TerminalWebSocketHandler extends TextWebSocketHandler {

    private final SessionService sessionService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExecutorService readers = Executors.newFixedThreadPool(32, r -> {
        Thread t = new Thread(r, "terminal-reader");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, ReaderState> readerStates = new ConcurrentHashMap<>();
    /** 每个 SSH 会话只保留一个活动 WebSocket；页面刷新后由新连接接管，避免两个 reader 争抢同一通道输出。 */
    private final Map<String, WebSocketSession> attachedBySession = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession wsSession) {
        String uuid = pathParam(wsSession, "sessionId");
        String username = (String) wsSession.getAttributes().get("username");
        try {
            ActiveSession session = sessionService.require(uuid, username);
            WebSocketSession previous = attachedBySession.put(uuid, wsSession);
            if (previous != null && previous.isOpen()) {
                ReaderState oldState = readerStates.remove(previous.getId());
                if (oldState != null) {
                    oldState.stopped = true;
                    if (oldState.future != null) oldState.future.cancel(true);
                }
                try {
                    previous.close(CloseStatus.NORMAL);
                } catch (IOException ignored) {
                    // best effort
                }
            }
            ReaderState state = new ReaderState();
            readerStates.put(wsSession.getId(), state);
            state.future = readers.submit(() -> pumpOutput(wsSession, session, state));

            sendJson(wsSession, Map.of("type", "status", "data", "connected"));
            sendJson(wsSession, Map.of("type", "resize", "cols", session.columns(), "rows", session.rows()));
        } catch (BusinessException ex) {
            closeWithError(wsSession, ex.getMessage());
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession wsSession, TextMessage message) {
        String uuid = pathParam(wsSession, "sessionId");
        String username = (String) wsSession.getAttributes().get("username");
        try {
            ActiveSession session = sessionService.require(uuid, username);
            TerminalMessage msg = objectMapper.readValue(message.getPayload(), TerminalMessage.class);
            switch (msg.type() == null ? "" : msg.type()) {
                case "input" -> {
                    OutputStream in = session.channel().getInvertedIn();
                    if (msg.data() != null && !msg.data().isEmpty()) {
                        in.write(msg.data().getBytes(StandardCharsets.UTF_8));
                        in.flush();
                    }
                }
                case "resize" -> {
                    if (msg.cols() != null && msg.rows() != null) {
                        session.resize(msg.cols(), msg.rows());
                    }
                }
                case "ping" -> sendJson(wsSession, Map.of("type", "pong"));
                default -> sendJson(wsSession, Map.of("type", "error", "data", "未知的消息类型"));
            }
        } catch (BusinessException ex) {
            closeWithError(wsSession, ex.getMessage());
        } catch (Exception ex) {
            log.warn("Terminal message failed for session {}: {}", uuid, ex.getMessage());
            sendJson(wsSession, Map.of("type", "error", "data", "无法处理终端输入"));
        }
    }

    private void pumpOutput(WebSocketSession wsSession, ActiveSession session, ReaderState state) {
        byte[] buffer = new byte[8192];
        try {
            InputStream out = session.channel().getInvertedOut();
            int read;
            while (!state.stopped && wsSession.isOpen() && (read = out.read(buffer)) != -1) {
                String text = new String(buffer, 0, read, StandardCharsets.UTF_8);
                sendJson(wsSession, Map.of("type", "output", "data", text));
            }
        } catch (IOException ex) {
            log.debug("SSH output stream closed for session {}: {}", session.uuid(), ex.getMessage());
        } finally {
            sendJson(wsSession, Map.of("type", "status", "data", "disconnected"));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession wsSession, CloseStatus status) {
        ReaderState state = readerStates.remove(wsSession.getId());
        if (state != null) {
            state.stopped = true;
            if (state.future != null) state.future.cancel(true);
        }
        // 仅当关闭的正是当前接管者时才清理映射，避免旧连接延后关闭时误删新连接
        String uuid = pathParam(wsSession, "sessionId");
        if (uuid != null && !uuid.isEmpty()) {
            attachedBySession.remove(uuid, wsSession);
        }
    }

    @PreDestroy
    public void shutdown() {
        readerStates.values().forEach(state -> {
            state.stopped = true;
            if (state.future != null) state.future.cancel(true);
        });
        readerStates.clear();
        readers.shutdownNow();
    }

    @Override
    public void handleTransportError(WebSocketSession wsSession, Throwable exception) {
        log.debug("WebSocket transport error: {}", exception.getMessage());
    }

    private void closeWithError(WebSocketSession wsSession, String message) {
        sendJson(wsSession, Map.of("type", "error", "data", message));
        try {
            wsSession.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException ignored) {
            // best effort
        }
    }

    private void sendJson(WebSocketSession wsSession, Object payload) {
        if (!wsSession.isOpen()) {
            return;
        }
        try {
            synchronized (wsSession) {
                wsSession.sendMessage(new TextMessage(objectMapper.writeValueAsBytes(payload)));
            }
        } catch (IOException ex) {
            log.debug("Failed to send WebSocket frame: {}", ex.getMessage());
        }
    }

    private String pathParam(WebSocketSession wsSession, String name) {
        String path = wsSession.getUri().getPath();
        String prefix = "/ws/terminal/";
        if (path == null || !path.startsWith(prefix)) {
            return "";
        }
        return path.substring(prefix.length()).split("/")[0];
    }

    private record TerminalMessage(String type, String data, Integer cols, Integer rows) {
    }

    private static final class ReaderState {
        volatile boolean stopped = false;
        volatile Future<?> future;
    }
}
