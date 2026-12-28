package sk.dzairo.kavovar;
import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.hardware.*;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.WindowManager;
import android.webkit.*;
import java.io.*;
import java.util.*;

/** Simulátor kávovaru: stránka mobil/index.html vnútri aplikácie a Bluetooth k displeju. Aplikácia nemá povolenie na internet. */
public class Hlavna extends Activity implements SensorEventListener {
  static final String DOMA = "https://kavovar.invalid/";
  WebView w; final Handler h = new Handler(Looper.getMainLooper());
  UUID svc, chr; BluetoothLeScanner sk; ScanCallback sc; BluetoothGatt gatt; BluetoothGattCharacteristic ch; volatile boolean pise; long piseOd; int pokus;
  // displej drží v tej istej charakteristike nastavenie pre senzor (režim, prah...); telefón ho číta po pripojení a potom každých 15 s
  final Runnable citaj = new Runnable() { public void run() {
    BluetoothGatt g = gatt; BluetoothGattCharacteristic c = ch; if (g == null || c == null || (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) == 0) return;
    boolean ok = false; if (!pise) try { ok = g.readCharacteristic(c); } catch (SecurityException e) { }
    if (ok) { pise = true; piseOd = SystemClock.elapsedRealtime(); } h.postDelayed(this, ok ? 15000 : 60);
  } };
  // naraz ide len jedna operácia Bluetooth, ostatné balíky počkajú v rade v správnom poradí
  final ArrayDeque<byte[]> rad = new ArrayDeque<>(); final Runnable dalsi = this::posliDalsi;
  void posliDalsi() {
    h.removeCallbacks(dalsi); if (ch == null || gatt == null) { rad.clear(); return; } if (rad.isEmpty()) return;
    if (pise && SystemClock.elapsedRealtime() - piseOd < 500) { h.postDelayed(dalsi, 50); return; }
    byte[] d = rad.poll(); pise = true; piseOd = SystemClock.elapsedRealtime(); boolean ok;
    try {
      if (Build.VERSION.SDK_INT >= 33) ok = gatt.writeCharacteristic(ch, d, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS;
      else { ch.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE); ch.setValue(d); ok = gatt.writeCharacteristic(ch); }
    } catch (SecurityException e) { ok = false; }
    if (!ok) { pise = false; if (rad.size() < 8) rad.addFirst(d); h.postDelayed(dalsi, 30); }
  }
  void nastavenie(byte[] d) { pise = false; h.post(dalsi); StringBuilder s = new StringBuilder(); if (d != null) for (byte x : d) s.append(String.format(Locale.US, "%02x", x)); js("self.kvNast&&kvNast('" + s + "')"); }
  boolean iny; final Runnable nenasiel = () -> { zastavHladanie(); hlas("chyba", iny ? "Displej používa iný senzor. Na displeji daj Senzor, Vyhľadať." : "Displej som nenašiel. Je na ňom zapnutý bezdrôtový senzor?"); };

