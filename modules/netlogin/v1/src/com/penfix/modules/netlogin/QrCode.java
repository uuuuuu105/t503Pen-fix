package com.penfix.modules.netlogin;

/**
 * 零依赖二维码编码器（字节模式 / 纠错等级 M / 版本 1-10）。
 *
 * 从 netease_cookie.py 里的纯 Python 实现逐行移植：GF(256) Reed-Solomon、
 * BCH 格式/版本位、8 种掩码按惩罚分择优。只负责算矩阵，
 * 画图在 {@link QrRender} 里，方便在桌面上跟 Python 版对拍。
 */
final class QrCode {

    /** 版本 -> {每块纠错码字, {块数, 每块数据码字}, {块数, 每块数据码字}...} */
    private static final int[][][] EC_M = {
            null,
            {{10}, {1, 16}},
            {{16}, {1, 28}},
            {{26}, {1, 44}},
            {{18}, {2, 32}},
            {{24}, {2, 43}},
            {{16}, {4, 27}},
            {{18}, {4, 31}},
            {{22}, {2, 38}, {2, 39}},
            {{22}, {3, 36}, {2, 37}},
            {{26}, {4, 43}, {1, 44}},
    };

    private static final int[][] ALIGN = {
            {},
            {},
            {6, 18}, {6, 22}, {6, 26}, {6, 30}, {6, 34},
            {6, 22, 38}, {6, 24, 42}, {6, 26, 46}, {6, 28, 50},
    };

