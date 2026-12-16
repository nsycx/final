package com.kkqxy.chatroom.server;

import com.kkqxy.chatroom.common.Protocol;
import com.kkqxy.chatroom.util.FileLogger;

import java.io.IOException;
import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 全局在线用户表。使用 ConcurrentHashMap 的原子操作保证昵称注册与广播的并发安全；
 * 广播时遍历弱一致的快照，单个客户端发送失败只清理该客户端，不影响其他人与服务端。
 */
public final class SessionRegistry {

    private final ConcurrentMap<String, ClientHandler> sessions = new ConcurrentHashMap<String, ClientHandler>();
    private final FileLogger runtimeLog;
    private final FileLogger chatLog;

    public SessionRegistry(FileLogger runtimeLog, FileLogger chatLog) {
        this.runtimeLog = runtimeLog;
        this.chatLog = chatLog;
    }

    /** 昵称唯一性校验与登记一步完成，避免两个客户端同时抢同一昵称。 */
    public boolean register(String nickname, ClientHandler handler) {
        return sessions.putIfAbsent(nickname, handler) == null;
    }

    /** 带期望值删除，防止旧连接退出时误删新连接的同名会话。 */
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

    /** 传入的必须是已按协议格式化的系统行（由 Protocol 构造），避免重复加前缀。 */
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
