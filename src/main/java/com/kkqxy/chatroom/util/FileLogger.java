package com.kkqxy.chatroom.util;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 往文件末尾追加写日志，服务端用了两个实例：
 * 运行日志记录连接、注册、异常，聊天日志记广播内容。
 * 写操作加了同步，避免多线程同时写导致内容交叠；写日志失败也不影响聊天主流程。
 */
public final class FileLogger implements AutoCloseable {

    private final File file;
    private final Object lock = new Object();
    private BufferedWriter writer;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");

    public FileLogger(String path) throws IOException {
        this.file = new File(path);
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("无法创建日志目录: " + parent.getAbsolutePath());
        }
        this.writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8));
    }

    public void info(String message) {
        write("INFO", message);
    }

    public void error(String message, Throwable t) {
        String detail = message;
        if (t != null) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            detail = message + System.lineSeparator() + sw.toString();
        }
        write("ERROR", detail);
    }

    private void write(String level, String message) {
        String line = "[" + timeFormat.format(new Date()) + "] [" + Thread.currentThread().getName()
                + "] [" + level + "] " + message;
        synchronized (lock) {
            if (writer == null) {
                return;
            }
            try {
                writer.write(line);
                writer.newLine();
                writer.flush();
            } catch (IOException ignored) {
                // 日志写入失败不影响聊天主流程
            }
        }
    }

    public File getFile() {
        return file;
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (writer != null) {
                try {
                    writer.close();
                } catch (IOException ignored) {
                    // 关闭失败无需处理
                }
                writer = null;
            }
        }
    }
}
