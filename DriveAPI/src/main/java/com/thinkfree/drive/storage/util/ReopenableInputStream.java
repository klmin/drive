package com.thinkfree.drive.storage.util;

import java.io.IOException;
import java.io.InputStream;

/**
 * 다시 열 수 있는 원본(업로드 임시 파일 등)을 읽는 스트림 — mark/reset 을 메모리 버퍼 없이 지원한다.
 * <p>
 * reset 하면 지금 스트림을 닫고 원본을 다시 열어 mark 위치까지 건너뛴다. S3 SDK 가 PUT·파트를 재시도할 때
 * 본문을 처음부터 다시 보내려고 reset 을 부르는데, 디스크에 있는 multipart 파일 스트림은 mark 를 지원하지 않아
 * 재시도가 "fewer bytes than the specified content-length" 로 실패했다. 파일 크기와 상관없이 메모리를 더 쓰지 않는다.
 * <p>
 * mark 의 readLimit 은 무시한다(원본을 다시 열어 언제든 돌아갈 수 있다). 스레드 안전하지 않다.
 */
public final class ReopenableInputStream extends InputStream {

    /** 원본을 처음 위치부터 새로 연다. 부를 때마다 새 스트림이어야 한다 */
    @FunctionalInterface
    public interface Opener {
        InputStream open() throws IOException;
    }

    private final Opener opener;
    private InputStream current;
    private long position;
    private long markPosition;

    public ReopenableInputStream(Opener opener) throws IOException {
        this.opener = opener;
        this.current = opener.open();
    }

    @Override
    public int read() throws IOException {
        int b = current.read();
        if (b >= 0) {
            position++;
        }
        return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        int n = current.read(b, off, len);
        if (n > 0) {
            position += n;
        }
        return n;
    }

    @Override
    public long skip(long n) throws IOException {
        long skipped = current.skip(n);
        if (skipped > 0) {
            position += skipped;
        }
        return skipped;
    }

    @Override
    public int available() throws IOException {
        return current.available();
    }

    @Override
    public boolean markSupported() {
        return true;
    }

    @Override
    public void mark(int readLimit) {
        markPosition = position;
    }

    @Override
    public void reset() throws IOException {
        InputStream reopened = opener.open();
        try {
            reopened.skipNBytes(markPosition);
        } catch (IOException | RuntimeException e) {
            reopened.close();
            throw e;
        }
        InputStream old = current;
        current = reopened;
        position = markPosition;
        old.close();
    }

    @Override
    public void close() throws IOException {
        current.close();
    }
}
