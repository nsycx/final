package com.kkqxy.chatroom;

import com.kkqxy.chatroom.common.Protocol;
import com.kkqxy.chatroom.server.ChatServer;
import com.kkqxy.chatroom.util.FileLogger;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * 无第三方依赖的端到端自测：真实启动服务端与三个 socket 客户端，
 * 覆盖注册、重复昵称、广播、不发给自己、上下线通知、空消息与主动退出。
 * 运行: java -cp out:test-out com.kkqxy.chatroom.ChatRoomSmokeTest
 */
public final class ChatRoomSmokeTest {

    private static int passCount;

    public static void main(String[] args) throws Exception {
        int port = findFreePort();
        FileLogger runtime = new FileLogger("logs/test-runtime.log");
        FileLogger chat = new FileLogger("logs/test-chat.log");
        final ChatServer server = new ChatServer(port, runtime, chat);
        final Throwable[] serverError = new Throwable[1];
        Thread serverThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    server.start();
                } catch (Throwable t) {
                    serverError[0] = t;
                }
            }
        }, "test-server");
        serverThread.setDaemon(true);
        serverThread.start();
        waitForServer(port);

        TestClient alice = new TestClient(port);
        alice.register("Alice");
        check("Alice 上线广播（本人可见）", alice.next(), Protocol.welcome("Alice"));

        TestClient bob = new TestClient(port);
        bob.register("Bob");
        check("Alice 收到 Bob 上线", alice.next(), Protocol.welcome("Bob"));
        check("Bob 收到自己上线", bob.next(), Protocol.welcome("Bob"));

        TestClient carol = new TestClient(port);
        carol.send(Protocol.NICK_PREFIX + "Alice");
        check("重复昵称被拒绝", carol.next(), Protocol.ERROR_NICK);
        carol.register("Carol");
        check("Alice 收到 Carol 上线", alice.next(), Protocol.welcome("Carol"));
        check("Bob 收到 Carol 上线", bob.next(), Protocol.welcome("Carol"));
        check("Carol 收到自己上线", carol.next(), Protocol.welcome("Carol"));

        bob.send("hello");
        check("Alice 收到 Bob 消息", alice.next(), Protocol.userBroadcast("Bob", "hello"));
        check("Carol 收到 Bob 消息", carol.next(), Protocol.userBroadcast("Bob", "hello"));

        alice.send("mine");
        check("Bob 收到 Alice 消息", bob.next(), Protocol.userBroadcast("Alice", "mine"));
        check("Carol 收到 Alice 消息", carol.next(), Protocol.userBroadcast("Alice", "mine"));
        check("发送者收不到自己的消息", alice, 400);

        alice.send("");
        check("空消息被拦截并提示", alice.next(), Protocol.systemBroadcast("空消息未发送。"));

        bob.send(Protocol.QUIT);
        check("Alice 收到 Bob 下线", alice.next(), Protocol.farewell("Bob"));
        check("Carol 收到 Bob 下线", carol.next(), Protocol.farewell("Bob"));

        alice.close();
        carol.close();
        server.shutdown();
        serverThread.join(3000);
        runtime.close();
        chat.close();

        if (serverError[0] != null) {
            throw new AssertionError("服务端异常", serverError[0]);
        }
        System.out.println("全部通过，共 " + passCount + " 项断言。");
    }

    private static int findFreePort() throws IOException {
        ServerSocket probe = new ServerSocket(0);
        int port = probe.getLocalPort();
        probe.close();
        return port;
    }

    private static void waitForServer(int port) throws InterruptedException {
        for (int i = 0; i < 60; i++) {
            Socket probe = new Socket();
            try {
                probe.connect(new InetSocketAddress("127.0.0.1", port), 200);
                return;
            } catch (IOException ignored) {
                Thread.sleep(50);
            } finally {
                try {
                    probe.close();
                } catch (IOException ignored) {
                    // 忽略
                }
            }
        }
        throw new IllegalStateException("服务端未能启动");
    }

    private static void check(String name, String actual, String expected) {
        if (!expected.equals(actual)) {
            throw new AssertionError(name + " 失败：期望 [" + expected + "]，实际 [" + actual + "]");
        }
        passCount++;
        System.out.println("PASS  " + name);
    }

    private static void check(String name, TestClient client, int timeoutMs) throws IOException {
        client.socket.setSoTimeout(timeoutMs);
        try {
            client.next();
            throw new AssertionError(name + " 失败：不应收到消息");
        } catch (SocketTimeoutException expected) {
            passCount++;
            System.out.println("PASS  " + name);
        } finally {
            client.socket.setSoTimeout(3000);
        }
    }

    private static final class TestClient {
        private final Socket socket;
        private final BufferedReader reader;
        private final BufferedWriter writer;

        TestClient(int port) throws IOException {
            socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            socket.setSoTimeout(3000);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        void register(String nickname) throws IOException {
            send(Protocol.NICK_PREFIX + nickname);
            String response = next();
            if (!Protocol.OK.equals(response)) {
                throw new AssertionError("注册 " + nickname + " 失败: " + response);
            }
        }

        void send(String line) throws IOException {
            writer.write(line);
            writer.newLine();
            writer.flush();
        }

        String next() throws IOException {
            String line = reader.readLine();
            if (line == null) {
                throw new IOException("连接已关闭");
            }
            return line;
        }

        void close() throws IOException {
            socket.close();
        }
    }
}
