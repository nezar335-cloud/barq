package com.nezar.barq;

import java.io.*;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** AES-GCM framed link; the key comes from the code shown on the other phone. */
final class Secure {
    private static final int CHUNK = 65536;

    static final class Link {
        final DataInputStream in;
        final DataOutputStream out;
        Link(InputStream i, OutputStream o) { in = new DataInputStream(i); out = new DataOutputStream(o); }
    }

    /** Returns null when the other side used a wrong code. */
    static Link server(Socket s, String code) throws IOException {
        DataInputStream rawIn = new DataInputStream(s.getInputStream());
        DataOutputStream rawOut = new DataOutputStream(s.getOutputStream());
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        rawOut.write(salt);
        rawOut.flush();
        byte[] key = derive(code, salt);
        In in = new In(rawIn, Arrays.copyOfRange(key, 0, 16));
        boolean ok;
        try {
            ok = new DataInputStream(in).readUTF().equals("BARQ");
        } catch (IOException e) {
            ok = false;
        }
        rawOut.writeBoolean(ok);
        rawOut.flush();
        return ok ? new Link(in, new Out(rawOut, Arrays.copyOfRange(key, 16, 32))) : null;
    }

    static Link client(Socket s, String code) throws IOException {
        DataInputStream rawIn = new DataInputStream(s.getInputStream());
        byte[] salt = new byte[16];
        rawIn.readFully(salt);
        byte[] key = derive(code, salt);
        Out out = new Out(new DataOutputStream(s.getOutputStream()), Arrays.copyOfRange(key, 0, 16));
        new DataOutputStream(out).writeUTF("BARQ");
        out.flush();
        if (!rawIn.readBoolean()) return null;
        return new Link(new In(rawIn, Arrays.copyOfRange(key, 16, 32)), out);
    }

    private static byte[] derive(String code, byte[] salt) throws IOException {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(new PBEKeySpec(code.toCharArray(), salt, 20000, 256)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    private static byte[] crypt(int mode, byte[] key, long count, byte[] data, int length) throws IOException {
        try {
            byte[] iv = new byte[12];
            for (int i = 0; i < 8; i++) iv[11 - i] = (byte) (count >>> (8 * i));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            return c.doFinal(data, 0, length);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    private static final class Out extends OutputStream {
        private final DataOutputStream raw;
        private final byte[] key, buf = new byte[CHUNK];
        private int used;
        private long count;

        Out(DataOutputStream raw, byte[] key) { this.raw = raw; this.key = key; }

        @Override public synchronized void write(int b) throws IOException {
            if (used == CHUNK) send();
            buf[used++] = (byte) b;
        }

        @Override public synchronized void write(byte[] data, int off, int len) throws IOException {
            while (len > 0) {
                if (used == CHUNK) send();
                int n = Math.min(len, CHUNK - used);
                System.arraycopy(data, off, buf, used, n);
                used += n;
                off += n;
                len -= n;
            }
        }

        private void send() throws IOException {
            if (used == 0) return;
            byte[] sealed = crypt(Cipher.ENCRYPT_MODE, key, count++, buf, used);
            raw.writeInt(sealed.length);
            raw.write(sealed);
            used = 0;
        }

        @Override public synchronized void flush() throws IOException {
            send();
            raw.flush();
        }
    }

    private static final class In extends InputStream {
        private final DataInputStream raw;
        private final byte[] key;
        private byte[] buf = new byte[0];
        private int pos;
        private long count;

        In(DataInputStream raw, byte[] key) { this.raw = raw; this.key = key; }

        private void fill() throws IOException {
            while (pos >= buf.length) {
                int length = raw.readInt();
                if (length < 16 || length > CHUNK + 16) throw new IOException("bad frame");
                byte[] sealed = new byte[length];
                raw.readFully(sealed);
                buf = crypt(Cipher.DECRYPT_MODE, key, count++, sealed, length);
                pos = 0;
            }
        }

        @Override public int read() throws IOException {
            fill();
            return buf[pos++] & 255;
        }

        @Override public int read(byte[] data, int off, int len) throws IOException {
            if (len == 0) return 0;
            fill();
            int n = Math.min(len, buf.length - pos);
            System.arraycopy(buf, pos, data, off, n);
            pos += n;
            return n;
        }
    }
}
