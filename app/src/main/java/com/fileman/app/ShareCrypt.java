package com.fileman.app;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class ShareCrypt {
    private ShareCrypt() {
    }

    static final int CHUNK = 65536;
    static final int NONCE_LEN = 16;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = 16;
    private static final int MAX_FRAME = CHUNK + TAG_BYTES;
    private static final byte[] LABEL = {'f', 'm', '-', 's', 'h', 'a', 'r', 'e', '-', 'v', '3'};
    private static final SecureRandom RNG = new SecureRandom();

    static final class Keys {
        final byte[] c2s;
        final byte[] s2c;

        Keys(byte[] c2s, byte[] s2c) {
            this.c2s = c2s;
            this.s2c = s2c;
        }
    }

    static byte[] nonce() {
        byte[] b = new byte[NONCE_LEN];
        RNG.nextBytes(b);
        return b;
    }

    static Keys derive(byte[] token, byte[] clientNonce, byte[] serverNonce) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(token, "HmacSHA256"));
        m.update(LABEL);
        m.update(clientNonce);
        m.update(serverNonce);
        byte[] prk = m.doFinal();
        m.init(new SecretKeySpec(prk, "HmacSHA256"));
        m.update(new byte[]{'c', '2', 's', 1});
        byte[] c2s = m.doFinal();
        m.init(new SecretKeySpec(prk, "HmacSHA256"));
        m.update(new byte[]{'s', '2', 'c', 1});
        byte[] s2c = m.doFinal();
        return new Keys(c2s, s2c);
    }

    private static byte[] iv(long counter) {
        byte[] iv = new byte[12];
        for (int i = 0; i < 8; i++) iv[11 - i] = (byte) (counter >>> (8 * i));
        return iv;
    }

    static final class Out extends OutputStream {
        private final OutputStream raw;
        private final SecretKeySpec key;
        private final Cipher cipher;
        private final byte[] buf = new byte[CHUNK];
        private int n;
        private long counter;

        Out(OutputStream raw, byte[] key) throws GeneralSecurityException {
            this.raw = raw;
            this.key = new SecretKeySpec(key, "AES");
            this.cipher = Cipher.getInstance("AES/GCM/NoPadding");
        }

        @Override
        public void write(int b) throws IOException {
            if (n == CHUNK) emit();
            buf[n++] = (byte) b;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            while (len > 0) {
                if (n == CHUNK) emit();
                int k = Math.min(len, CHUNK - n);
                System.arraycopy(b, off, buf, n, k);
                n += k;
                off += k;
                len -= k;
            }
        }

        @Override
        public void flush() throws IOException {
            if (n > 0) emit();
            raw.flush();
        }

        @Override
        public void close() throws IOException {
            raw.close();
        }

        private void emit() throws IOException {
            byte[] ct;
            try {
                cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv(counter++)));
                ct = cipher.doFinal(buf, 0, n);
            } catch (GeneralSecurityException e) {
                throw new IOException("crypto");
            }
            n = 0;
            int len = ct.length;
            raw.write(new byte[]{(byte) (len >>> 24), (byte) (len >>> 16), (byte) (len >>> 8), (byte) len});
            raw.write(ct);
        }
    }

    static final class In extends InputStream {
        private final InputStream raw;
        private final SecretKeySpec key;
        private final Cipher cipher;
        private byte[] plain = new byte[0];
        private int pos;
        private long counter;

        In(InputStream raw, byte[] key) throws GeneralSecurityException {
            this.raw = raw;
            this.key = new SecretKeySpec(key, "AES");
            this.cipher = Cipher.getInstance("AES/GCM/NoPadding");
        }

        @Override
        public int read() throws IOException {
            if (!fill()) return -1;
            return plain[pos++] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (!fill()) return -1;
            int k = Math.min(len, plain.length - pos);
            System.arraycopy(plain, pos, b, off, k);
            pos += k;
            return k;
        }

        @Override
        public int available() {
            return plain.length - pos;
        }

        @Override
        public void close() throws IOException {
            raw.close();
        }

        private boolean fill() throws IOException {
            while (pos >= plain.length) {
                int first = raw.read();
                if (first < 0) return false;
                int len = (first << 24) | (readByte() << 16) | (readByte() << 8) | readByte();
                if (len < TAG_BYTES || len > MAX_FRAME) throw new IOException("frame");
                byte[] ct = new byte[len];
                int got = 0;
                while (got < len) {
                    int r = raw.read(ct, got, len - got);
                    if (r < 0) throw new IOException("eof");
                    got += r;
                }
                try {
                    cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv(counter++)));
                    plain = cipher.doFinal(ct);
                } catch (GeneralSecurityException e) {
                    throw new IOException("auth");
                }
                pos = 0;
            }
            return true;
        }

        private int readByte() throws IOException {
            int b = raw.read();
            if (b < 0) throw new IOException("eof");
            return b;
        }
    }
}
