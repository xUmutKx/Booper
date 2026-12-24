package app.booper.ui;

/**
 * A black hole and its glowing disk. The way light bends round the hole is worked out once for every point;
 * after that a frame only turns the matter of the disk, which is cheap enough for a chat background.
 * No Android classes here, so that it can be drawn and looked at on a computer.
 */
final class HoleRender {
    final int w, h;
    /** One frame, premultiplied, in the byte order a bitmap keeps (red lowest). */
    final int[] out;
    private static final int HITS = 2, NA = 1024, NR = 256;
    private static final float IN = 2.7f, OUT = 11.5f;
    private final float[][] rad = new float[HITS][], ang = new float[HITS][];
    private final boolean[] dark;
    private final float[] ring;
    private final float[] haze;
    private final float[] noise = new float[NA * NR];
    private final float[] cr = new float[NR], cg = new float[NR], cb = new float[NR], thick = new float[NR], speed = new float[NR];
    private final int[] tone = new int[1025];
    private boolean begun;

    /** [cx], [cy]: the middle of the hole in points; [size]: the radius of its shadow; [tilt] in degrees. */
    HoleRender(int w, int h, float cx, float cy, float size, float tilt) {
        this.w = w; this.h = h; out = new int[w * h]; dark = new boolean[w * h]; ring = new float[w * h]; haze = new float[w * h * 3];
        for (int k = 0; k < HITS; k++) { rad[k] = new float[w * h]; ang[k] = new float[w * h]; }
        for (int i = 0; i < NR; i++) {
            float f = i / (float) (NR - 1), r = IN + f * (OUT - IN);
            // white in the middle, peach, then a dusky red at the rim
            float heat = (float) Math.pow(1 - f, 1.7);
            cr[i] = 1.0f * (0.10f + 3.4f * heat); cg[i] = 0.65f * (0.053f + 3.9f * (float) Math.pow(heat, 1.25)); cb[i] = 0.36f * (0.045f + 3.9f * (float) Math.pow(heat, 1.6));
            float edge = Math.min(1, f / 0.05f), rim = Math.min(1, (1 - f) / 0.55f);
            thick[i] = edge * edge * (3 - 2 * edge) * rim * rim * (3 - 2 * rim);
            speed[i] = (float) (1.0 / Math.pow(r / IN, 1.5));
        }
        for (int i = 0; i <= 1024; i++) { double x = i / 1024.0 * 4; tone[i] = (int) (255 * Math.pow(1 - Math.exp(-x * 1.25), 1 / 1.25) + 0.5); }
        streaks();
        trace(cx, cy, size, tilt);
        bloom();
    }

