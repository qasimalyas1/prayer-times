package salah.alhabib;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

/** The timetable. Times are the masjid's, so always UK time, wherever the phone is. */
final class Times {
  static final String URL = "https://raw.githubusercontent.com/qasimalyas1/prayer-times/main/times.json";
  static final String SITE = "https://alhabib.co.uk/timetable/";
  static final ZoneId UK = ZoneId.of("Europe/London");
  static final String[] MONTHS = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"};
  static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
  static long fake = 0; // set by the tests only

  static long millis() { return fake != 0 ? fake : System.currentTimeMillis(); }
  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("settings", 0); }

  static final class Prayer {
    String name; int begins, jamaat, speech; long at;
  }

  // Each day: islamicDay, fajr, fajrJamaat, sunrise, zuhr, asr, asrJamaat, sunset, maghrib, isha, ishaJamaat, zuhrJamaat, speech
  final Map<String, int[]> days = new TreeMap<>();

  Times(Context c) {
    try { days.putAll(parse(read(c.getAssets().open("times.json")))); } catch (Exception e) { android.util.Log.e("alhabib", "built-in times", e); }
    File f = new File(c.getFilesDir(), "times.json");
    if (f.exists()) try { days.putAll(parse(read(new FileInputStream(f)))); } catch (Exception e) { android.util.Log.e("alhabib", "saved times", e); }
  }

  static String read(InputStream in) throws IOException {
    try (InputStream i = in) {
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      byte[] b = new byte[8192];
      for (int n; (n = i.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > 1000000) throw new IOException("too large"); }
      return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }
  }

  static Map<String, int[]> parse(String text) throws JSONException {
    JSONObject d = new JSONObject(text).getJSONObject("days");
    Map<String, int[]> out = new TreeMap<>();
    for (Iterator<String> i = d.keys(); i.hasNext(); ) {
      String k = i.next();
      JSONArray a = d.optJSONArray(k);
      if (!k.matches("\\d{4}-\\d{2}-\\d{2}") || a == null || a.length() != 13) continue;
      int[] v = new int[13];
      boolean good = true;
      for (int n = 0; n < 13; n++) { v[n] = a.optInt(n, -1); good &= v[n] >= 0 && v[n] < 1440; }
      if (good) out.put(k, v);
    }
    if (out.isEmpty()) throw new JSONException("no times");
    return out;
  }

  /** Gets the published times. With no signal, or a bad reply, the saved times stay. */
  static boolean fetch(Context c, long maxAge) {
    long last = prefs(c).getLong("checked", 0), now = System.currentTimeMillis();
    if (now >= last && now - last < maxAge) return true;
    try {
      HttpURLConnection h = (HttpURLConnection) new URL(URL).openConnection();
      h.setConnectTimeout(10000);
      h.setReadTimeout(10000);
      if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
      String text = read(h.getInputStream());
      parse(text);
      File tmp = new File(c.getFilesDir(), "times.tmp");
      try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(text.getBytes(StandardCharsets.UTF_8)); }
      if (!tmp.renameTo(new File(c.getFilesDir(), "times.json"))) throw new IOException("not saved");
      prefs(c).edit().putLong("checked", now).apply();
      return true;
    } catch (Exception e) { android.util.Log.w("alhabib", "times not fetched: " + e); return false; }
  }

  static LocalDate today() { return Instant.ofEpochMilli(millis()).atZone(UK).toLocalDate(); }
  static long at(LocalDate d, int minutes) { return d.atTime(minutes / 60, minutes % 60).atZone(UK).toInstant().toEpochMilli(); }
  static String show(int m) { return (m / 60 + 11) % 12 + 1 + ":" + (m % 60 < 10 ? "0" : "") + m % 60; }

  /** The five prayers of a day. Maghrib begins at the sheet's Sunset; its Maghrib column is the jamaat. */
  List<Prayer> prayers(LocalDate d) {
    int[] v = days.get(d.toString());
    if (v == null) return Collections.emptyList();
    boolean friday = d.getDayOfWeek() == DayOfWeek.FRIDAY;
    String[] names = {"Fajr", friday ? "Jumu'a" : "Zuhr", "Asr", "Maghrib", "Isha"};
    int[][] at = {{1, 2}, {4, 11}, {5, 6}, {7, 8}, {9, 10}};
    List<Prayer> out = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      Prayer p = new Prayer();
      p.name = names[i]; p.begins = v[at[i][0]]; p.jamaat = v[at[i][1]]; p.speech = friday && i == 1 ? v[12] : 0; p.at = at(d, p.begins);
      out.add(p);
    }
    return out;
  }

  long sunrise(LocalDate d) { int[] v = days.get(d.toString()); return v == null ? 0 : at(d, v[3]); }

  Prayer next() {
    for (int i = 0; i < 2; i++) for (Prayer p : prayers(today().plusDays(i))) if (p.at > millis()) return p;
    return null;
  }

  /** The salah whose time it is now. Between sunrise and Zuhr there is none. */
  Prayer current() {
    List<Prayer> list = prayers(today());
    if (list.isEmpty()) return null;
    Prayer now = null;
    for (Prayer p : list) if (p.at <= millis()) now = p;
    if (now == null) { // after midnight it is still Isha
      List<Prayer> y = prayers(today().minusDays(1));
      return y.isEmpty() ? null : y.get(4);
    }
    return now == list.get(0) && millis() >= sunrise(today()) ? null : now;
  }

  /** The data for the timetable page. */
  String json() throws JSONException {
    JSONObject all = new JSONObject();
    for (String k : days.keySet()) {
      JSONArray ps = new JSONArray();
      for (Prayer p : prayers(LocalDate.parse(k)))
        ps.put(new JSONObject().put("n", p.name).put("b", show(p.begins)).put("j", show(p.jamaat)).put("s", p.speech > 0 ? show(p.speech) : "").put("at", p.at));
      all.put(k, new JSONObject().put("hijri", days.get(k)[0]).put("sunrise", show(days.get(k)[3])).put("p", ps));
    }
    return all.toString();
  }
}