  // ---- výber senzora: telefón sa ohlasuje svojím číslom, displej si ho vyberie a až potom sa telefón pripojí ----
  boolean chceBt; byte[] cislo; int advN; long tukDo; AdvertiseCallback adv; BluetoothLeAdvertiser vys;
  byte[] id() {
    if (cislo == null) { SharedPreferences p = getSharedPreferences("senzor", 0); long v = p.getLong("id", 0); if (v == 0) { v = 1 + (new java.security.SecureRandom().nextInt() & 0xffffffffL); p.edit().putLong("id", v).apply(); } cislo = new byte[]{(byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v}; }
    return cislo;
  }
  byte[] sprava(boolean ahoj) {                             // reklama (5E) alebo predstavenie po pripojení (E2), popis v PROTOKOL_Senzor.md displeja
    int fl = 2 | (SystemClock.elapsedRealtime() < tukDo ? 1 : 0), bat = ((BatteryManager) getSystemService(BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); if (bat < 0 || bat > 100) bat = 255;
    byte[] i = id(), d = ahoj ? new byte[]{(byte) 0xE2, i[0], i[1], i[2], i[3], (byte) fl, (byte) bat, 0} : new byte[]{0x5E, 1, i[0], i[1], i[2], i[3], (byte) fl, (byte) bat, (byte) advN++, 0};
    byte x = 0; for (byte b : d) x ^= b; d[d.length - 1] = x; return d;
  }
  void ohlas(boolean on) {
    AdvertiseCallback c = adv; adv = null; if (c != null && vys != null) try { vys.stopAdvertising(c); } catch (RuntimeException e) { }
    if (!on) return; try {
      vys = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter().getBluetoothLeAdvertiser(); if (vys == null) return;   // starší telefón ohlasovať nevie, pripojí sa len k displeju bez výberu
      adv = new AdvertiseCallback() { }; vys.startAdvertising(new AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).setConnectable(false).build(), new AdvertiseData.Builder().addManufacturerData(0xFFFF, sprava(false)).build(), adv);
    } catch (RuntimeException e) { adv = null; }
  }
  final Runnable tukKon = this::tukHotovo; void tukHotovo() { if (adv != null) ohlas(true); else if (ch != null) { rad.add(sprava(true)); posliDalsi(); } }
  void tukni() {                                            // trikrát ťukol: 4 s o tom hovorí displeju
    tukDo = SystemClock.elapsedRealtime() + 4000; h.removeCallbacks(tukKon); h.postDelayed(tukKon, 4100); if (ch != null) { rad.add(sprava(true)); posliDalsi(); } else if (adv != null) ohlas(true); js("self.kvTuk&&kvTuk(" + (ch != null || adv != null) + ")");
  }
  // tri ťuknutia do 2 s; medzi nimi musí byť chvíľa ticha, preto ich bežiaci kávovar nenapodobní
  float px, py, pz; long hluk, tukT; int tukN;
  void hladajTuk(long ns, float x, float y, float z) {
    float k = 0.02f; px += (x - px) * k; py += (y - py) * k; pz += (z - pz) * k; float a = (float) Math.sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz)); long t = ns / 1000000;
    if (a > 0.25f && t - hluk > 70) { tukN = t - tukT < 800 ? tukN + 1 : 1; tukT = t; if (tukN == 3) { tukN = 0; h.post(this::tukni); } }
    if (a > 0.08f) hluk = t;
  }
  final Runnable pomaly = () -> { zavri(); hlas("chyba", "Displej neodpovedá, skús to znova."); };

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); setVolumeControlStream(AudioManager.STREAM_MUSIC);
    w = new WebView(this); setContentView(w); WebSettings s = w.getSettings();
    s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setMediaPlaybackRequiresUserGesture(false); s.setAllowFileAccess(false); s.setTextZoom(100);
    w.addJavascriptInterface(new Most(), "Kv");
    w.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        String u = r.getUrl().toString(); if (!u.startsWith(DOMA)) return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        String n = r.getUrl().getPath().substring(1); if (n.isEmpty()) n = "index.html";
        try { InputStream i = getAssets().open(n); boolean html = n.endsWith(".html"); return new WebResourceResponse(html ? "text/html" : n.endsWith(".mp3") ? "audio/mpeg" : n.endsWith(".woff2") ? "font/woff2" : "application/octet-stream", html ? "utf-8" : null, i); }
        catch (IOException e) { return new WebResourceResponse("text/plain", "utf-8", 404, "Nie je", new HashMap<>(), new ByteArrayInputStream(new byte[0])); }
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !r.getUrl().toString().startsWith(DOMA); }
    });
    if (b == null || w.restoreState(b) == null) w.loadUrl(DOMA + "index.html");
  }
  @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); w.saveState(b); }
  @Override protected void onDestroy() { zastavHladanie(); zavri(); w.destroy(); super.onDestroy(); }

  // ---- skutočné chvenie: akcelerometer telefónu ----
  SensorManager sm; HandlerThread sv; boolean chce, bezi; final Rozbor roz = new Rozbor(); final StringBuilder dav = new StringBuilder(); int davN = 0;
  final Object zam = new Object(); ByteArrayOutputStream nah; long nahT0; int nahN; Uri subor;
  void meraj(boolean on) {
    if (on == bezi) return; if (sm == null) sm = (SensorManager) getSystemService(SENSOR_SERVICE);
    if (!on) { sm.unregisterListener(this); if (sv != null) sv.quitSafely(); sv = null; bezi = false; return; }
    Sensor a = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER); if (a == null) { hlas("chyba", "Tento telefón nemá snímač pohybu."); return; }
    sv = new HandlerThread("senzor", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY); sv.start(); roz.nuluj(); davN = 0; dav.setLength(0);
    try { bezi = sm.registerListener(this, a, SensorManager.SENSOR_DELAY_FASTEST, 0, new Handler(sv.getLooper())); }
    catch (SecurityException e) { bezi = sm.registerListener(this, a, 5000, 0, new Handler(sv.getLooper())); }
    js("kvSnimac(" + org.json.JSONObject.quote(a.getName() + ", najviac " + (a.getMinDelay() > 0 ? Math.round(1e6f / a.getMinDelay()) : 0) + "/s") + ")");
  }
  @Override public void onAccuracyChanged(Sensor s, int a) { }
  @Override public void onSensorChanged(SensorEvent e) {
    final float G = 9.80665f; float x = e.values[0] / G, y = e.values[1] / G, z = e.values[2] / G;
    synchronized (zam) { if (nah != null && nahN < 1500000) { if (nahN++ == 0) nahT0 = e.timestamp; byte[] r = ((e.timestamp - nahT0) / 1000 + "," + Math.round(x * 100000) + "," + Math.round(y * 100000) + "," + Math.round(z * 100000) + "\n").getBytes(); nah.write(r, 0, r.length); } }
    hladajTuk(e.timestamp, x, y, z); if (!roz.vzorka(e.timestamp, x, y, z)) return;
    dav.append(davN > 0 ? "," : "").append(String.format(Locale.US, "[%.1f,%.3f,%.3f]", roz.mg, roz.p50, roz.ton));
    if (++davN >= 2) { String t = "kvSen([" + dav + "]," + Math.round(roz.hz) + ")"; dav.setLength(0); davN = 0; js(t); }
  }
  void js(String t) { h.post(() -> w.evaluateJavascript(t, null)); }
  void nahraj(boolean on) {
    if (on) { synchronized (zam) { nah = new ByteArrayOutputStream(1 << 20); nahN = 0; } return; }
    byte[] d; synchronized (zam) { if (nah == null) return; d = nah.toByteArray(); nah = null; }
    String n = "Kavovy_senzor_" + new java.text.SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(new Date()) + ".csv";
    new Thread(() -> { String chyba = null; try {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("treba Android 10");
        ContentValues v = new ContentValues(); v.put(MediaStore.Downloads.DISPLAY_NAME, n); v.put(MediaStore.Downloads.MIME_TYPE, "text/csv"); v.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(("# telefon " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + ", meraní " + nahN + ", posledná rýchlosť " + Math.round(roz.hz) + "/s\ncas_us,x_10ug,y_10ug,z_10ug\n").getBytes("UTF-8")); o.write(d); }
        v.clear(); v.put(MediaStore.Downloads.IS_PENDING, 0); getContentResolver().update(u, v, null, null); subor = u;
      } catch (Exception e) { chyba = String.valueOf(e.getMessage()); }
      js("kvUlozene(" + (chyba == null ? org.json.JSONObject.quote(n) : "''") + "," + org.json.JSONObject.quote(chyba == null ? "Uložené v Stiahnutých súboroch: " + n : "Nepodarilo sa uložiť: " + chyba) + ")"); }).start();
  }
  @Override protected void onResume() { super.onResume(); if (chce) meraj(true); }
  @Override protected void onPause() { super.onPause(); meraj(false); }
  @Override public void onBackPressed() { w.evaluateJavascript("kvSpat()", r -> { if (!"true".equals(r)) moveTaskToBack(true); }); }

  void hlas(String co, String text) { h.post(() -> w.evaluateJavascript("kvBt(" + org.json.JSONObject.quote(co) + "," + org.json.JSONObject.quote(text) + ")", null)); }

  class Most {
    @JavascriptInterface public void pripoj(String s, String c) { svc = UUID.fromString(s); chr = UUID.fromString(c); h.post(() -> { chceBt = true; zacni(); }); }
    @JavascriptInterface public void tukni() { h.post(Hlavna.this::tukni); }
    @JavascriptInterface public String cislo() { byte[] i = id(); return String.format(Locale.US, "%02X%02X", i[2], i[3]); }
    @JavascriptInterface public void senzor(boolean on) { h.post(() -> { chce = on; meraj(on); }); }
    @JavascriptInterface public void nahraj(boolean on) { h.post(() -> Hlavna.this.nahraj(on)); }
    @JavascriptInterface public void posliSubor() { h.post(() -> { if (subor == null) return; Intent i = new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, subor).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.setClipData(ClipData.newRawUri("", subor)); startActivity(Intent.createChooser(i, "Poslať meranie")); }); }
    @JavascriptInterface public void odpoj() { h.post(() -> { chceBt = false; zastavHladanie(); zavri(); hlas("koniec", ""); }); }
    @JavascriptInterface public void posli(String x) {
      byte[] d = new byte[x.length() / 2]; for (int i = 0; i < d.length; i++) d[i] = (byte) Integer.parseInt(x.substring(2 * i, 2 * i + 2), 16);
      h.post(() -> { if (ch == null) return; rad.add(d); while (rad.size() > 8) rad.poll(); posliDalsi(); });
    }
  }

  void zacni() {
    String[] p = Build.VERSION.SDK_INT >= 31 ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE} : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    for (String x : p) if (checkSelfPermission(x) != PackageManager.PERMISSION_GRANTED) { requestPermissions(p, 1); return; }
    BluetoothAdapter a = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
    if (a == null) { hlas("chyba", "Tento telefón nemá Bluetooth."); return; }
    try {
      if (!a.isEnabled()) { startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 2); return; }
      zastavHladanie(); zavri(); sk = a.getBluetoothLeScanner(); if (sk == null) { hlas("chyba", "Bluetooth sa nedá použiť."); return; }
      pokus = 0; iny = false; ohlas(true); sc = new ScanCallback() {
        @Override public void onScanResult(int t, ScanResult r) { h.post(() -> {
          if (sc == null) return; byte[] m = r.getScanRecord() == null ? null : r.getScanRecord().getManufacturerSpecificData(0xFFFF);
          if (m != null && m.length == 5 && m[0] == 0x5D && !Arrays.equals(Arrays.copyOfRange(m, 1, 5), id())) { if (!iny) { iny = true; hlas("cakam", "Čakám, kým ma displej vyberie. Moje číslo je " + String.format(Locale.US, "%02X%02X", id()[2], id()[3]) + ", ťukni na mňa trikrát."); } return; }   // displej patrí inému senzoru
          zastavHladanie(); spoj(r.getDevice()); }); }
        @Override public void onScanFailed(int e) { h.post(() -> { zastavHladanie(); hlas("chyba", "Hľadanie zlyhalo (" + e + "). Vypni a zapni Bluetooth."); }); }
      };
      sk.startScan(Collections.singletonList(new ScanFilter.Builder().setServiceUuid(new ParcelUuid(svc)).build()), new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), sc);
      h.postDelayed(nenasiel, 180000);
    } catch (SecurityException e) { hlas("chyba", "Chýba povolenie na Bluetooth."); }
  }
  @Override public void onRequestPermissionsResult(int k, String[] p, int[] v) {
    boolean ok = v.length > 0; for (int x : v) ok &= x == PackageManager.PERMISSION_GRANTED;
    if (ok) zacni(); else hlas("chyba", "Bez povolenia sa displej nedá pripojiť. Povolíš ho v nastaveniach telefónu pri aplikácii Kávovar.");
  }
  @Override protected void onActivityResult(int k, int v, Intent i) { if (k == 2) { if (v == RESULT_OK) zacni(); else hlas("chyba", "Bluetooth je vypnutý."); } }

  void zastavHladanie() { h.removeCallbacks(nenasiel); ohlas(false); ScanCallback c = sc; sc = null; if (c != null && sk != null) try { sk.stopScan(c); } catch (RuntimeException e) { } }
  void zavri() { h.removeCallbacks(pomaly); h.removeCallbacks(citaj); BluetoothGatt g = gatt; gatt = null; ch = null; pise = false; if (g != null) try { g.disconnect(); g.close(); } catch (SecurityException e) { } }
  void spoj(BluetoothDevice d) {
    h.postDelayed(pomaly, 15000);
    try { gatt = d.connectGatt(this, false, new BluetoothGattCallback() {
      @Override public void onConnectionStateChange(BluetoothGatt g, int st, int n) { h.post(() -> {
        if (g != gatt) return;
        try {
          if (n == BluetoothProfile.STATE_CONNECTED && st == BluetoothGatt.GATT_SUCCESS) { g.discoverServices(); return; }
          if (n != BluetoothProfile.STATE_DISCONNECTED) return;
          boolean bolo = ch != null; zavri();
          if (bolo) { hlas("koniec", ""); if (chceBt) h.postDelayed(() -> { if (chceBt && gatt == null && sc == null) zacni(); }, 600); } else if (pokus++ < 2) h.postDelayed(() -> { if (gatt == null) spoj(d); }, 400); else hlas("chyba", "Spojenie zlyhalo (" + st + "), skús to znova.");
        } catch (SecurityException e) { zavri(); hlas("chyba", "Chýba povolenie na Bluetooth."); } }); }
      @Override public void onServicesDiscovered(BluetoothGatt g, int st) { h.post(() -> {
        if (g != gatt) return; BluetoothGattService s = g.getService(svc); BluetoothGattCharacteristic c = s == null ? null : s.getCharacteristic(chr);
        if (c == null) { zavri(); hlas("chyba", "Displej je iný, než čakám. Skontroluj jeho verziu."); return; }
        try { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH); } catch (SecurityException e) { }
        h.removeCallbacks(pomaly); ch = c; rad.clear(); rad.add(sprava(true)); posliDalsi(); hlas("ok", ""); h.postDelayed(citaj, 300); }); }
      @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int st) { nastavenie(st == BluetoothGatt.GATT_SUCCESS ? c.getValue() : null); }
      @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] d, int st) { nastavenie(st == BluetoothGatt.GATT_SUCCESS ? d : null); }
      @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int st) { pise = false; h.post(dalsi); }
    }, BluetoothDevice.TRANSPORT_LE); } catch (SecurityException e) { zavri(); hlas("chyba", "Chýba povolenie na Bluetooth."); }
  }
}
