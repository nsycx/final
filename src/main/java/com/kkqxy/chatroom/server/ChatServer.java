package com.kkqxy.chatroom.server;

import com.kkqxy.chatroom.common.Protocol;
import com.kkqxy.chatroom.util.FileLogger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 服务端主程序：绑定端口，来一个连接就开一个线程交给ClientHandler。
 * 控制台敲/stop能停，JVM退出时也挂了钩子做清理。
 */
public final class ChatServer {

    private final int port;
    private final FileLogger runtimeLog;
    private final SessionRegistry registry;
    private final AtomicInteger sequence = new AtomicInteger();

    private volatile ServerSocket serverSocket;
    // running被主线程和控制台线程同时读写，加volatile保证彼此能立刻看到改动
    private volatile boolean running;

    public ChatServer(int port, FileLogger runtimeLog, FileLogger chatLog) {
        this.port = port;
        this.runtimeLog = runtimeLog;
        this.registry = new SessionRegistry(runtimeLog, chatLog);
    }

    public void start() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(port));
        this.serverSocket = socket;
        this.running = true;
        runtimeLog.info("聊天室服务端启动，端口=" + port);
        System.out.println("聊天室服务端已启动，端口 " + port + "。输入 /stop 可停止。");

        startConsoleWatcher();
        try {
            while (running) {
                Socket client;
                try {
                    client = socket.accept();
                } catch (SocketException e) {
                    if (running) {
                        runtimeLog.error("accept 异常", e);
                    }
                    break;
                } catch (IOException e) {
                    runtimeLog.error("accept 异常，继续监听", e);
                    continue;
                }

                try {
                    client.setTcpNoDelay(true);
                } catch (SocketException e) {
                    runtimeLog.error("设置 TCP 参数失败", e);
                }
                String threadName = "client-handler-" + sequence.incrementAndGet();
                ClientHandler handler = new ClientHandler(client, registry, runtimeLog);
                Thread worker = new Thread(handler, threadName);
                worker.start();
                runtimeLog.info("创建客户端处理线程: " + threadName + ", 当前在线=" + registry.size());
            }
        } finally {
            shutdown();
        }
    }

    private void startConsoleWatcher() {
        Thread watcher = new Thread(new Runnable() {
            @Override
            public void run() {
                BufferedReader console = new BufferedReader(new InputStreamReader(System.in));
                try {
                    String line;
                    while ((line = console.readLine()) != null) {
                        if ("/stop".equalsIgnoreCase(line.trim())) {
                            runtimeLog.info("收到 /stop 指令，准备关闭服务端");
                            shutdown();
                            break;
                        }
                    }
                } catch (IOException e) {
                    runtimeLog.error("服务端控制台读取异常", e);
                }
            }
        }, "server-console");
        watcher.setDaemon(true);
        watcher.start();
    }

    /** 关掉监听socket和所有客户端连接。控制台和退出钩子都会调它，所以重复调用也不能出问题。 */
    public void shutdown() {
        running = false;
        ServerSocket socket = serverSocket;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
            serverSocket = null;
        }
        registry.closeAll();
        runtimeLog.info("服务端已停止");
    }

    public static void main(String[] args) {
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0].trim());
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                System.err.println("端口参数无效，应为 1-65535 的整数。示例: java ...ChatServer 8888");
                return;
            }
        }

        try (FileLogger runtimeLog = new FileLogger("logs/server-runtime.log");
             FileLogger chatLog = new FileLogger("logs/server-chat.log")) {
            final ChatServer server = new ChatServer(port, runtimeLog, chatLog);
            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
                @Override
                public void run() {
                    server.shutdown();
                }
            }, "server-shutdown-hook"));
            server.start();
        } catch (IOException e) {
            System.err.println("服务端启动失败: " + e.getMessage());
        }
    }
}
