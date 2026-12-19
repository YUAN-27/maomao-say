package cc.puff.kitten;

import java.io.*;
import java.util.*;

/**
 * Self-contained GIF89a animated encoder with median-cut 256-color quantization
 * and standard variable-width LZW compression. Zero external dependencies.
 */
final class GifEncoder {
    private static final int[] BAYER4 = {
         0,  8,  2, 10,
        12,  4, 14,  6,
         3, 11,  1,  9,
        15,  7, 13,  5
    };

    private final OutputStream out;
    private final int width, height;
    private byte[] palette;          // 256 * 3 RGB bytes
    private final int[] lut = new int[32 * 32 * 32]; // 5-bit RGB -> palette index cache
    private boolean headerWritten;

    GifEncoder(OutputStream out, int width, int height) {
        this.out = new BufferedOutputStream(out, 32768);
        this.width = width;
        this.height = height;
    }

    /** Build an optimal 256-color palette from ARGB pixels using median-cut. */
    void buildPalette(int[] samplePixels) {
        int step = Math.max(1, samplePixels.length / 16384);
        List<int[]> boxes = new ArrayList<>();
        List<Integer> list = new ArrayList<>(Math.min(16384, samplePixels.length / step + 1));
        for (int i = 0; i < samplePixels.length; i += step) {
            list.add(samplePixels[i] & 0x00ffffff);
        }
        if (list.isEmpty()) list.add(0xffffff);
        int[] init = new int[list.size()];
        for (int i = 0; i < list.size(); i++) init[i] = list.get(i);
        boxes.add(init);

        // Split the box with the largest color range until we reach 254 entries
        // (leaving 2 reserved slots for pure white and crisp dark bubble text).
        while (boxes.size() < 254) {
            int bestIdx = -1;
            int bestRange = -1;
            int bestChannel = 0;
            for (int i = 0; i < boxes.size(); i++) {
                int[] box = boxes.get(i);
                if (box.length < 2) continue;
                int minR = 255, maxR = 0, minG = 255, maxG = 0, minB = 255, maxB = 0;
                for (int c : box) {
                    int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                    if (r < minR) minR = r; if (r > maxR) maxR = r;
                    if (g < minG) minG = g; if (g > maxG) maxG = g;
                    if (b < minB) minB = b; if (b > maxB) maxB = b;
                }
                int rR = maxR - minR, rG = maxG - minG, rB = maxB - minB;
                int maxCh = rG >= rR && rG >= rB ? 1 : (rR >= rB ? 0 : 2);
                int range = Math.max(rR, Math.max(rG, rB));
                if (range > bestRange) {
                    bestRange = range;
                    bestIdx = i;
                    bestChannel = maxCh;
                }
            }
            if (bestIdx < 0 || bestRange <= 1) break;
            int[] box = boxes.remove(bestIdx);
            final int shift = (2 - bestChannel) * 8;
            // Counting-sort by selected channel (0..255).
            int[] counts = new int[256];
            for (int c : box) counts[(c >> shift) & 255]++;
            int[] pos = new int[256];
            for (int i = 1; i < 256; i++) pos[i] = pos[i - 1] + counts[i - 1];
            int[] sorted = new int[box.length];
            for (int c : box) {
                int v = (c >> shift) & 255;
                sorted[pos[v]++] = c;
            }
            int mid = sorted.length / 2;
            boxes.add(Arrays.copyOfRange(sorted, 0, mid));
            boxes.add(Arrays.copyOfRange(sorted, mid, sorted.length));
        }

        palette = new byte[256 * 3];
        int p = 0;
        for (int[] box : boxes) {
            if (p >= 254) break;
            long sr = 0, sg = 0, sb = 0;
            for (int c : box) {
                sr += (c >> 16) & 255;
                sg += (c >> 8) & 255;
                sb += c & 255;
            }
            int n = Math.max(1, box.length);
            palette[p * 3] = (byte) (sr / n);
            palette[p * 3 + 1] = (byte) (sg / n);
            palette[p * 3 + 2] = (byte) (sb / n);
            p++;
        }
        // Reserve clean white & crisp dark text colors for sharp Chinese subtitles.
        palette[254 * 3] = (byte) 255; palette[254 * 3 + 1] = (byte) 255; palette[254 * 3 + 2] = (byte) 255;
        palette[255 * 3] = (byte) 22;  palette[255 * 3 + 1] = (byte) 20;  palette[255 * 3 + 2] = (byte) 24;
        Arrays.fill(lut, -1);
    }

    private int nearestIndex(int r, int g, int b) {
        if (r < 0) r = 0; else if (r > 255) r = 255;
        if (g < 0) g = 0; else if (g > 255) g = 255;
        if (b < 0) b = 0; else if (b > 255) b = 255;
        int key = ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
        int cached = lut[key];
        if (cached >= 0) return cached;
        int best = 0;
        int bestD = Integer.MAX_VALUE;
        for (int i = 0; i < 256; i++) {
            int pr = palette[i * 3] & 255;
            int pg = palette[i * 3 + 1] & 255;
            int pb = palette[i * 3 + 2] & 255;
            int dr = r - pr, dg = g - pg, db = b - pb;
            int d = 2 * dr * dr + 4 * dg * dg + 3 * db * db;
            if (d < bestD) {
                bestD = d;
                best = i;
                if (d == 0) break;
            }
        }
        lut[key] = best;
        return best;
    }