    private static final int[] EXP = new int[512];
    private static final int[] LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            EXP[i] = x;
            LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) x ^= 0x11D;
        }
        for (int i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
    }

    private QrCode() {
    }

    private static int gmul(int a, int b) {
        if (a == 0 || b == 0) return 0;
        return EXP[LOG[a] + LOG[b]];
    }

    private static int[] rsGen(int degree) {
        int[] poly = {1};
        for (int i = 0; i < degree; i++) {
            int[] nxt = new int[poly.length + 1];
            for (int j = 0; j < poly.length; j++) {
                nxt[j] ^= gmul(poly[j], 1);
                nxt[j + 1] ^= gmul(poly[j], EXP[i]);
            }
            poly = nxt;
        }
        return poly;
    }

    private static int[] rsEc(int[] data, int degree) {
        int[] gen = rsGen(degree);
        int[] res = new int[data.length + degree];
        System.arraycopy(data, 0, res, 0, data.length);
        for (int i = 0; i < data.length; i++) {
            int coef = res[i];
            if (coef != 0) {
                for (int j = 0; j < gen.length; j++) {
                    res[i + j] ^= gmul(gen[j], coef);
                }
            }
        }
        int[] out = new int[degree];
        System.arraycopy(res, data.length, out, 0, degree);
        return out;
    }

    private static int bitLength(int v) {
        return v == 0 ? 0 : 32 - Integer.numberOfLeadingZeros(v);
    }

    private static int bchRem(int data, int poly) {
        int d = data;
        while (bitLength(d) >= bitLength(poly)) {
            d ^= poly << (bitLength(d) - bitLength(poly));
        }
        return d;
    }

    private static int fmtBits(int mask) {
        // 纠错等级 M 的两位编码是 00，所以 data 就是 mask
        return ((mask << 10) | bchRem(mask << 10, 0x537)) ^ 0x5412;
    }

    private static int verBits(int ver) {
        return (ver << 12) | bchRem(ver << 12, 0x1F25);
    }

    private static boolean maskFn(int mask, int i, int j) {
        switch (mask) {
            case 0: return (i + j) % 2 == 0;
            case 1: return i % 2 == 0;
            case 2: return j % 3 == 0;
            case 3: return (i + j) % 3 == 0;
            case 4: return (i / 2 + j / 3) % 2 == 0;
            case 5: return (i * j) % 2 + (i * j) % 3 == 0;
            case 6: return ((i * j) % 2 + (i * j) % 3) % 2 == 0;
            default: return ((i + j) % 2 + (i * j) % 3) % 2 == 0;
        }
    }

    private static int pickVersion(int nbytes) {
        for (int v = 1; v <= 10; v++) {
            int dataCw = 0;
            for (int g = 1; g < EC_M[v].length; g++) {
                dataCw += EC_M[v][g][0] * EC_M[v][g][1];
            }
            int head = 4 + (v < 10 ? 8 : 16);
            if (head + nbytes * 8 <= dataCw * 8) return v;
        }
        throw new IllegalArgumentException("内容过长，超出版本 10 的容量");
    }

    private static int[] encodeData(byte[] payload, int version) {
        int ecLen = EC_M[version][0][0];
        int totalData = 0;
        for (int g = 1; g < EC_M[version].length; g++) {
            totalData += EC_M[version][g][0] * EC_M[version][g][1];
        }

        int cap = totalData * 8;
        int[] bits = new int[cap + 32];
        int n = 0;

        // 模式 0100 + 字符计数 + 数据
        n = put(bits, n, 0b0100, 4);
        n = put(bits, n, payload.length, version < 10 ? 8 : 16);
        for (byte b : payload) n = put(bits, n, b & 0xFF, 8);

        int term = Math.min(4, cap - n);
        for (int i = 0; i < term; i++) bits[n++] = 0;
        while (n % 8 != 0) bits[n++] = 0;

        int[] codewords = new int[n / 8];
        for (int i = 0; i < codewords.length; i++) {
            int v = 0;
            for (int k = 0; k < 8; k++) v = (v << 1) | bits[i * 8 + k];
            codewords[i] = v;
        }

        int[] padded = new int[totalData];
        System.arraycopy(codewords, 0, padded, 0, codewords.length);
        int k = 0;
        for (int i = codewords.length; i < totalData; i++) {
            padded[i] = (k++ % 2 == 0) ? 0xEC : 0x11;
        }

        int[][] dataBlocks = new int[64][];
        int[][] ecBlocks = new int[64][];
        int nb = 0;
        int idx = 0;
        for (int g = 1; g < EC_M[version].length; g++) {
            int count = EC_M[version][g][0];
            int len = EC_M[version][g][1];
            for (int b = 0; b < count; b++) {
                int[] chunk = new int[len];
                System.arraycopy(padded, idx, chunk, 0, len);
                idx += len;
                dataBlocks[nb] = chunk;
                ecBlocks[nb] = rsEc(chunk, ecLen);
                nb++;
            }
        }

        int[] out = new int[totalData + ecLen * nb];
        int o = 0;
        int maxLen = 0;
        for (int b = 0; b < nb; b++) maxLen = Math.max(maxLen, dataBlocks[b].length);
        for (int i = 0; i < maxLen; i++) {
            for (int b = 0; b < nb; b++) {
                if (i < dataBlocks[b].length) out[o++] = dataBlocks[b][i];
            }
        }
        for (int i = 0; i < ecLen; i++) {
            for (int b = 0; b < nb; b++) out[o++] = ecBlocks[b][i];
        }
        return out;
    }

    private static int put(int[] bits, int n, int val, int len) {
        for (int k = len - 1; k >= 0; k--) bits[n++] = (val >> k) & 1;
        return n;
    }

    private static byte[][] buildMatrix(int version, int[] codewords, int mask) {
        int size = 17 + 4 * version;
        byte[][] m = new byte[size][size];
        for (byte[] row : m) java.util.Arrays.fill(row, (byte) -1);

        finder(m, 0, 0);
        finder(m, 0, size - 7);
        finder(m, size - 7, 0);

        int[] pos = ALIGN[version];
        for (int r : pos) {
            for (int c : pos) {
                if (m[r][c] != -1) continue;
                for (int dr = -2; dr <= 2; dr++) {
                    for (int dc = -2; dc <= 2; dc++) {
                        m[r + dr][c + dc] = (byte) (Math.max(Math.abs(dr), Math.abs(dc)) != 1 ? 1 : 0);
                    }
                }
            }
        }

        for (int i = 8; i < size - 8; i++) {
            if (m[i][6] == -1) m[i][6] = (byte) (i % 2 == 0 ? 1 : 0);
            if (m[6][i] == -1) m[6][i] = (byte) (i % 2 == 0 ? 1 : 0);
        }

        putFmt(m, size, fmtBits(0));
        if (version >= 7) {
            int vb = verBits(version);
            for (int i = 0; i < 18; i++) {
                int bit = (vb >> i) & 1;
                m[i / 3][i % 3 + size - 11] = (byte) bit;
                m[i % 3 + size - 11][i / 3] = (byte) bit;
            }
        }

        int inc = -1;
        int row = size - 1;
        int bitI = 7;
        int byteI = 0;
        int col = size - 1;
        while (col > 0) {
            int eff = col;
            if (eff <= 6) eff--;
            while (true) {
                for (int c = eff; c >= eff - 1; c--) {
                    if (m[row][c] == -1) {
                        boolean dark = false;
                        if (byteI < codewords.length) {
                            dark = ((codewords[byteI] >> bitI) & 1) == 1;
                        }
                        if (maskFn(mask, row, c)) dark = !dark;
                        m[row][c] = (byte) (dark ? 1 : 0);
                        bitI--;
                        if (bitI == -1) {
                            byteI++;
                            bitI = 7;
                        }
                    }
                }
                row += inc;
                if (row < 0 || row >= size) {
                    row -= inc;
                    inc = -inc;
                    break;
                }
            }
            col -= 2;
        }
        putFmt(m, size, fmtBits(mask));
        return m;
    }

    private static void finder(byte[][] m, int r0, int c0) {
        int size = m.length;
        for (int r = -1; r <= 7; r++) {
            for (int c = -1; c <= 7; c++) {
                int rr = r0 + r;
                int cc = c0 + c;
                if (rr < 0 || rr >= size || cc < 0 || cc >= size) continue;
                boolean on = ((r >= 0 && r <= 6 && (c == 0 || c == 6))
                        || (c >= 0 && c <= 6 && (r == 0 || r == 6))
                        || (r >= 2 && r <= 4 && c >= 2 && c <= 4));
                m[rr][cc] = (byte) (on ? 1 : 0);
            }
        }
    }

    private static void putFmt(byte[][] m, int size, int bits) {
        for (int i = 0; i < 15; i++) {
            int bit = (bits >> i) & 1;
            if (i < 6) m[i][8] = (byte) bit;
            else if (i < 8) m[i + 1][8] = (byte) bit;
            else m[size - 15 + i][8] = (byte) bit;

            if (i < 8) m[8][size - i - 1] = (byte) bit;
            else if (i < 9) m[8][15 - i] = (byte) bit;
            else m[8][15 - i - 1] = (byte) bit;
        }
        m[size - 8][8] = 1;
    }

    private static int penalty(byte[][] m) {
        int size = m.length;
        int score = 0;
        for (int dir = 0; dir < 2; dir++) {
            for (int a = 0; a < size; a++) {
                int run = 0;
                int prev = -1;
                StringBuilder sb = new StringBuilder(size);
                for (int b = 0; b < size; b++) {
                    int v = dir == 0 ? m[a][b] : m[b][a];
                    sb.append(v == 1 ? '1' : '0');
                    if (v == prev) run++;
                    else {
                        if (run >= 5) score += 3 + (run - 5);
                        run = 1;
                        prev = v;
                    }
                }
                if (run >= 5) score += 3 + (run - 5);
                String s = sb.toString();
                score += 40 * (count(s, "10111010000") + count(s, "00001011101"));
            }
        }
        for (int r = 0; r < size - 1; r++) {
            for (int c = 0; c < size - 1; c++) {
                if (m[r][c] == m[r][c + 1] && m[r][c] == m[r + 1][c]
                        && m[r][c] == m[r + 1][c + 1]) {
                    score += 3;
                }
            }
        }
        int dark = 0;
        for (byte[] row : m) {
            for (byte v : row) if (v == 1) dark++;
        }
        int pct = dark * 100 / (size * size);
        score += 10 * (Math.abs(pct - 50) / 5);
        return score;
    }

    private static int count(String s, String sub) {
        int n = 0;
        int i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            n++;
            i++;
        }
        return n;
    }

    /** 生成矩阵：true = 黑块。行优先，不含静区。 */
    static boolean[][] matrix(String text) {
        byte[] payload = text.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        int version = pickVersion(payload.length);
        int[] cw = encodeData(payload, version);

        boolean[][] best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            byte[][] m = buildMatrix(version, cw, mask);
            int sc = penalty(m);
            if (sc < bestScore) {
                bestScore = sc;
                best = new boolean[m.length][m.length];
                for (int r = 0; r < m.length; r++) {
                    for (int c = 0; c < m.length; c++) best[r][c] = m[r][c] == 1;
                }
            }
        }
        return best;
    }
}
