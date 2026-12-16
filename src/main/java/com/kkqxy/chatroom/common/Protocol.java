package com.kkqxy.chatroom.common;

/**
 * 按行分隔的纯文本协议常量。
 *
 * 客户端 -> 服务端：
 *   NICK:昵称        提交昵称（注册）
 *   QUIT             主动退出（在题面协议基础上的扩展，便于区分主动退出与异常断开）
 *   其他文本行        普通聊天消息
 *
 * 服务端 -> 客户端：
 *   OK               昵称注册通过
 *   ERROR_NICK       昵称重复或非法，可重新提交
 *   【昵称】消息       用户消息广播
 *   【系统】xxx        系统广播
 */
public final class Protocol {

    public static final String NICK_PREFIX = "NICK:";
    public static final String OK = "OK";
    public static final String ERROR_NICK = "ERROR_NICK";
    public static final String QUIT = "QUIT";
    /** 用户在控制台输入的退出命令；发送时转换为上面的 QUIT 协议行。 */
    public static final String QUIT_COMMAND = "/quit";

    public static final String USER_PREFIX = "【";
    public static final String SYSTEM_NAME = "系统";

    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 8888;

    /** 昵称最大字符数，避免界面被超长昵称破坏。 */
    public static final int MAX_NICK_LENGTH = 20;
    /** 单条消息最大字符数，超出部分服务端拒绝并提示。 */
    public static final int MAX_MESSAGE_LENGTH = 500;
    /** 连接超时（毫秒）。 */
    public static final int CONNECT_TIMEOUT_MS = 5000;

    private Protocol() {
    }

    public static String userBroadcast(String nickname, String message) {
        return USER_PREFIX + nickname + "】" + message;
    }

    public static String systemBroadcast(String text) {
        return USER_PREFIX + SYSTEM_NAME + "】" + text;
    }

    public static String welcome(String nickname) {
        return systemBroadcast("欢迎 " + nickname + " 加入聊天室！");
    }

    public static String farewell(String nickname) {
        return systemBroadcast(nickname + " 已退出聊天室。");
    }

    /**
     * 昵称合法性校验：非空、长度受限、不含协议装饰字符和系统保留名。
     */
    public static boolean isValidNickname(String nickname) {
        if (nickname == null) {
            return false;
        }
        String n = nickname.trim();
        if (n.isEmpty() || n.length() > MAX_NICK_LENGTH) {
            return false;
        }
        if (SYSTEM_NAME.equals(n)) {
            return false;
        }
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c == '【' || c == '】' || c == ':' || Character.isISOControl(c)) {
                return false;
            }
        }
        return true;
    }
}