    private static float hash(int x, int y, int s) {
        int n = x * 374761393 + y * 668265263 + s * 1274126177; n = (n ^ (n >>> 13)) * 1274126177; n ^= n >>> 16;
        return (n & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    /** Smooth noise that closes on itself round the disk. */
    private static float soft(float a, float r, int na, int s) {
        int a0 = (int) Math.floor(a), r0 = (int) Math.floor(r); float fa = a - a0, fr = r - r0;
        fa = fa * fa * (3 - 2 * fa); fr = fr * fr * (3 - 2 * fr);
        int a1 = Math.floorMod(a0 + 1, na); a0 = Math.floorMod(a0, na);
        float p = hash(a0, r0, s) * (1 - fa) + hash(a1, r0, s) * fa, q = hash(a0, r0 + 1, s) * (1 - fa) + hash(a1, r0 + 1, s) * fa;
        return p * (1 - fr) + q * fr;
    }

    private void streaks() {
        for (int j = 0; j < NR; j++) for (int i = 0; i < NA; i++) {
            float a = i / (float) NA, r = j / (float) NR;
            // drawn out along the way round, and leaning a little like a spiral
            float t = a + r * 0.35f;
            float v = 0.42f * soft(t * 9, r * 26, 9, 1) + 0.30f * soft(t * 22, r * 64, 22, 2) + 0.18f * soft(t * 60, r * 120, 60, 3) + 0.10f * soft(t * 150, r * 200, 150, 4);
            v = (v - 0.27f) / 0.46f; v = Math.max(0, Math.min(1.25f, v));
            float clump = soft(t * 5, r * 5, 5, 9);
            noise[j * NA + i] = (0.16f + 1.15f * v * v) * (0.62f + 0.7f * clump);
        }
    }

    private void trace(final float cx, final float cy, final float size, float tilt) {
        final double up = Math.toRadians(8.5), far = 24, sh = 2.62;
        final double ct = Math.cos(Math.toRadians(tilt)), st = Math.sin(Math.toRadians(tilt));
        final double ey = far * Math.sin(up), ez = -far * Math.cos(up);
        // forward, and up as the camera has it; right is x
        final double fy = -Math.sin(up), fz = Math.cos(up), uy = Math.cos(up), uz = Math.sin(up);
        final double scale = sh / size / Math.sqrt(far * far - sh * sh);
        java.util.stream.IntStream.range(0, h).parallel().forEach(y -> {
            for (int x = 0; x < w; x++) {
                int at = y * w + x; double sx = (x + 0.5 - cx), sy = -(y + 0.5 - cy);
                double qx = (sx * ct - sy * st) * scale, qy = (sx * st + sy * ct) * scale;
                double px = 0, py = ey, pz = ez, vx = qx, vy = fy + uy * qy, vz = fz + uz * qy;
                double n = Math.sqrt(vx * vx + vy * vy + vz * vz); vx /= n; vy /= n; vz /= n;
                double hx = py * vz - pz * vy, hy = pz * vx - px * vz, hz = px * vy - py * vx, h2 = hx * hx + hy * hy + hz * hz;
                int hit = 0;
                for (int s = 0; s < 420; s++) {
                    double r2 = px * px + py * py + pz * pz, r = Math.sqrt(r2);
                    if (r < 1.01) { dark[at] = true; break; }
                    if (r > far + 6) break;
                    double dt = Math.min(0.9, 0.045 * r);
                    double g = -1.5 * h2 / (r2 * r2 * r);
                    double mx = px + vx * dt / 2, my = py + vy * dt / 2, mz = pz + vz * dt / 2, wx = vx + g * px * dt / 2, wy = vy + g * py * dt / 2, wz = vz + g * pz * dt / 2;
                    double m2 = mx * mx + my * my + mz * mz, gm = -1.5 * h2 / (m2 * m2 * Math.sqrt(m2));
                    double nx = px + wx * dt, ny = py + wy * dt, nz = pz + wz * dt;
                    vx += gm * mx * dt; vy += gm * my * dt; vz += gm * mz * dt;
                    if ((ny < 0) != (py < 0) && hit < HITS) {
                        double k = py / (py - ny), ix = px + (nx - px) * k, iz = pz + (nz - pz) * k, ir = Math.sqrt(ix * ix + iz * iz);
                        if (ir > IN && ir < OUT) { rad[hit][at] = (float) ((ir - IN) / (OUT - IN) * (NR - 1)); double an = Math.atan2(iz, ix) / (2 * Math.PI); ang[hit][at] = (float) (an < 0 ? an + 1 : an); if (rad[hit][at] <= 0) rad[hit][at] = 0.01f; hit++; }
                    }
                    px = nx; py = ny; pz = nz;
                }
                // light that has gone round close to the hole: the thin line at the edge of the shadow
                double d = (Math.sqrt(h2) - 2.665) / Math.max(0.045, scale * far * 0.8); if (d * d < 9) ring[at] = (float) (1.15 * Math.exp(-d * d));
            }
        });
    }

    /** The soft light round everything that shines, taken from a frame and laid under all of them. */
    private void bloom() {
        float[] c = new float[3]; float[] a = new float[w * h * 3];
        for (int i = 0; i < w * h; i++) { shade(i, 0f, 0.5f, 0.5f, 0f, c); a[i * 3] = c[0]; a[i * 3 + 1] = c[1]; a[i * 3 + 2] = c[2]; }
        int[] rs = { Math.max(1, w / 90), Math.max(2, w / 28), Math.max(3, w / 9) }; float[] k = { 0.22f, 0.15f, 0.13f };
        for (int p = 0; p < 3; p++) { float[] b = a.clone(); for (int q = 0; q < 3; q++) b = blur(b, rs[p]); for (int i = 0; i < b.length; i++) haze[i] += b[i] * k[p]; }
    }

    private float[] blur(float[] a, int r) {
        float[] t = new float[a.length], o = new float[a.length]; float n = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) for (int c = 0; c < 3; c++) { float s = 0;
            for (int x = -r; x <= r; x++) s += a[(y * w + Math.max(0, Math.min(w - 1, x))) * 3 + c];
            for (int x = 0; x < w; x++) { t[(y * w + x) * 3 + c] = s * n; s += a[(y * w + Math.min(w - 1, x + r + 1)) * 3 + c] - a[(y * w + Math.max(0, x - r)) * 3 + c]; } }
        for (int x = 0; x < w; x++) for (int c = 0; c < 3; c++) { float s = 0;
            for (int y = -r; y <= r; y++) s += t[(Math.max(0, Math.min(h - 1, y)) * w + x) * 3 + c];
            for (int y = 0; y < h; y++) { o[(y * w + x) * 3 + c] = s * n; s += t[(Math.min(h - 1, y + r + 1) * w + x) * 3 + c] - t[(Math.max(0, y - r) * w + x) * 3 + c]; } }
        return o;
    }

    private float grain(float r, float a) {
        int j = (int) r; float fr = r - j; if (j >= NR - 1) { j = NR - 2; fr = 1; }
        a = (a - (float) Math.floor(a)) * NA; int i = (int) a; float fa = a - i; i &= NA - 1; int i1 = (i + 1) & (NA - 1);
        float p = noise[j * NA + i] * (1 - fa) + noise[j * NA + i1] * fa, q = noise[(j + 1) * NA + i] * (1 - fa) + noise[(j + 1) * NA + i1] * fa;
        return p * (1 - fr) + q * fr;
    }

    private void shade(int at, float t1, float t2, float mix, float turn, float[] c) {
        float R = 0, G = 0, B = 0, left = 1;
        for (int k = 0; k < HITS; k++) {
            float r = rad[k][at]; if (r <= 0) break;
            int j = (int) r; float a = ang[k][at] + turn, sp = speed[j];
            // two copies that take turns, so that the faster middle never winds the streaks up
            float n = grain(r, a + sp * t1) * (1 - mix) + grain(r, a + sp * t2 + 0.37f) * mix;
            float d = Math.min(1, thick[j] * (0.25f + n)), l = left * thick[j] * n * (k == 0 ? 1f : 0.85f);
            R += cr[j] * l; G += cg[j] * l; B += cb[j] * l;
            left *= 1 - 0.8f * d;
        }
        float e = ring[at] * left; c[0] = R + e; c[1] = G + e * 0.88f; c[2] = B + e * 0.62f;
    }

    /** Draws the moment [sec] seconds into [out]. */
    void frame(double sec) {
        final double span = 16; final float move = 0.62f;
        double p = sec / span; final float f1 = (float) (p - Math.floor(p)), f2 = (float) (p + 0.5 - Math.floor(p + 0.5));
        final float mix = (float) (0.5 + 0.5 * Math.cos(2 * Math.PI * f1)), turn = (float) ((sec / 150) % 1);
        int parts = 4;
        java.util.stream.IntStream.range(0, parts).parallel().forEach(q -> {
            float[] c = new float[3];
            for (int i = w * h / parts * q, end = q == parts - 1 ? w * h : w * h / parts * (q + 1); i < end; i++) {
                if (rad[0][i] > 0 || ring[i] > 0.004f) shade(i, (f1 - 0.5f) * move, (f2 - 0.5f) * move, mix, turn, c); else if (begun) continue; else { c[0] = 0; c[1] = 0; c[2] = 0; }
                int r = tone[Math.min(1024, (int) ((c[0] + haze[i * 3]) * 256))], g = tone[Math.min(1024, (int) ((c[1] + haze[i * 3 + 1]) * 256))], b = tone[Math.min(1024, (int) ((c[2] + haze[i * 3 + 2]) * 256))];
                int a = dark[i] ? 255 : Math.max(r, Math.max(g, b));
                out[i] = a << 24 | b << 16 | g << 8 | r;
            }
        });
        begun = true;
    }
}
