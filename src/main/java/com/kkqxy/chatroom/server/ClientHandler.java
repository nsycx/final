package com.kkqxy.chatroom.server;

import com.kkqxy.chatroom.common.Protocol;
import com.kkqxy.chatroom.util.FileLogger;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * 服务端给每个连接开一个线程跑这个类：注册、收消息、广播、断线清理都在这里。
 * 底层异常一律写进运行日志，给用户看的只有友好提示。
 */
public final class ClientHandler implements Runnable {

    private final Socket socket;
    private final String clientInfo;
    private final SessionRegistry registry;
    private final FileLogger runtimeLog;
    private final Object sendLock = new Object();

    private BufferedReader reader;
    private BufferedWriter writer;
    private volatile boolean running = true;
    private String nickname;
    private boolean registered;

    public ClientHandler(Socket socket, SessionRegistry registry, FileLogger runtimeLog) {
        this.socket = socket;
        this.clientInfo = socket.getRemoteSocketAddress() == null
                ? "unknown" : socket.getRemoteSocketAddress().toString();
        this.registry = registry;
        this.runtimeLog = runtimeLog;
    }

    public String getClientInfo() {
        return clientInfo + (nickname == null ? "" : "(" + nickname + ")");
    }

    public String getNickname() {
        return nickname;
    }

    public boolean isRegistered() {
        return registered;
    }

    /** 给这个客户端发一行消息。多线程广播时都要写同一个writer，加锁免得行与行串在一起。 */
    public void send(String line) throws IOException {
        synchronized (sendLock) {
            if (!running || writer == null) {
                throw new IOException("连接已关闭");
            }
            writer.write(line);
            writer.newLine();
            writer.flush();
        }
    }

    /** 从外部强制断开。关掉socket后，处理线程会在readLine处醒来，走进finally收尾。 */
    public void closeSocket() {
        running = false;
        try {
            socket.close();
        } catch (IOException ignored) {
            // 这里关不掉也没关系，finally里还会再试一次
        }
    }

    @Override
    public void run() {
        try {
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            runtimeLog.info("客户端连接: " + clientInfo);

            while (running) {
                String line = reader.readLine();
                if (line == null) {
                    runtimeLog.info("客户端断开连接: " + getClientInfo());
                    break;
                }
                if (!registered) {
                    handleRegistration(line);
                } else {
                    handleMessage(line);
                }
            }
        } catch (IOException e) {
            if (running) {
                runtimeLog.error("客户端通信异常: " + getClientInfo(), e);
            }
        } finally {
            cleanup();
        }
    }

    private void handleRegistration(String line) throws IOException {
        String candidate = line.startsWith(Protocol.NICK_PREFIX)
                ? line.substring(Protocol.NICK_PREFIX.length()).trim()
                : "";

        if (!Protocol.isValidNickname(candidate) || !registry.register(candidate, this)) {
            send(Protocol.ERROR_NICK);
            runtimeLog.info("昵称注册失败: candidate=" + candidate + ", from=" + clientInfo);
            return;
        }

        nickname = candidate;
        registered = true;
        send(Protocol.OK);
        runtimeLog.info("昵称注册成功: " + nickname + ", from=" + clientInfo);
        // 上线广播包含新用户本人，使其也能看到欢迎提示
        registry.broadcastSystem(Protocol.welcome(nickname), null);
    }

    private void handleMessage(String line) throws IOException {
        String text = line.trim();

        if (Protocol.QUIT.equals(text)) {
            runtimeLog.info("客户端主动退出: " + nickname);
            running = false;
            return;
        }
        if (text.isEmpty()) {
            send(Protocol.systemBroadcast("空消息未发送。"));
            return;
        }
        if (text.length() > Protocol.MAX_MESSAGE_LENGTH) {
            send(Protocol.systemBroadcast("消息超过 " + Protocol.MAX_MESSAGE_LENGTH + " 字符，未发送。"));
            return;
        }

        registry.broadcastUser(nickname, text, this);
    }

    /** 收尾统一放这里：正常退出还是异常断开都走这条路径，避免清理逻辑漏掉。 */
    private void cleanup() {
        running = false;
        if (registered) {
            registry.broadcastSystem(Protocol.farewell(nickname), this);
            registry.unregister(nickname, this);
        }
        synchronized (sendLock) {
            if (writer != null) {
                try {
                    writer.close();
                } catch (IOException ignored) {
                    // 忽略关闭异常
                }
                writer = null;
            }
        }
        if (reader != null) {
            try {
                reader.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
            reader = null;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // 忽略关闭异常
        }
        runtimeLog.info("连接清理完成: " + getClientInfo());
    }
}
