package com.kkqxy.chatroom.client;

import com.kkqxy.chatroom.common.Protocol;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * 客户端主程序：先注册昵称，再开一个线程专门收消息，
 * 主线程读键盘发消息，这样打字和收消息能同时进行。
 */
public final class ChatClient {

    private final String host;
    private final int port;
    private final BlockingQueue<String> pending = new LinkedBlockingQueue<String>();

    private Socket socket;
    private BufferedReader netIn;
    private BufferedWriter netOut;
    private BufferedReader console;
    private volatile boolean running;

    private ChatClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public static void main(String[] args) {
        String host = Protocol.DEFAULT_HOST;
        int port = Protocol.DEFAULT_PORT;
        // 控制台使用系统默认编码（中文 Windows cmd 为 GBK），与终端代码页一致；
        // 网络层则始终显式使用 UTF-8，两者互不干扰。
        BufferedReader console = new BufferedReader(new InputStreamReader(System.in));

        try {
            if (args.length > 0) {
                host = args[0].trim();
            } else {
                System.out.print("服务端 IP（回车使用 " + Protocol.DEFAULT_HOST + "）: ");
                System.out.flush();
                String input = console.readLine();
                if (input != null && !input.trim().isEmpty()) {
                    host = input.trim();
                }
            }
            if (args.length > 1) {
                port = Integer.parseInt(args[1].trim());
            } else {
                System.out.print("服务端端口（回车使用 " + port + "）: ");
                System.out.flush();
                String input = console.readLine();
                if (input != null && !input.trim().isEmpty()) {
                    port = Integer.parseInt(input.trim());
                }
            }
            if (port < 1 || port > 65535) {
                System.out.println("端口无效，应为 1-65535 的整数。");
                return;
            }
        } catch (NumberFormatException e) {
            System.out.println("端口输入无效，请输入数字。");
            return;
        } catch (IOException e) {
            System.out.println("读取输入失败: " + e.getMessage());
            return;
        }

        new ChatClient(host, port).run(console);
    }

    private void run(BufferedReader console) {
        this.console = console;
        if (!connect()) {
            return;
        }
        if (!register()) {
            closeResources();
            return;
        }

        running = true;
        Thread receiver = new Thread(new Runnable() {
            @Override
            public void run() {
                receiveLoop();
            }
        }, "client-receiver");
        receiver.setDaemon(true);
        receiver.start();

        System.out.println("注册成功，进入聊天室。输入 /quit 退出，空消息不会被发送。");
        try {
            while (running) {
                System.out.print("你> ");
                System.out.flush();
                String line = console.readLine();
                if (line == null || !running) {
                    break;
                }
                String text = line.trim();
                if (text.isEmpty()) {
                    System.out.println("【系统】空消息未发送。");
                    continue;
                }
                if (Protocol.QUIT_COMMAND.equals(text)) {
                    try {
                        send(Protocol.QUIT);
                    } catch (IOException ignored) {
                        // 退出时不关心发送异常
                    }
                    running = false;
                    break;
                }
                if (text.length() > Protocol.MAX_MESSAGE_LENGTH) {
                    System.out.println("【系统】消息超过 " + Protocol.MAX_MESSAGE_LENGTH + " 字符，未发送。");
                    continue;
                }
                try {
                    send(text);
                } catch (IOException e) {
                    if (running) {
                        System.out.println("【系统】消息发送失败，连接可能已断开。");
                    }
                    running = false;
                    break;
                }
            }
        } catch (IOException e) {
            System.out.println("【系统】读取键盘输入失败。");
        } finally {
            running = false;
            closeResources();
            receiver.interrupt();
            try {
                receiver.join(1000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            System.out.println("已退出聊天室。");
        }
    }

    private boolean connect() {
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), Protocol.CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(0);
            netIn = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            netOut = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            System.out.println("已连接 " + host + ":" + port);
            return true;
        } catch (SocketTimeoutException e) {
            System.out.println("连接超时，请检查服务端地址与端口。");
        } catch (IOException e) {
            System.out.println("无法连接服务端（" + host + ":" + port + "）：" + e.getMessage());
            System.out.println("请确认服务端已先启动，且 IP / 端口一致。");
        }
        closeResources();
        return false;
    }

    /** 注册时主线程自己读服务端回复；这期间收到的广播先攒在pending里，接收线程起来后再打印，免得丢消息。 */
    private boolean register() {
        while (true) {
            System.out.print("请输入昵称: ");
            System.out.flush();
            String input;
            try {
                input = console.readLine();
            } catch (IOException e) {
                System.out.println("【系统】读取昵称失败。");
                return false;
            }
            if (input == null || Protocol.QUIT_COMMAND.equals(input.trim())) {
                return false;
            }
            String nickname = input.trim();
            if (!Protocol.isValidNickname(nickname)) {
                System.out.println("【系统】昵称不能为空、不能超长，且不能包含 : 【 】 或与“系统”重名。");
                continue;
            }

            try {
                send(Protocol.NICK_PREFIX + nickname);
                while (true) {
                    String line = netIn.readLine();
                    if (line == null) {
                        System.out.println("【系统】服务端已断开连接。");
                        return false;
                    }
                    if (Protocol.OK.equals(line)) {
                        return true;
                    }
                    if (Protocol.ERROR_NICK.equals(line)) {
                        System.out.println("【系统】昵称无效或已被占用，请重新输入。");
                        break;
                    }
                    pending.offer(line);
                }
            } catch (IOException e) {
                System.out.println("【系统】注册失败，连接已断开。");
                return false;
            }
        }
    }

    private void receiveLoop() {
        String line;
        while ((line = pending.poll()) != null) {
            System.out.println(line);
        }
        try {
            while (running && (line = netIn.readLine()) != null) {
                System.out.println(line);
            }
        } catch (IOException e) {
            if (running) {
                System.out.println("【系统】与服务端连接已断开，按回车退出。");
            }
        } finally {
            running = false;
            closeResources();
        }
    }

    private void send(String line) throws IOException {
        synchronized (netOut) {
            if (netOut == null) {
                throw new IOException("连接未建立");
            }
            netOut.write(line);
            netOut.newLine();
            netOut.flush();
        }
    }

    private void closeResources() {
        if (netOut != null) {
            try {
                netOut.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
            netOut = null;
        }
        if (netIn != null) {
            try {
                netIn.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
            netIn = null;
        }
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
            socket = null;
        }
    }
}
