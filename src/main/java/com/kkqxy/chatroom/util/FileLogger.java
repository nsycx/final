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
 * 线程安全的追加式文件日志。服务端持有两个实例：
 * 运行日志（连接、注册、异常）与聊天消息日志（广播内容）。
 * 所有写操作同步，避免多线程交错；异常只写日志，不向用户抛出。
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
