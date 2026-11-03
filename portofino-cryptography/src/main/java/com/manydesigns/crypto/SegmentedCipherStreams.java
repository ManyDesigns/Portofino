package com.manydesigns.crypto;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Streaming authenticated encryption, used for blobs, that can be large: a single AES-GCM operation would have to
 * keep the whole file in memory when decrypting, because GCM only releases the plaintext once the tag is verified.
 *
 * The plaintext is split in segments of {@value #SEGMENT_SIZE} bytes, each encrypted with AES-GCM using as nonce a
 * random prefix, the index of the segment and a flag marking the last one, so that segments can't be reordered,
 * dropped or truncated without detection (the STREAM construction). The format is:
 * <pre>
 * "PFE1" | key id length (1 byte) | key id | nonce prefix (7 bytes) | segment 0 | ... | last segment
 * </pre>
 * where each segment is the AES-GCM ciphertext followed by its 16 bytes tag. The header is authenticated as
 * additional data of every segment.
 *
 * @author Emanuele Poggi       - emanuele.poggi@manydesigns.com
 */
final class SegmentedCipherStreams {

    static final byte[] MAGIC = "PFE1".getBytes(StandardCharsets.US_ASCII);
    static final int SEGMENT_SIZE = 64 * 1024;
    static final int TAG_LENGTH = 16;
    static final int NONCE_PREFIX_LENGTH = 7;
    static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private static final SecureRandom random = new SecureRandom();

    private SegmentedCipherStreams() {}

    static int headerLength(int keyIdLength) {
        return MAGIC.length + 1 + keyIdLength + NONCE_PREFIX_LENGTH;
    }

    static long ciphertextLength(long plaintextLength, int keyIdLength) {
        long segments = Math.max(1, (plaintextLength + SEGMENT_SIZE - 1) / SEGMENT_SIZE);
        return headerLength(keyIdLength) + plaintextLength + segments * TAG_LENGTH;
    }

    static boolean isSegmented(byte[] start) {
        return Arrays.equals(start, MAGIC);
    }

    static InputStream encrypt(InputStream plaintext, SecretKey key, String keyId) {
        byte[] id = keyId.getBytes(StandardCharsets.US_ASCII);
        byte[] noncePrefix = new byte[NONCE_PREFIX_LENGTH];
        random.nextBytes(noncePrefix);
        ByteBuffer header = ByteBuffer.allocate(headerLength(id.length));
        header.put(MAGIC).put((byte) id.length).put(id).put(noncePrefix);
        return new EncryptingInputStream(plaintext, key, header.array(), noncePrefix);
    }

    /**
     * Decrypts a stream whose {@link #MAGIC} has already been read.
     */
    static InputStream decrypt(InputStream ciphertext, KeyRing keyRing) throws IOException, GeneralSecurityException {
        int keyIdLength = ciphertext.read();
        if (keyIdLength < 0) {
            throw new IOException("Truncated encrypted stream");
        }
        byte[] id = readFully(ciphertext, keyIdLength);
        byte[] noncePrefix = readFully(ciphertext, NONCE_PREFIX_LENGTH);
        SecretKey key = keyRing.getKey(new String(id, StandardCharsets.US_ASCII));
        ByteBuffer header = ByteBuffer.allocate(headerLength(id.length));
        header.put(MAGIC).put((byte) id.length).put(id).put(noncePrefix);
        return new DecryptingInputStream(ciphertext, key, header.array(), noncePrefix);
    }

    private static byte[] readFully(InputStream in, int length) throws IOException {
        byte[] bytes = in.readNBytes(length);
        if (bytes.length < length) {
            throw new IOException("Truncated encrypted stream");
        }
        return bytes;
    }

    static byte[] nonce(byte[] noncePrefix, int segment, boolean last) {
        return ByteBuffer.allocate(NONCE_PREFIX_LENGTH + 5)
                .put(noncePrefix).putInt(segment).put((byte) (last ? 1 : 0)).array();
    }

    /**
     * Transforms the source stream one segment at a time. Reading one byte past each segment tells whether it's
     * the last one.
     */
    private abstract static class SegmentInputStream extends InputStream {
        protected final InputStream source;
        protected final SecretKey key;
        protected final byte[] header;
        protected final byte[] noncePrefix;
        private final int inputSegmentSize;
        private byte[] buffer = new byte[0];
        private int position;
        private int segment;
        private int pending = -1;
        private boolean finished;

        SegmentInputStream(InputStream source, SecretKey key, byte[] header, byte[] noncePrefix, int inputSegmentSize) {
            this.source = source;
            this.key = key;
            this.header = header;
            this.noncePrefix = noncePrefix;
            this.inputSegmentSize = inputSegmentSize;
        }

        protected abstract byte[] transform(byte[] input, byte[] nonce) throws GeneralSecurityException;

        protected void setBuffer(byte[] buffer) {
            this.buffer = buffer;
            this.position = 0;
        }

        private boolean nextSegment() throws IOException {
            while (position >= buffer.length) {
                if (finished) {
                    return false;
                }
                byte[] input = new byte[inputSegmentSize];
                int length = 0;
                if (pending >= 0) {
                    input[length++] = (byte) pending;
                }
                length += source.readNBytes(input, length, inputSegmentSize - length);
                pending = length == inputSegmentSize ? source.read() : -1;
                boolean last = pending < 0;
                if (segment == Integer.MAX_VALUE) {
                    throw new IOException("Stream too long");
                }
                try {
                    setBuffer(transform(Arrays.copyOf(input, length), nonce(noncePrefix, segment++, last)));
                } catch (GeneralSecurityException e) {
                    throw new IOException("Encrypted stream is corrupted or was tampered with", e);
                }
                finished = last;
            }
            return true;
        }

        @Override
        public int read() throws IOException {
            if (!nextSegment()) {
                return -1;
            }
            return buffer[position++] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            if (!nextSegment()) {
                return -1;
            }
            int n = Math.min(len, buffer.length - position);
            System.arraycopy(buffer, position, b, off, n);
            position += n;
            return n;
        }

        @Override
        public int available() {
            return buffer.length - position;
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }

    private static class EncryptingInputStream extends SegmentInputStream {
        EncryptingInputStream(InputStream source, SecretKey key, byte[] header, byte[] noncePrefix) {
            super(source, key, header, noncePrefix, SEGMENT_SIZE);
            setBuffer(header);
        }

        @Override
        protected byte[] transform(byte[] input, byte[] nonce) throws GeneralSecurityException {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH * 8, nonce));
            cipher.updateAAD(header);
            return cipher.doFinal(input);
        }
    }

    private static class DecryptingInputStream extends SegmentInputStream {
        DecryptingInputStream(InputStream source, SecretKey key, byte[] header, byte[] noncePrefix) {
            super(source, key, header, noncePrefix, SEGMENT_SIZE + TAG_LENGTH);
        }

        @Override
        protected byte[] transform(byte[] input, byte[] nonce) throws GeneralSecurityException {
            if (input.length < TAG_LENGTH) {
                throw new AEADBadTagException("Truncated segment");
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH * 8, nonce));
            cipher.updateAAD(header);
            return cipher.doFinal(input);
        }
    }
}
