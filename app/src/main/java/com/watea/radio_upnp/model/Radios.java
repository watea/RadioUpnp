/*
 * Copyright (c) 2018-2026. Stephane Treuchot
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is furnished to
 * do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package com.watea.radio_upnp.model;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.watea.radio_upnp.R;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;

// All public methods must be called from UI thread, if not otherwise specified
public class Radios extends ArrayList<Radio> {
  public static final String MIME_JSON = "application/json";
  public static final String MIME_CSV = "text/csv";
  public static final String MIME_M3U = "audio/x-mpegurl";
  private static final String LOG_TAG = Radios.class.getSimpleName();
  private static final String FILE = Radios.class.getSimpleName();
  private static final String CR = "\n";
  private static final String M3U_HEAD = "#EXTM3U";
  private static final String M3U_INFO = "#EXTINF:";
  private static final String M3U_COMMENT = "#";
  private static final String BOM = "\uFEFF";
  private static final byte JSON_ARRAY_START = '[';
  private static final byte JSON_ARRAY_END = ']';
  private static final byte[] JSON_ARRAY_COMMA = ",\n".getBytes();
  private static final Handler HANDLER = new Handler(Looper.getMainLooper());
  @Nullable
  private static Radios radios; // Singleton
  private static boolean isPreferred;
  private static volatile boolean isInit;
  private final List<Listener> listeners = new ArrayList<>();
  @NonNull
  private final String fileName;

  private Radios(@NonNull Context context) {
    super();
    fileName = context.getFilesDir().getPath() + "/" + FILE;
  }

  @NonNull
  public static Radios getInstance() {
    assert radios != null;
    return radios;
  }

  @NonNull
  public static SharedPreferences getAppPreferences(@NonNull Context context) {
    return context.getSharedPreferences("activity.MainActivity", Context.MODE_PRIVATE);
  }

  @Nullable
  public static String getLastPlayedRadioId(@NonNull Context context) {
    return getAppPreferences(context).getString(context.getString(R.string.key_last_played_radio), null);
  }

  public static void setLastPlayedRadioId(@NonNull Context context, @NonNull String radioId) {
    getAppPreferences(context).edit().putString(context.getString(R.string.key_last_played_radio), radioId).apply();
  }

  // Must be called before getInstance
  public static void setInstance(@NonNull Context context, @Nullable AlertDialog loadingAlertDialog) {
    if (radios == null) {
      radios = new Radios(context);
      final SharedPreferences sharedPreferences = getAppPreferences(context);
      if (sharedPreferences.getBoolean(context.getString(R.string.key_first_start), true)) {
        if (radios.addAll(DefaultRadios.get(context))) {
          // Robustness: store immediately to avoid bad user experience in case of app crash
          sharedPreferences
            .edit()
            .putBoolean(context.getString(R.string.key_first_start), false)
            .apply();
          onInit();
        } else {
          Log.e(LOG_TAG, "Internal failure; unable to init radios");
        }
      } else {
        if (loadingAlertDialog != null) {
          loadingAlertDialog.show();
        }
        // Init
        new Thread(() -> {
          assert radios != null;
          try (final FileInputStream fileInputStream = new FileInputStream(radios.fileName)) {
            radios.importFrom(
              MIME_JSON,
              true,
              fileInputStream,
              unused -> onInitFailed(loadingAlertDialog));
          } catch (Exception exception) {
            Log.e(LOG_TAG, "setInstance: internal failure", exception);
            radios.putOnUiThread(() -> onInitFailed(loadingAlertDialog));
          }
        }).start();
      }
    }
  }

  public static boolean isPreferred() {
    return isPreferred;
  }

  public static void setPreferred(boolean isPreferred) {
    Radios.isPreferred = isPreferred;
    getInstance().tellListeners(true, false, Listener::onPreferredChange);
  }

  public static boolean isInit() {
    return isInit;
  }

  // Private snapshot-based write (safe to call from background thread)
  public static void write(
    @NonNull List<Radio> snapshot,
    @NonNull OutputStream outputStream,
    @NonNull String type) throws JSONException, IOException {
    switch (type) {
      case MIME_CSV:
        outputStream.write((Radio.EXPORT_HEAD + CR).getBytes());
        for (final Radio radio : snapshot) {
          outputStream.write((radio.export() + CR).getBytes());
        }
        break;
      case MIME_JSON:
        // Add the leading [
        outputStream.write(JSON_ARRAY_START);
        for (int i = 0; i < snapshot.size(); i++) {
          outputStream.write(snapshot.get(i).getJSONObject().toString().getBytes());
          // Add ',' for all elements except the last one
          if (i < snapshot.size() - 1) {
            outputStream.write(JSON_ARRAY_COMMA);
          }
        }
        // Add the closing ]
        outputStream.write(JSON_ARRAY_END);
        break;
      case MIME_M3U:
        outputStream.write((M3U_HEAD + CR).getBytes());
        for (final Radio radio : snapshot) {
          outputStream.write((radio.exportM3u() + CR).getBytes());
        }
        break;
      default:
        // Shall not happen
    }
  }

  // Set before telling: listeners may check isInit()
  private static void onInit() {
    isInit = true;
    getInstance().tellListeners(true, false, Listener::onInitEnd);
  }

  private static void onInitFailed(@Nullable AlertDialog loadingAlertDialog) {
    if ((loadingAlertDialog != null) && loadingAlertDialog.isShowing()) {
      loadingAlertDialog.dismiss();
    }
    onInit();
  }

  public void addListener(@NonNull Listener listener) {
    listeners.add(listener);
    // We tell the listener about all already known radios
    forEach(listener::onAdd);
  }

  public void removeListener(@NonNull Listener listener) {
    listeners.remove(listener);
  }

  @NonNull
  public List<Radio> getActuallySelectedRadios() {
    return isPreferred ? stream().filter(Radio::isPreferred).collect(Collectors.toList()) : this;
  }

  public boolean swap(int from, int to) {
    final int max = size() - 1;
    if ((from > max) || (to > max)) {
      return false;
    }
    set(from, set(to, get(from)));
    return tellListeners(true, false, listener -> listener.onMove(from, to));
  }

  @Override
  public boolean add(Radio radio) {
    return add(radio, true);
  }

  @Override
  public void add(int index, Radio radio) {
    super.add(index, radio);
    tellListeners(true, true, listener -> listener.onAdd(radio));
  }

  @Override
  @NonNull
  public Radio remove(int index) {
    final Radio result = super.remove(index);
    tellListeners(true, true, listener -> listener.onRemove(index));
    return result;
  }

  // o != null
  @Override
  public boolean remove(@Nullable Object o) {
    assert o != null;
    final int index = indexOf(o);
    return tellListeners(super.remove(o), true, listener -> listener.onRemove(index));
  }

  @Override
  public boolean addAll(@NonNull Collection<? extends Radio> c) {
    return tellListeners(super.addAll(c), true, listener -> listener.onAddAll(c));
  }

  public boolean modify(@NonNull Radio radio) {
    final int index = indexOf(radio);
    if (index >= 0) {
      set(index, radio);
      return tellListeners(true, true, listener -> listener.onChange(radio));
    }
    return false;
  }

  public void setPreferred(@NonNull Radio radio, boolean isPreferred) {
    radio.setIsPreferred(isPreferred);
    modify(radio);
  }

  // radio must be valid. direction must be -1 or 1. Use actually selected radios.
  @Nullable
  public Radio getRadioFrom(@NonNull Radio radio, int direction) {
    final List<Radio> actuallySelectedRadios = getActuallySelectedRadios();
    final int size = actuallySelectedRadios.size();
    final int index = (size == 0) ? -1 : actuallySelectedRadios.indexOf(radio);
    return (index < 0) ? null : actuallySelectedRadios.get((size + index + direction) % size);
  }

  @Nullable
  public Radio getRadioFromId(@NonNull String id) {
    return stream().filter(radio -> radio.getId().equals(id)).findFirst().orElse(null);
  }

  @Nullable
  public Radio getLastPlayedRadio(@NonNull Context context) {
    final String id = getLastPlayedRadioId(context);
    return (id == null) ? null : getRadioFromId(id);
  }

  @Nullable
  public Radio getRadioFromName(@NonNull String name) {
    final String normalized = name.trim().toLowerCase(Locale.getDefault());
    Radio result = stream()
      .filter(radio -> radio.getName().toLowerCase(Locale.getDefault()).equals(normalized))
      .findFirst().orElse(null);
    if (result == null) {
      result = stream()
        .filter(radio -> radio.getName().toLowerCase(Locale.getDefault()).contains(normalized))
        .findFirst().orElse(null);
    }
    return result;
  }

  // type: MIME_JSON, MIME_CSV or MIME_M3U.
  // Intended to be called in own thread.
  public void importFrom(
    @NonNull String type,
    boolean isInit,
    @NonNull InputStream inputStream,
    @NonNull Consumer<Boolean> callback) {
    final boolean result;
    switch (type) {
      case MIME_CSV:
        result = readCsv(inputStream);
        break;
      case MIME_M3U:
        result = readM3u(inputStream);
        break;
      default:
        result = read(inputStream, isInit);
    }
    putOnUiThread(() -> {
      callback.accept(result);
      if (!isInit) {
        write();
      }
    });
  }

  // Write JSON asynchronously.
  // Intended to be called in UI thread.
  public void write() {
    final List<Radio> snapshot = new ArrayList<>(this); // on UI thread
    Log.d(LOG_TAG, "write");
    new Thread(() -> {
      try (final FileOutputStream fileOutputStream = new FileOutputStream(fileName)) {
        write(snapshot, fileOutputStream, MIME_JSON);
      } catch (IOException | JSONException exception) {
        Log.e(LOG_TAG, "write: internal failure", exception);
      }
    }).start();
  }

  private void putOnUiThread(@NonNull Runnable runnable) {
    HANDLER.post(runnable);
  }

  private boolean readCsv(@NonNull InputStream inputStream) {
    try (final BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
      String line;
      // Skip header line
      reader.readLine();
      while ((line = reader.readLine()) != null) {
        final Radio radio = Radio.getRadioFromCsv(line);
        if (radio != null) {
          putOnUiThread(() -> addIfNew(radio));
        }
      }
      return true;
    } catch (IOException iOException) {
      Log.e(LOG_TAG, "readCsv: internal failure creating radio", iOException);
      return false;
    }
  }

  // Each URL line is a radio, named by the #EXTINF line before it if any; URL is not resolved
  private boolean readM3u(@NonNull InputStream inputStream) {
    try (final BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
      String name = null;
      String line;
      while ((line = reader.readLine()) != null) {
        line = line.replace(BOM, "").trim();
        if (line.startsWith(M3U_INFO)) {
          // Title follows the first comma, after duration and attributes
          final int comma = line.indexOf(',');
          name = (comma < 0) ? null : line.substring(comma + 1).trim();
        } else if (!line.isEmpty() && !line.startsWith(M3U_COMMENT)) {
          final Radio radio = Radio.getRadioFromM3u(name, line);
          if (radio != null) {
            putOnUiThread(() -> addIfNew(radio));
          }
          name = null;
        }
      }
      return true;
    } catch (IOException iOException) {
      Log.e(LOG_TAG, "readM3u: internal failure creating radio", iOException);
      return false;
    }
  }

  // Only JSON can be read
  private boolean read(@NonNull InputStream inputStream, boolean isInit) {
    try (final BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
      final JSONArray jSONArray = new JSONArray(reader.lines().collect(Collectors.joining(CR)));
      for (int i = 0; i < jSONArray.length(); i++) {
        try {
          final Radio radio = new Radio(jSONArray.getJSONObject(i), isInit);
          putOnUiThread(() -> addIfNew(radio));
        } catch (JSONException jSONException) {
          Log.e(LOG_TAG, "read: internal JSON failure", jSONException);
        } catch (MalformedURLException malformedURLException) {
          Log.e(LOG_TAG, "read: internal failure creating radio", malformedURLException);
        }
      }
      return true;
    } catch (IOException | UncheckedIOException | JSONException exception) {
      Log.e(LOG_TAG, "read: internal failure reading radios", exception);
      return false;
    }
  }

  // Avoid duplicate radio (same URL)
  private void addIfNew(@NonNull Radio radio) {
    final String url = radio.getURL().toString();
    if (stream().noneMatch(existing -> existing.getURL().toString().equals(url))) {
      add(radio, false);
    }
  }

  private boolean add(@NonNull Radio radio, boolean isToWrite) {
    return tellListeners(super.add(radio), isToWrite, listener -> listener.onAdd(radio));
  }

  private boolean tellListeners(boolean test, boolean isToWrite, @NonNull Consumer<Listener> consumer) {
    if (test) {
      new ArrayList<>(listeners).forEach(consumer); // Safe way for listeners.forEach(consumer)
      if (isToWrite) {
        // Snapshot on UI thread to avoid concurrent access
        write();
      }
    }
    return test;
  }

  public interface Listener {
    default void onChange(@NonNull Radio radio) {
    }

    default void onAdd(@NonNull Radio radio) {
    }

    default void onRemove(int index) {
    }

    default void onMove(int from, int to) {
    }

    default void onAddAll(@NonNull Collection<? extends Radio> c) {
    }

    default void onPreferredChange() {
    }

    default void onInitEnd() {
    }
  }
}