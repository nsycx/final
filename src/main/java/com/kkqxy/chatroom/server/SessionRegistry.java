package com.kkqxy.chatroom.server;

import com.kkqxy.chatroom.common.Protocol;
import com.kkqxy.chatroom.util.FileLogger;

import java.io.IOException;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 全局在线用户表，存昵称到ClientHandler的映射。
 * 用ConcurrentHashMap，注册判重靠它的原子方法，避免两个人同时抢一个昵称都通过。
 * 广播时遍历当前用户列表，某个客户端写失败就只关掉它，不打断给其他人的发送。
 */
public final class SessionRegistry {

    private final ConcurrentMap<String, ClientHandler> sessions = new ConcurrentHashMap<String, ClientHandler>();
    private final FileLogger runtimeLog;
    private final FileLogger chatLog;

    public SessionRegistry(FileLogger runtimeLog, FileLogger chatLog) {
        this.runtimeLog = runtimeLog;
        this.chatLog = chatLog;
    }

    /** 判重和登记一步完成，返回false说明昵称已被别人占了。 */
    public boolean register(String nickname, ClientHandler handler) {
        return sessions.putIfAbsent(nickname, handler) == null;
    }

    /** 删除时带上handler本身做比对，避免旧连接退出把后来者的同名会话删掉。 */
    public void unregister(String nickname, ClientHandler handler) {
        if (nickname != null) {
            sessions.remove(nickname, handler);
        }
    }

    public int size() {
        return sessions.size();
    }

    public void broadcastUser(String nickname, String message, ClientHandler exclude) {
        broadcast(Protocol.userBroadcast(nickname, message), exclude);
    }

    /** 传入的是已经拼好前缀的系统消息，这里直接转发，不再加一次【系统】。 */
    public void broadcastSystem(String formattedLine, ClientHandler exclude) {
        broadcast(formattedLine, exclude);
    }

    private void broadcast(String line, ClientHandler exclude) {
        chatLog.info(line);
        Collection<ClientHandler> snapshot = sessions.values();
        for (ClientHandler handler : snapshot) {
            if (handler == exclude) {
                continue;
            }
            try {
                handler.send(line);
            } catch (IOException e) {
                runtimeLog.error("广播失败，断开异常客户端: " + handler.getClientInfo(), e);
                handler.closeSocket();
            }
        }
    }

    /** 服务端关停时主动关闭所有连接，让处理线程自然结束。 */
    public void closeAll() {
        for (ClientHandler handler : sessions.values()) {
            handler.closeSocket();
        }
    }
}
