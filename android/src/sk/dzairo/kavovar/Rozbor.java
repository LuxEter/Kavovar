package sk.dzairo.kavovar;

/** Z meraní zrýchlenia (ľubovoľná rýchlosť, časy v ns) každých 50 ms chvenie v mg, podiel 50 Hz (čerpadlo) a podiel tónu piestu. To isté počíta displej vo VibStav (src/vibroz.h). Bez Androidu, skúša sa na PC. */
public class Rozbor {
  static final int K = 4096; static final double OKNO = 0.16, KROK = 0.05;   // okno 160 ms, výsledok každých 50 ms
  final long[] t = new long[K]; final float[][] v = new float[3][K]; int n = 0; long dalsi = 0, prvy = 0; int odPrvy = 0;
  public float mg, p50, ton, hz, tiaz;

  public void nuluj() { n = 0; dalsi = 0; hz = 0; }
  /** x, y, z v g; true = je nový výsledok */
  public boolean vzorka(long ns, float x, float y, float z) {
    if (n > 0 && ns <= t[(n - 1) % K]) return false;
    if (n > 0 && ns - t[(n - 1) % K] > 300000000L) nuluj();                  // výpadok merania: začať odznova
    int i = n % K; t[i] = ns; v[0][i] = x; v[1][i] = y; v[2][i] = z; n++;
    if (dalsi == 0) { dalsi = ns + (long) (OKNO * 1e9); prvy = ns; odPrvy = n; return false; }
    if (ns < dalsi) return false;
    dalsi += (long) (KROK * 1e9); if (dalsi < ns) dalsi = ns + (long) (KROK * 1e9);
    pocitaj(ns); return true;
  }
  void pocitaj(long kon) {
    long zac = kon - (long) (OKNO * 1e9); int a = n - 1; while (a > 0 && n - a < K && t[(a - 1) % K] > zac) a--;
    int m = n - a; if (m < 8) { mg = p50 = ton = 0; return; }
    int s = n - 1; while (s > 0 && n - s < K - 1 && kon - t[(s - 1) % K] < 1000000000L) s--; if (n - 1 > s) hz = (float) ((n - 1 - s) * 1e9 / (kon - t[s % K]));
    double[] w = new double[m], f = new double[m]; double ew = 0; for (int i = 0; i < m; i++) { f[i] = (t[(a + i) % K] - zac) / (OKNO * 1e9); w[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * f[i]); ew += w[i] * w[i]; }
    int[] B = hz > 760 ? new int[]{7, 8, 9, 18, 19, 20, 56, 57, 58} : hz > 270 ? new int[]{7, 8, 9, 18, 19, 20} : hz > 125 ? new int[]{7, 8, 9} : new int[0];   // len to, čo sa pri tejto rýchlosti dá vidieť
    double tot = 0, e50 = 0, et = 0, g2 = 0;
    for (int k = 0; k < 3; k++) {
      double pr = 0; for (int i = 0; i < m; i++) pr += v[k][(a + i) % K]; pr /= m; g2 += pr * pr; double[] x = new double[m];
      for (int i = 0; i < m; i++) { x[i] = (v[k][(a + i) % K] - pr) * 1000 * w[i]; tot += x[i] * x[i]; }
      for (int j = 0; j < B.length; j++) { double c = 0, d = 0; for (int i = 0; i < m; i++) { double u = 2 * Math.PI * B[j] * f[i]; c += x[i] * Math.cos(u); d += x[i] * Math.sin(u); } double e = 2 * (c * c + d * d) / m; if (j < 3) e50 += e; else et += e; }
    }
    mg = (float) Math.sqrt(tot / ew); p50 = (float) Math.min(1, Math.sqrt(e50 / (tot + 1e-9))); ton = (float) Math.min(1, Math.sqrt(et / (tot + 1e-9))); tiaz = (float) Math.sqrt(g2);
  }
}