    private void writeHeader() throws IOException {
        if (palette == null) throw new IllegalStateException("Palette not initialized");
        out.write("GIF89a".getBytes("ASCII"));
        writeShort(width);
        writeShort(height);
        // GCT flag (1) | color res (111) | sort (0) | GCT size (111 = 256 colors)
        out.write(0xF7);
        out.write(0); // background color index
        out.write(0); // pixel aspect ratio
        out.write(palette);
        // NETSCAPE2.0 infinite loop application extension
        out.write(new byte[]{0x21, (byte) 0xFF, 0x0B});
        out.write("NETSCAPE2.0".getBytes("ASCII"));
        out.write(new byte[]{0x03, 0x01, 0x00, 0x00, 0x00});
        headerWritten = true;
    }

    void addFrame(int[] argbPixels, int delayCentiseconds) throws IOException {
        if (!headerWritten) {
            if (palette == null) buildPalette(argbPixels);
            writeHeader();
        }
        byte[] indices = new byte[width * height];
        for (int y = 0; y < height; y++) {
            int rowOff = y * width;
            int bRow = (y & 3) << 2;
            for (int x = 0; x < width; x++) {
                int c = argbPixels[rowOff + x];
                int r = (c >> 16) & 255;
                int g = (c >> 8) & 255;
                int b = c & 255;
                // Gentle ordered dithering only on mid-tones keeps white bubble & black text razor sharp.
                int lum = (r * 3 + g * 4 + b) >> 3;
                if (lum > 36 && lum < 236) {
                    int d = BAYER4[bRow | (x & 3)] - 8;
                    r += d; g += d; b += d;
                }
                indices[rowOff + x] = (byte) nearestIndex(r, g, b);
            }
        }
        // Graphic Control Extension
        out.write(new byte[]{0x21, (byte) 0xF9, 0x04, 0x04});
        writeShort(delayCentiseconds);
        out.write(0); // transparent color index (unused)
        out.write(0); // block terminator
        // Image Descriptor
        out.write(0x2C);
        writeShort(0);
        writeShort(0);
        writeShort(width);
        writeShort(height);
        out.write(0); // no local color table
        // LZW Image Data
        writeLzw(indices, 8);
    }

    void finish() throws IOException {
        out.write(0x3B); // GIF trailer
        out.flush();
    }

    private void writeShort(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    // Standard variable-width GIF LZW encoder with hash table dictionary.
    private void writeLzw(byte[] pixels, int initCodeSize) throws IOException {
        int clearCode = 1 << initCodeSize;
        int eoiCode = clearCode + 1;
        out.write(initCodeSize);

        byte[] block = new byte[255];
        int blockLen = 0;
        int curAccum = 0;
        int curBits = 0;
        int codeSize = initCodeSize + 1;
        int maxCode = (1 << codeSize) - 1;
        int freeEnt = eoiCode + 1;

        final int HSIZE = 5003;
        int[] htab = new int[HSIZE];
        int[] codetab = new int[HSIZE];
        Arrays.fill(htab, -1);

        int[] state = {curAccum, curBits, blockLen};
        emitCode(clearCode, codeSize, block, state);

        int pos = 0;
        int ent = pixels[pos++] & 0xFF;
        int len = pixels.length;
        while (pos < len) {
            int c = pixels[pos++] & 0xFF;
            int fcode = (c << 12) + ent;
            int i = (c << 4) ^ ent;
            if (htab[i] == fcode) {
                ent = codetab[i];
                continue;
            }
            if (htab[i] >= 0) {
                int disp = i == 0 ? 1 : HSIZE - i;
                boolean hit = false;
                while (true) {
                    i -= disp;
                    if (i < 0) i += HSIZE;
                    if (htab[i] == fcode) {
                        ent = codetab[i];
                        hit = true;
                        break;
                    }
                    if (htab[i] < 0) break;
                }
                if (hit) continue;
            }
            emitCode(ent, codeSize, block, state);
            if (freeEnt > maxCode && codeSize < 12) {
                codeSize++;
                maxCode = (1 << codeSize) - 1;
            }
            ent = c;
            if (freeEnt < 4096) {
                codetab[i] = freeEnt++;
                htab[i] = fcode;
            } else {
                emitCode(clearCode, codeSize, block, state);
                Arrays.fill(htab, -1);
                freeEnt = eoiCode + 1;
                codeSize = initCodeSize + 1;
                maxCode = (1 << codeSize) - 1;
            }
        }
        emitCode(ent, codeSize, block, state);
        if (freeEnt > maxCode && codeSize < 12) {
            codeSize++;
            maxCode = (1 << codeSize) - 1;
        }
        emitCode(eoiCode, codeSize, block, state);
        // Flush remaining bits.
        if (state[1] > 0) {
            block[state[2]++] = (byte) (state[0] & 0xFF);
            if (state[2] == 255) {
                out.write(255);
                out.write(block, 0, 255);
                state[2] = 0;
            }
        }
        if (state[2] > 0) {
            out.write(state[2]);
            out.write(block, 0, state[2]);
        }
        out.write(0); // block terminator
    }

    private void emitCode(int code, int codeSize, byte[] block, int[] state) throws IOException {
        state[0] |= code << state[1];
        state[1] += codeSize;
        while (state[1] >= 8) {
            block[state[2]++] = (byte) (state[0] & 0xFF);
            state[0] >>>= 8;
            state[1] -= 8;
            if (state[2] == 255) {
                out.write(255);
                out.write(block, 0, 255);
                state[2] = 0;
            }
        }
    }
}
